package kr.planable.api.explain;

import kr.planable.api.common.ApiException;
import kr.planable.api.common.ApiWarning;
import kr.planable.api.common.ErrorCode;
import kr.planable.api.explain.ExplainDtos.ExplainRequest;
import kr.planable.api.explain.ExplainDtos.ExplainResponse;
import kr.planable.api.meta.DomainEntity;
import kr.planable.api.meta.DomainRepository;
import kr.planable.api.plan.DetailDtos.DetailItem;
import kr.planable.api.plan.DetailDtos.DetailRequest;
import kr.planable.api.plan.DetailService;
import kr.planable.api.plan.PlanDtos.NeedIn;
import kr.planable.api.plan.PlanDtos.OptionOut;
import org.springframework.stereotype.Service;
import tools.jackson.databind.JsonNode;

import java.text.NumberFormat;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.stream.Collectors;

@Service
public class ExplainService {

    private static final String PROMPT = """
            추천 근거의 쉬운 표현을 골라 주세요. 후보 표현을 그대로 사용하세요.
            각 후보는 이미 서버에서 사실을 확인했어요. 숫자 또는 새로운 사실을 추가하지 마세요.
            summary는 summaries에서 하나 고르세요.
            reasons는 reason_choices의 배열마다 후보 하나를 골라 같은 순서로 반환하세요.
            {"summary":"고른 설명","reasons":["기존 이유"]} 형식의 JSON 객체만 반환하세요.
            """;

    private final DetailService details;
    private final ExplanationWriter writer;
    private final DomainRepository domains;

    public record Result(ExplainResponse data, List<ApiWarning> warnings) {
    }

    private record Wording(String summary, List<String> reasons) {
    }

    public ExplainService(DetailService details, ExplanationWriter writer, DomainRepository domains) {
        this.details = details;
        this.writer = writer;
        this.domains = domains;
    }

    public Result explain(ExplainRequest request) {
        String service = request.service() == null ? "" : request.service().strip();
        String mode = request.mode() == null || request.mode().isBlank()
                ? (service.isEmpty() ? "plan" : "item") : request.mode().strip();
        if (!"plan".equals(mode) && !"item".equals(mode)) {
            throw new ApiException(ErrorCode.UNSUPPORTED_VALUE, "plan 또는 item을 골라 주세요", "mode");
        }
        if ("item".equals(mode) && service.isEmpty()) {
            throw new ApiException(ErrorCode.INVALID_INPUT, "설명할 품목을 골라 주세요", "service");
        }

        var selection = details.select(new DetailRequest(request.input(), request.optionKind()));
        var detail = selection.detail().data();
        var option = selection.option();
        DetailItem item = "item".equals(mode) ? detail.items().stream()
                .filter(candidate -> service.equals(candidate.service())).findFirst()
                .orElseThrow(() -> new ApiException(ErrorCode.NOT_FOUND, "이 계획에서 추천한 품목을 골라 주세요", "service"))
                : null;

        List<String> summaries = summaries(option, item);
        var reasonChoices = reasonChoices(option, item == null ? detail.items() : List.of(item), request.input().needs());
        var wording = writer.choose(PROMPT, Map.of("summaries", summaries, "reason_choices", reasonChoices))
                .flatMap(response -> validateWording(response, summaries, reasonChoices));
        Wording selected = wording.orElseGet(() ->
                new Wording(summaries.getFirst(), reasonChoices.stream().map(List::getFirst).toList()));
        var fullReasons = new ArrayList<>(selected.reasons());
        fullReasons.add("이 계획의 월 예산은 " + won(option.budgetKrw()) + "이에요.");
        if (option.careMinutesLost() != null) {
            long minutes = option.careMinutesLost();
            fullReasons.add(minutes == 0 ? "줄어드는 활동지원 시간은 없어요."
                    : "한 달 활동지원 시간이 " + minutes / 60 + "시간 " + minutes % 60 + "분 줄어요.");
        }
        if (item != null) {
            itemCost(item).ifPresent(fullReasons::add);
        }
        var cautions = new LinkedHashSet<String>();
        (item == null ? detail.items() : List.of(item)).forEach(candidate -> {
            if ("estimated".equals(candidate.priceStatus())) {
                cautions.add(candidate.label() + " 비용은 가정한 금액이에요. 실제 금액은 기관에 확인해 주세요.");
            } else if (!"confirmed".equals(candidate.priceStatus())) {
                cautions.add(candidate.label() + " 비용은 아직 확인이 필요해요.");
            }
            if (candidate.notFound()) {
                cautions.add(candidate.label() + "을(를) 이용할 곳은 따로 확인해 주세요.");
            }
        });
        selection.detail().warnings().forEach(warning -> cautions.add(warning.message()));
        if (option.usesOtherPrograms() || !detail.otherProgramsFirst().isEmpty()) {
            cautions.add("다른 지원 제도로 받을 수 있는 도움도 먼저 확인해 주세요.");
        }
        var data = new ExplainResponse(item == null ? "이 계획을 추천한 이유" : item.label() + " 추천 이유",
                selected.summary(), List.copyOf(fullReasons), List.copyOf(cautions), wording.isPresent() ? "llm" : "template");
        return new Result(data, selection.detail().warnings());
    }

