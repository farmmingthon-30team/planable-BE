package kr.planable.api.plan;

import kr.planable.api.common.ApiException;
import kr.planable.api.common.ApiWarning;
import kr.planable.api.common.ErrorCode;
import kr.planable.api.meta.DomainEntity;
import kr.planable.api.meta.DomainRepository;
import kr.planable.api.meta.MetaService;
import kr.planable.api.meta.ServiceRepository;
import kr.planable.api.plan.PlanDtos.Locks;
import kr.planable.api.plan.PlanDtos.OptionItem;
import kr.planable.api.plan.PlanDtos.OptionOut;
import kr.planable.api.plan.PlanDtos.PlanInput;
import kr.planable.api.plan.PlanDtos.PlanOptionsResponse;
import kr.planable.api.plan.ReviseDtos.Command;
import kr.planable.api.plan.ReviseDtos.PlanDiff;
import kr.planable.api.plan.ReviseDtos.ReviseRequest;
import kr.planable.api.plan.ReviseDtos.ReviseResponse;
import org.springframework.stereotype.Service;

import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;

@Service
public class ReviseService {

    public record Result(ReviseResponse data, List<ApiWarning> warnings) {
    }

    private final PlanService plans;
    private final ServiceRepository services;
    private final DomainRepository domains;

    public ReviseService(PlanService plans, ServiceRepository services, DomainRepository domains) {
        this.plans = plans;
        this.services = services;
        this.domains = domains;
    }

    public Result revise(ReviseRequest request) {
        String kind = request.optionKind() == null || request.optionKind().isBlank()
                ? DetailService.DEFAULT_KIND : request.optionKind().strip();
        if (!PlanService.KIND_BY_ENGINE_LABEL.containsValue(kind)) {
            throw new ApiException(ErrorCode.NOT_FOUND, ErrorCode.NOT_FOUND.defaultMessage(), "option_kind");
        }

        PlanInput revised = applyCommands(request.input(), request.commands());
        PlanService.Result previous = plans.options(request.input());
        PlanService.Result next = plans.options(revised);
        OptionOut before = findOption(previous.data(), kind);
        OptionOut after = findOption(next.data(), kind);
        PlanDiff diff = before == null || after == null ? null : compare(before, after);
        var warnings = new LinkedHashSet<>(next.warnings());
        if (before == null) {
            warnings.add(new ApiWarning("BEFORE_OPTION_UNAVAILABLE", "수정 전에는 선택한 계획을 만들 수 없었어요"));
        }
        if (after == null) {
            warnings.add(new ApiWarning("REVISED_OPTION_UNAVAILABLE", "바꾼 조건으로는 선택한 계획을 만들 수 없어요"));
        }
        return new Result(new ReviseResponse(revised, before, after, next.data(), diff, request.commands()),
                List.copyOf(warnings));
    }

    private PlanInput applyCommands(PlanInput input, List<Command> commands) {
        Locks locks = input.locks();
        var fixed = lockCodes(locks == null ? null : locks.fixed());
        var excluded = lockCodes(locks == null ? null : locks.excluded());
        List<String> priority = input.priority();
        var benefits = input.benefits();
        boolean locksChanged = false;
        for (int i = 0; i < commands.size(); i++) {
            Command command = commands.get(i);
            String field = "commands[" + i + "]";
            String type = command.type().strip();
            switch (type) {
                case "FIX_ITEM" -> fixed.add(serviceCode(command.service(), field));
                case "UNFIX_ITEM" -> fixed.remove(serviceCode(command.service(), field));
                case "EXCLUDE_ITEM" -> excluded.add(serviceCode(command.service(), field));
                case "INCLUDE_ITEM" -> excluded.remove(serviceCode(command.service(), field));
                case "SET_PRIORITY" -> priority = priority(command.priority(), field);
                case "SET_RATIO" -> {
                    Integer ratio = command.ratio();
                    if (ratio == null || !MetaService.ALLOWED_RATIOS.contains(ratio)) {
                        throw new ApiException(ErrorCode.RATIO_OUT_OF_RANGE, ErrorCode.RATIO_OUT_OF_RANGE.defaultMessage(),
                                field + ".ratio");
                    }
                    benefits = benefits.stream().map(benefit -> benefit.withRatio(ratio)).toList();
                }
                case "RESET_LOCKS" -> {
                    fixed.clear();
                    excluded.clear();
                }
                default -> throw new ApiException(ErrorCode.INVALID_INPUT, "지원하지 않는 수정 명령이에요", field + ".type");
            }
            locksChanged |= !"SET_PRIORITY".equals(type) && !"SET_RATIO".equals(type);
        }
        if (!Collections.disjoint(fixed, excluded)) {
            throw new ApiException(ErrorCode.INVALID_INPUT, "같은 품목을 고정하고 빼려고 했어요", "locks");
        }
        Locks revisedLocks = locksChanged ? new Locks(List.copyOf(fixed), List.copyOf(excluded)) : locks;
        return new PlanInput(input.profile(), benefits, input.needs(), priority, input.mobilityDifficulty(),
                input.constraints(), revisedLocks, input.enteredBy());
    }

    private List<String> priority(List<String> priority, String field) {
        if (priority == null || priority.stream().anyMatch(Objects::isNull)) {
            throw new ApiException(ErrorCode.INVALID_INPUT, "우선순위 목록을 적어 주세요", field + ".priority");
        }
        List<String> codes = priority.stream().map(String::strip).toList();
        Set<String> known = domains.findAllById(codes).stream()
                .map(DomainEntity::getDomainCode).collect(Collectors.toSet());
        if (!known.containsAll(codes)) {
            throw new ApiException(ErrorCode.UNSUPPORTED_VALUE, "등록된 생활영역을 골라 주세요", field + ".priority");
        }
        return codes;
    }

    private String serviceCode(String service, String field) {
        String code = service == null ? "" : service.strip();
        if (code.isEmpty() || services.findById(code).filter(item -> code.equals(item.getServiceCode())).isEmpty()) {
            throw new ApiException(ErrorCode.INVALID_INPUT, "등록된 품목을 골라 주세요", field + ".service");
        }
        return code;
    }

    private static Set<String> lockCodes(List<String> codes) {
        if (codes == null) {
            return new LinkedHashSet<>();
        }
        // 기존 입력 검증 전에도 잠금 코드를 동일한 형식으로 비교한다.
        return codes.stream().filter(Objects::nonNull).map(String::strip)
                .collect(Collectors.toCollection(LinkedHashSet::new));
    }

    private static OptionOut findOption(PlanOptionsResponse options, String kind) {
        return options.options().stream().filter(option -> option.kind().equals(kind)).findFirst().orElse(null);
    }

    private static PlanDiff compare(OptionOut before, OptionOut after) {
        Long careChange = before.careMinutesLost() == null || after.careMinutesLost() == null
                ? null : after.careMinutesLost() - before.careMinutesLost();
        return new PlanDiff(itemsOnlyIn(after, before), itemsOnlyIn(before, after),
                after.budgetKrw() - before.budgetKrw(), after.monthlyCostKrw() - before.monthlyCostKrw(),
                after.oneTimeCostKrw() - before.oneTimeCostKrw(), after.remainingKrw() - before.remainingKrw(),
                careChange, after.coverage().covered() - before.coverage().covered());
    }

    private static List<OptionItem> itemsOnlyIn(OptionOut option, OptionOut other) {
        Set<String> otherCodes = other.items().stream().map(OptionItem::service).collect(Collectors.toSet());
        return option.items().stream().filter(item -> !otherCodes.contains(item.service())).toList();
    }
}
