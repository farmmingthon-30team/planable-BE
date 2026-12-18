package kr.planable.api.explain;

import kr.planable.api.common.ApiException;
import kr.planable.api.common.ApiWarning;
import kr.planable.api.common.ErrorCode;
import kr.planable.api.explain.ExplainDtos.EasyTextRequest;
import kr.planable.api.explain.ExplainDtos.EasyTextResponse;
import kr.planable.api.meta.GlossaryTermEntity;
import kr.planable.api.meta.GlossaryTermRepository;
import kr.planable.api.needs.PiiMasker;
import org.springframework.stereotype.Service;
import tools.jackson.databind.JsonNode;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

@Service
public class EasyTextService {

    private static final int MAX_LENGTH = 500;
    private static final String PROMPT = """
            개인예산제 안내를 쉬운 말로 바꾸는 작업입니다.
            각 표현의 선택지에서 원래 뜻과 문법을 유지하는 쉬운 표현을 고르세요.
            표현이나 선택지를 새로 만들지 마세요.
            {"replacements":{"원래 표현":"고른 표현"}} 형식의 JSON 객체만 반환하세요.
            """;
    private static final Map<String, List<String>> PHRASES = Map.ofEntries(
            Map.entry("개인예산 전환율은", List.of("개인예산으로 옮기는 비율은", "개인예산으로 옮겨 쓸 비율은")),
            Map.entry("기존 급여액의", List.of("지금 받는 지원 금액의", "현재 받는 지원금의")),
            Map.entry("활동지원 급여액의 일부를", List.of("지금 받는 활동지원 금액 중 일부를", "활동지원에 쓸 수 있는 돈의 일부를")),
            Map.entry("전환할 수 없습니다", List.of("옮겨 쓸 수 없어요", "옮길 수 없어요")),
            Map.entry("전환할 수 있습니다", List.of("옮겨 쓸 수 있어요", "옮길 수 있어요")),
            Map.entry("전환해야 합니다", List.of("옮겨야 해요", "옮겨 써야 해요")),
            Map.entry("신청할 수 없습니다", List.of("신청할 수 없어요", "신청이 불가능해요")),
            Map.entry("신청할 수 있습니다", List.of("신청할 수 있어요", "신청이 가능해요")),
            Map.entry("제출해야 합니다", List.of("제출해야 해요", "내야 해요")),
            Map.entry("제출하지 않아도 됩니다", List.of("내지 않아도 돼요", "제출하지 않아도 돼요")),
            Map.entry("본인부담금", List.of("내가 직접 내는 돈", "이용자가 직접 내는 돈")),
            Map.entry("월 한도액은", List.of("한 달에 쓸 수 있는 최대 금액은", "한 달 동안 쓸 수 있는 한도는")),
            Map.entry("이월되지 않습니다", List.of("다음 달로 넘어가지 않아요", "다음 달에 쓸 수 없어요")),
            Map.entry("이월할 수 있습니다", List.of("다음 달로 넘길 수 있어요", "다음 달에 쓸 수 있어요")),
            Map.entry("담당자에게 문의해 주세요", List.of("담당자에게 물어봐 주세요", "담당자에게 확인해 주세요"))
    );
    private static final Pattern PHRASE = Pattern.compile(PHRASES.keySet().stream()
            .sorted((a, b) -> Integer.compare(b.length(), a.length()))
            .map(key -> Pattern.quote(key) + (key.endsWith("다") ? "(?![가-힣])" : ""))
            .collect(Collectors.joining("|")));

    private final PiiMasker piiMasker;
    private final GlossaryTermRepository glossary;
    private final ExplanationWriter writer;

    public record Result(EasyTextResponse data, List<ApiWarning> warnings) {
    }

    public EasyTextService(PiiMasker piiMasker, GlossaryTermRepository glossary, ExplanationWriter writer) {
        this.piiMasker = piiMasker;
        this.glossary = glossary;
        this.writer = writer;
    }

    public Result convert(EasyTextRequest request) {
        String text = request.text();
        if (text == null || text.isBlank()) {
            throw new ApiException(ErrorCode.INVALID_INPUT, "쉽게 바꿀 안내문을 적어 주세요", "text");
        }
        if (text.codePointCount(0, text.length()) > MAX_LENGTH) {
            throw new ApiException(ErrorCode.TEXT_TOO_LONG, ErrorCode.TEXT_TOO_LONG.defaultMessage(), "text");
        }
        var masked = piiMasker.maskNotice(text.strip());
        String cleaned = masked.text();
        var terms = glossary.findAllByOrderByTermAsc().stream().map(GlossaryTermEntity::toItem)
                .filter(item -> cleaned.contains(item.term())).toList();

        var candidates = new LinkedHashMap<String, List<String>>();
        PHRASE.matcher(cleaned).results().forEach(match -> candidates.put(match.group(), PHRASES.get(match.group())));
        var warnings = new ArrayList<ApiWarning>();
        if (!masked.removedKinds().isEmpty()) {
            warnings.add(new ApiWarning("PII_REMOVED", "연락처처럼 보이는 내용은 빼고 읽었어요"));
        }
        // 모델에는 원문이 아닌 서버에 등록된 표현과 선택지만 전달한다.
        String level = "very_easy".equals(request.level()) ? "very_easy" : "easy";
        var replacements = candidates.isEmpty() || !masked.removedKinds().isEmpty()
                ? Map.<String, String>of()
                : writer.choose(PROMPT, Map.of("level", level, "expressions", candidates))
                        .map(root -> validated(root.path("replacements"), candidates)).orElseGet(Map::of);
        String converted = PHRASE.matcher(cleaned).replaceAll(match -> replacements.getOrDefault(match.group(), match.group()));
        String generatedBy = converted.equals(cleaned) ? "template" : "llm";
        return new Result(new EasyTextResponse(converted, terms, generatedBy, masked.removedKinds()), List.copyOf(warnings));
    }

    private static Map<String, String> validated(JsonNode response, Map<String, List<String>> candidates) {
        if (!response.isObject()) {
            return Map.of();
        }
        var result = new LinkedHashMap<String, String>();
        for (var property : response.properties()) {
            List<String> allowed = candidates.get(property.getKey());
            String choice = property.getValue().asString(null);
            if (choice == null || !property.getValue().isString() || allowed == null || !allowed.contains(choice)) {
                return Map.of();
            }
            result.put(property.getKey(), choice);
        }
        return result;
    }
}