    private static List<String> summaries(OptionOut option, DetailItem item) {
        if (item != null) {
            return item.why().isEmpty()
                    ? List.of("이 계획에 ‘" + item.label() + "’ 품목이 들어 있어요.", "계획에서 ‘" + item.label() + "’ 품목을 살펴보세요.")
                    : List.of("‘" + item.label() + "’ 품목은 선택한 목표에 도움이 될 수 있어요.",
                              "선택한 목표에 맞춰 ‘" + item.label() + "’ 품목을 담았어요.");
        }
        return switch (option.kind()) {
            case "keep_current" -> List.of("개인예산으로 옮기지 않고 지금 받는 지원을 유지하는 안이에요.",
                    "지금 이용하는 지원을 그대로 두는 계획이에요.");
            case "keep_care" -> List.of("돌봄 시간을 덜 줄이는 안이에요.", "돌봄 시간을 더 남길 수 있도록 짠 계획이에요.");
            case "save_cost" -> List.of("지출을 줄인 안이에요.", "쓰는 돈을 줄이는 데 초점을 둔 계획이에요.");
            case "other_goals" -> List.of("다른 목표를 담은 안이에요.", "다른 목표도 살펴볼 수 있게 구성했어요.");
            default -> List.of("선택한 목표를 최대한 반영한 안이에요.", "고른 목표를 가능한 만큼 계획에 넣었어요.");
        };
    }

    private List<List<String>> reasonChoices(OptionOut option, List<DetailItem> items, List<NeedIn> needs) {
        var labels = domains.findAllByOrderBySortOrderAsc().stream()
                .collect(Collectors.toMap(DomainEntity::getDomainCode, DomainEntity::getLabel));
        var needLabels = needs.stream().filter(need -> Boolean.TRUE.equals(need.confirmed()))
                .filter(need -> labels.containsKey(need.domain().strip()))
                .collect(Collectors.toMap(NeedIn::id, need -> labels.get(need.domain().strip()), (first, next) -> first));
        var result = new ArrayList<List<String>>();
        for (DetailItem item : items) {
            String subject = "‘" + item.label() + "’ 품목";
            var areas = item.why().stream().map(why -> needLabels.get(why.needId()))
                    .filter(Objects::nonNull).distinct().toList();
            if (areas.isEmpty()) {
                result.add(List.of(subject + "이 계획에 포함됐어요.", "이 계획에서 " + subject + "을 이용하는 안이에요."));
            } else {
                String areaText = String.join(", ", areas);
                result.add(List.of("‘" + areaText + "’ 영역에서 고른 목표에 맞춰 " + subject + "을 담았어요.",
                        subject + "은 ‘" + areaText + "’ 영역에서 선택한 목표를 돕기 위해 들어 있어요."));
            }
        }
        if (!option.uncovered().isEmpty()) {
            result.add(List.of("이 조건으로는 계획에 담지 못한 목표도 있어요.",
                    "고른 목표 중에는 이 계획으로 채우기 어려운 것도 있어요."));
        }
        return result;
    }

    private static Optional<Wording> validateWording(JsonNode response, List<String> summaries,
                                                     List<List<String>> reasonChoices) {
        String summary = response.path("summary").asString(null);
        var choices = response.path("reasons");
        if (summary == null || !summaries.contains(summary) || !choices.isArray() || choices.size() != reasonChoices.size()) {
            return Optional.empty();
        }
        var reasons = new ArrayList<String>();
        for (int i = 0; i < reasonChoices.size(); i++) {
            String text = choices.get(i).asString(null);
            if (text == null || !reasonChoices.get(i).contains(text)) {
                return Optional.empty();
            }
            reasons.add(text);
        }
        return Optional.of(new Wording(summary, List.copyOf(reasons)));
    }

    private static Optional<String> itemCost(DetailItem item) {
        if (!"confirmed".equals(item.priceStatus()) && !"estimated".equals(item.priceStatus())) {
            return Optional.empty();
        }
        String prefix = "estimated".equals(item.priceStatus()) ? "가정한 비용은 " : "계산에 사용한 비용은 ";
        String cost = "한 번".equals(item.frequency()) ? "한 번에 " + won(item.oneTimeKrw()) : "한 달에 " + won(item.monthlyKrw());
        return Optional.of(prefix + cost + "이에요.");
    }

    private static String won(long amount) {
        return NumberFormat.getIntegerInstance(Locale.KOREA).format(amount) + "원";
    }
}
