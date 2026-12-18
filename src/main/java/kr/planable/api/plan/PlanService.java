package kr.planable.api.plan;

import kr.planable.api.budget.BudgetCalculator;
import kr.planable.api.common.ApiException;
import kr.planable.api.common.ApiWarning;
import kr.planable.api.common.ErrorCode;
import kr.planable.api.meta.MetaService;
import kr.planable.api.meta.ServiceEntity;
import kr.planable.api.plan.PlanAdapter.Candidate;
import kr.planable.api.plan.PlanAdapter.Prepared;
import kr.planable.api.plan.PlanDtos.Blocked;
import kr.planable.api.plan.PlanDtos.Coverage;
import kr.planable.api.plan.PlanDtos.HardFilter;
import kr.planable.api.plan.PlanDtos.NeedIn;
import kr.planable.api.plan.PlanDtos.OptionItem;
import kr.planable.api.plan.PlanDtos.OptionOut;
import kr.planable.api.plan.PlanDtos.OtherProgram;
import kr.planable.api.plan.PlanDtos.PlanInput;
import kr.planable.api.plan.PlanDtos.PlanOptionsResponse;
import kr.planable.api.plan.PlanDtos.UncoveredReason;
import kr.planable.api.plan.PlanDtos.Why;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

@Service
public class PlanService {

    private static final Logger log = LoggerFactory.getLogger(PlanService.class);

    /** engine.choices() 가 내는 이름 → API kind. 엔진 이름이 기준이다. */
    static final Map<String, String> KIND_BY_ENGINE_LABEL = Map.of(
            "균형", "balanced",
            "돌봄 유지", "keep_care",
            "다른 목표 조합", "other_goals",
            "지출 절약", "save_cost",
            "현재 유지(비교용)", "keep_current");

    static final Map<String, String> KIND_TEXT = Map.of(
            "balanced", "목표를 가장 많이 채우는 안이에요",
            "keep_care", "돌봄 시간을 덜 잃는 안이에요",
            "other_goals", "다른 목표를 담는 안이에요",
            "save_cost", "돈을 덜 쓰는 안이에요",
            "keep_current", "전환하지 않고 지금 급여를 그대로 두는 안이에요. 신청하는 전환율이 아니에요");

    static final String KEEP_CURRENT_LABEL = "현재 유지(비교용)";

    static final Map<String, String> REASON_TEXT = Map.ofEntries(
            Map.entry("not_selected", "고른 비율로는 돈이 모자라거나 다른 목표와 함께 담을 수 없었어요"),
            Map.entry("excluded_by_user", "빼 달라고 한 품목이에요"),
            Map.entry("trimmed", "한 번에 비교할 수 있는 품목 수를 넘어 이번 계산에서 빠졌어요"),
            Map.entry("confirmation_required", "가격이나 이용할 수 있는지를 먼저 확인해야 해요"),
            Map.entry("no_service", "이 목표에 맞는 품목이 아직 없어요"),
            Map.entry("hold", "조건을 모두 채우는 안을 찾지 못했어요"),
            Map.entry("same_axis_as_requested", "같은 묶음에서 이용자가 적은 품목을 우선해서 이번 계산에 넣지 않았어요"),
            Map.entry("care_protected", "꼭 남겨야 할 돌봄 시간을 지키면 이 목표에 쓸 돈이 남지 않아요"),
            // engine.build() 의 보류 이유
            Map.entry("minimum_care_already_unmet", "남겨 둘 돌봄 시간이 지금 받는 시간보다 많아요"),
            Map.entry("locked_item_requires_confirmation", "꼭 넣기로 한 품목을 먼저 확인해야 해요"),
            Map.entry("essential_goals_jointly_infeasible", "꼭 필요한 목표를 한꺼번에 채울 수 없어요"),
            Map.entry("confirmed_packages_do_not_meet_joint_constraints", "확인된 품목만으로는 조건을 함께 채울 수 없어요"));

    /** 전환안은 최대 3개. 전환하지 않는 안(0%)은 그 바깥에 따로 붙인다(options 최대 4개). */
    static final int MAX_TRANSFER_OPTIONS = 3;

    public record Result(PlanOptionsResponse data, List<ApiWarning> warnings) {
    }

    /** 비율 하나로 엔진을 돌린 결과. */
    private record Attempt(int ratio, Map<String, Object> engine, boolean ok, int covered) {
    }

    private final PlanAdapter adapter;
    private final EngineClient engine;
    private final Duration timeout;

    public PlanService(PlanAdapter adapter, EngineClient engine, @Value("${app.engine.timeout}") Duration timeout) {
        this.adapter = adapter;
        this.engine = engine;
        this.timeout = timeout;
    }

    public Result options(PlanInput input) {
        return compute(input).result();
    }

    /** /plans/options 결과와 그 계산에 쓴 변환 값. /plans/detail 이 같은 안을 다시 찾을 때 쓴다. */
    record Computed(Prepared prepared, Result result) {
    }

    Computed compute(PlanInput input) {
        Prepared p = adapter.prepare(input);

        // ratio 가 null 인 바우처가 있으면 10·15·20 중 고른 일을 다 채우는 가장 작은 비율을 찾는다.
        List<Integer> asked = p.hasFlexibleRatio()
                ? MetaService.ALLOWED_RATIOS
                : List.of(p.benefits().get(0).input().ratio());
        // 필수 돌봄 보호: 활동지원 전환액을 분으로 바꾼 값이 (총 돌봄 − 필수 돌봄)을 넘는 비율은 쓰지 않는다.
        // 엔진 capacities() 는 쓸 수 있는 돈만 줄일 뿐 전환 자체를 막지 않으므로 여기서 거른다.
        // 지금 급여부터 필수 돌봄에 못 미치면(care_gap) 엔진이 잡으므로 이 검사를 건너뛴다.
        List<Integer> tries = asked;
        if (p.minimumCare() > 0 && p.minimumCare() <= p.careMinutes()) {
            tries = asked.stream().filter(r -> careShortage(p, r) == 0).toList();
            if (tries.isEmpty()) {
                int smallest = asked.get(0);
                return new Computed(p, careProtected(p, smallest, careShortage(p, smallest)));
            }
        }
        long deadline = deadline();
        Attempt best = null;
        for (int ratio : tries) {
            Map<String, Object> res = solveWithin(p, ratio, deadline);
            Attempt a = evaluate(p, ratio, res);
            if (best == null || a.covered() > best.covered()) {
                best = a; // 동점이면 먼저(작은 비율) 것을 둔다.
            }
            if (a.ok() && a.covered() == p.needs().size()) {
                break;
            }
        }
        if (System.nanoTime() > deadline) {
            throw new ApiException(ErrorCode.ENGINE_TIMEOUT);
        }
        return new Computed(p, build(p, best));
    }

    /** 엔진 호출 전체 제한 시간(app.engine.timeout)의 끝 시각. 여러 번 불러도 합쳐서 이 안이어야 한다. */
    long deadline() {
        return System.nanoTime() + timeout.toNanos();
    }

    /** 남은 시간 안에서 엔진을 한 번 부른다. 시간이 다 됐으면 ENGINE_TIMEOUT. */
    Map<String, Object> solveWithin(Prepared p, int ratio, long deadline) {
        long left = deadline - System.nanoTime();
        if (left <= 0) {
            throw new ApiException(ErrorCode.ENGINE_TIMEOUT);
        }
        Map<String, Object> res = engine.solve(adapter.solveRequest(p, ratio), Duration.ofNanos(left));
        if (System.nanoTime() > deadline) {
            throw new ApiException(ErrorCode.ENGINE_TIMEOUT);
        }
        return res;
    }

    /** 전환액 합계(원). 바우처마다 BudgetCalculator 로 계산한다. */
    static long budgetKrw(Prepared p, int flexibleRatio) {
        return p.benefits().stream()
                .mapToLong(b -> BudgetCalculator.budgetKrw(b.tier().getMonthlyKrw(), b.ratio(flexibleRatio)))
                .sum();
    }

    /**
     * 필수 돌봄(constraints.min_care_minutes)보다 모자라는 분. 활동지원 전환분을 분으로 바꾼 값이
     * (총 돌봄 − 필수 돌봄)을 넘는 만큼이다. 필수 돌봄이 없으면 0.
     */
    static long careShortage(Prepared p, int flexibleRatio) {
        if (p.minimumCare() <= 0) {
            return 0L;
        }
        long slack = p.careMinutes() - p.minimumCare();
        return Math.max(0L, careMinutesLost(p, flexibleRatio) - slack);
    }

    private Attempt evaluate(Prepared p, int ratio, Map<String, Object> res) {
        boolean ok = "ok".equals(res.get("status"));
        int covered = 0;
        if (ok) {
            Map<String, Object> balanced = plans(res).get("균형");
            covered = balanced == null ? 0 : coveredNeeds(p, itemKeys(balanced)).size();
        }
        return new Attempt(ratio, res, ok, covered);
    }

    /**
     * 어느 비율도 필수 돌봄을 지키지 못할 때. 엔진을 부르지 않고 0% 안 하나만 추천으로 낸다(status ok, 에러 아님).
     * 불가능한 비율을 사유와 함께 보여 주는 일은 /simulate/ratios 의 몫이라 여기서는 추천에서 빼기만 한다.
     */
    private Result careProtected(Prepared p, int ratio, long shortfallMinutes) {
        List<Blocked> blocked = blocked(p, Map.of());
        List<ApiWarning> warnings = new ArrayList<>();
        warnings.add(new ApiWarning("CARE_PROTECTED", String.format(
                "%d%%로 옮기면 활동지원 돌봄이 %s 줄어 꼭 남겨야 할 시간보다 %s 모자라요. 지금 급여를 그대로 두는 안을 추천해요",
                ratio, BudgetCalculator.durationText(careMinutesLost(p, ratio)), BudgetCalculator.durationText(shortfallMinutes))));
        if (!p.pilot()) {
            warnings.add(notPilotWarning());
        }
        List<UncoveredReason> uncovered = p.needs().stream()
                .map(n -> new UncoveredReason(n.id(), "care_protected", REASON_TEXT.get("care_protected"), null))
                .toList();
        return new Result(new PlanOptionsResponse("ok", null, p.pilot(), !p.pilot(),
                List.of(noTransfer(p, true, blocked)), uncovered, otherPrograms(p)), warnings);
    }

    static List<Blocked> blocked(Prepared p, Map<String, String> gates) {
        List<Blocked> blocked = new ArrayList<>();
        gates.forEach((k, v) -> {
            if (!"allow".equals(v)) {
                blocked.add(new Blocked(k, v));
            }
        });
        p.excluded().forEach(code -> blocked.add(new Blocked(code, "excluded_by_user")));
        p.axisPinned().forEach(code -> blocked.add(new Blocked(code, "same_axis_as_requested")));
        p.trimmed().forEach(code -> blocked.add(new Blocked(code, "trimmed")));
        return blocked;
    }

    static ApiWarning notPilotWarning() {
        return new ApiWarning("NOT_PILOT_REGION",
                "이 지역은 개인예산제 시범지역이 아니에요. 모의계산이며 실제 신청·승인·선정과는 관계없어요");
    }

    private static List<OtherProgram> otherPrograms(Prepared p) {
        return p.programs().stream()
                .map(r -> new OtherProgram(r.name(), r.level(), r.target(), r.howToApply(), r.why(), r.matchMethod(), r.source()))
                .toList();
    }

    private Result build(Prepared p, Attempt a) {
        Map<String, Object> res = a.engine();
        Map<String, String> gates = stringMap(res.get("item_gates"));
        List<Blocked> blocked = blocked(p, gates);

        long budget = budgetKrw(p, a.ratio());
        long careLost = careMinutesLost(p, a.ratio());

        List<OptionOut> options = new ArrayList<>();
        List<ApiWarning> warnings = new ArrayList<>();
        // 필수 돌봄을 지키는 전환안이 하나도 없으면 전환하지 않는 안(0%)을 추천한다.
        boolean careBlocked = careBlocked(p, a);
        boolean hold = !careBlocked && (!a.ok() || a.covered() == 0);
        Set<String> recommendedItems = Set.of();

        if (!hold && !careBlocked) {
            for (Map.Entry<String, Map<String, Object>> e : plans(res).entrySet()) {
                String kind = KIND_BY_ENGINE_LABEL.get(e.getKey());
                if (kind == null) {
                    log.warn("모르는 엔진 선택지 이름: {}", e.getKey());
                    continue;
                }
                if ("keep_current".equals(kind) || itemKeys(e.getValue()).isEmpty()) {
                    // 0% 안은 아래에서 늘 따로 붙인다. 엔진이 빈 조합을 다른 이름(예: 다른 목표 조합)으로 내도
                    // 그건 '전환하고 아무것도 안 사는 안'이 아니라 0% 안과 같으므로 전환안에서 뺀다.
                    continue;
                }
                if (options.size() >= MAX_TRANSFER_OPTIONS) {
                    break;
                }
                OptionOut o = option(p, a.ratio(), budget, careLost, kind, e.getKey(), e.getValue(), blocked);
                options.add(o);
                if (o.recommended()) {
                    recommendedItems = itemKeys(e.getValue());
                }
            }
        }
        options.add(noTransfer(p, careBlocked, blocked));

        boolean estimated = options.stream().flatMap(o -> o.items().stream())
                .anyMatch(i -> "estimated".equals(i.priceStatus()));
        if (estimated) {
            warnings.add(new ApiWarning("PRICE_ESTIMATED", "가정 금액이 들어 있어요. 실제 금액은 다를 수 있어요"));
        }
        if (careBlocked) {
            warnings.add(new ApiWarning("CARE_PROTECTED",
                    "꼭 남겨야 할 돌봄 시간을 지키면 옮길 수 있는 돈이 없어요. 지금 급여를 그대로 두는 안을 추천해요"));
        }
        if (hold) {
            warnings.add(new ApiWarning("PLAN_HOLD", REASON_TEXT.get("hold")));
        }
        if (!p.pilot()) {
            warnings.add(notPilotWarning());
        }

        // 엔진이 보류 이유를 주면(care_gap 등) 그 코드를, 아니면 'hold' 를 쓴다.
        String engineReason = res.get("reasons") instanceof List<?> reasons && !reasons.isEmpty()
                ? String.valueOf(reasons.get(0)) : null;
        List<UncoveredReason> uncoveredReasons = new ArrayList<>();
        Set<String> covered = (hold || careBlocked) ? Set.of() : coveredNeeds(p, recommendedItems);
        for (NeedIn n : p.needs()) {
            if (covered.contains(n.id())) {
                continue;
            }
            String reason;
            String fallback;
            if (careBlocked) {
                reason = engineReason != null ? engineReason : "care_protected";
                fallback = REASON_TEXT.get("care_protected");
            } else if (hold) {
                reason = engineReason != null ? engineReason : "hold";
                fallback = REASON_TEXT.get("hold");
            } else {
                reason = reasonFor(p, n, gates);
                fallback = REASON_TEXT.get("not_selected");
            }
            uncoveredReasons.add(new UncoveredReason(n.id(), reason, REASON_TEXT.getOrDefault(reason, fallback),
                    null)); // 물어볼 곳: 기관 안내 자료가 없어 비워 둔다(확인 필요)
        }

        List<OtherProgram> others = otherPrograms(p);

        // 0% 를 추천할 때 recommended_ratio 는 null 이다(0 은 신청하는 전환율이 아니다).
        Integer recommendedRatio = careBlocked ? null : a.ratio();
        return new Result(new PlanOptionsResponse(hold ? "hold" : "ok", recommendedRatio, p.pilot(), !p.pilot(),
                options, uncoveredReasons, others), warnings);
    }

    /**
     * 줄어드는 돌봄 시간(분)은 지출액이 아니라 전환액 기준이다. 비율을 신청하면 그 금액이 통째로 전환되고
     * 안 쓴 돈은 다음 달로 이월될 뿐 활동지원 시간으로 돌아오지 않기 때문이다(/budget/preview 와 같은 식).
     * 활동지원 전환분만 돌봄 분으로 바꾼다. 주간활동·방과후·발달재활 전환분은 돌봄 공백이 아니다.
     *
     * 한계: 엔진의 care_lost_minutes 와 목적함수(objective = gain - retain_cost * care_loss / care_minutes)는
     * 여전히 지출액 기준이라, 엔진은 비싼 안을 실제보다 덜 불리하게 본다. engine.py 를 고칠 수 없어
     * 표시 값만 바로잡은 것이고 최적화는 고치지 않았다.
     */
    static long careMinutesLost(Prepared p, int flexibleRatio) {
        return p.benefits().stream()
                .filter(b -> PlanAdapter.ACTIVITY_SUPPORT.equals(b.type().getBenefitCode()))
                .mapToLong(b -> {
                    Long m = BudgetCalculator.careMinutesLost(b.tier().getMonthlyKrw(), b.ratio(flexibleRatio), p.careRate());
                    return m == null ? 0L : m;
                })
                .sum();
    }

    /**
     * 필수 돌봄(constraints.min_care_minutes)을 지키는 전환안이 없는가.
     * 엔진이 care_gap(지금 이미 모자람)을 냈거나, 돌봄을 지키고 나면 옮길 수 있는 돈이 0원일 때다.
     */
    private static boolean careBlocked(Prepared p, Attempt a) {
        Map<String, Object> res = a.engine();
        if ("care_gap".equals(res.get("status"))) {
            return true;
        }
        if (!a.ok() || p.minimumCare() <= 0) {
            return false;
        }
        Map<String, Object> any = plans(res).values().stream().findFirst().orElse(null);
        if (any == null) {
            return false;
        }
        // explain(): budgeted_won + remaining_convertible_won = 돌봄 보호 뒤 옮길 수 있는 돈 전체
        if (!(any.get("budgeted_won") instanceof Number spent) || !(any.get("remaining_convertible_won") instanceof Number left)) {
            return false;
        }
        return spent.longValue() + left.longValue() <= 0;
    }

    /** 전환하지 않는 안(0%). 엔진 '현재 유지(비교용)'와 같은 빈 조합이다. ratio 는 null(신청하는 전환율이 아니다). */
    static OptionOut noTransfer(Prepared p, boolean recommended, List<Blocked> blocked) {
        List<String> all = p.needs().stream().map(NeedIn::id).toList();
        return new OptionOut("opt_keep_current", "keep_current", KEEP_CURRENT_LABEL, recommended, "draft",
                null, 0, 0, 0, 0, 0L, new Coverage(0, all.size()), 0.0, List.of(), all,
                List.of(new Why("keep_current", null, KIND_TEXT.get("keep_current"))),
                new HardFilter(true, blocked), false, List.of());
    }

    OptionOut option(Prepared p, Integer ratio, long budget, long careLost, String kind, String engineLabel,
                             Map<String, Object> plan, List<Blocked> blocked) {
        List<OptionItem> items = new ArrayList<>();
        List<String> programNames = new ArrayList<>();
        long monthly = 0;
        long oneTime = 0;
        for (Map<String, Object> it : list(plan.get("items"))) {
            String key = String.valueOf(it.get("id"));
            long nominal = ((Number) it.get("nominal_won")).longValue();
            if (key.startsWith(PlanAdapter.PROGRAM_KEY_PREFIX)) {
                // 다른 제도로 해결하는 항목(price=0, alternative). 이 지갑에서 돈이 나가지 않는다.
                String id = key.substring(PlanAdapter.PROGRAM_KEY_PREFIX.length());
                String name = p.programs().stream().filter(r -> r.programId().equals(id))
                        .map(PlanAdapter.ProgramRow::name).findFirst().orElse(id);
                programNames.add(name);
                items.add(new OptionItem(key, name, 0, "confirmed"));
                continue;
            }
            Candidate c = p.candidate(key);
            String status = c == null ? "unknown" : c.priceStatus();
            items.add(new OptionItem(key, c == null ? key : c.service().getLabel(), nominal, status));
            if (c != null && c.priced()) { // 확정 금액 합계에는 confirmed·estimated 만
                if (c.oneTime()) {
                    oneTime += nominal;
                } else {
                    monthly += nominal;
                }
            }
        }
        Set<String> keys = itemKeys(plan);
        Set<String> coveredIds = coveredNeeds(p, keys);
        List<String> uncovered = p.needs().stream().map(NeedIn::id).filter(id -> !coveredIds.contains(id)).toList();

        List<Why> why = new ArrayList<>();
        why.add(new Why(kind, null, KIND_TEXT.get(kind)));
        for (NeedIn n : p.needs()) {
            if (!coveredIds.contains(n.id())) {
                continue;
            }
            String svc = matchingService(p, n, keys);
            String svcLabel = svc == null ? "" : p.services().get(svc).getLabel();
            String needLabel = n.label() == null || n.label().isBlank() ? n.id() : n.label();
            why.add(new Why("need_covered", n.id(), "'" + needLabel + "' 목표에 '" + svcLabel + "'을(를) 담았어요"));
        }

        Map<String, Object> coverage = mapOf(plan.get("goal_coverage"));
        double fill = coverage.isEmpty() ? 0.0
                : coverage.values().stream().mapToDouble(v -> ((Number) v).doubleValue()).average().orElse(0.0);

        return new OptionOut(
                "opt_" + kind, kind, engineLabel, "balanced".equals(kind), String.valueOf(plan.get("status")),
                ratio, budget, monthly, oneTime, budget - monthly - oneTime,
                careLost,
                new Coverage(coveredIds.size(), p.needs().size()),
                Math.round(fill * 10000.0) / 10000.0,
                items, uncovered, why, new HardFilter(true, blocked),
                !programNames.isEmpty(), programNames);
    }

    /** 품목이 정해진 욕구는 그 품목이 들었을 때, 품목 없이 영역만 있으면 그 영역 품목이 하나라도 들었을 때 채운 것으로 본다. */
    static Set<String> coveredNeeds(Prepared p, Set<String> keys) {
        Set<String> out = new LinkedHashSet<>();
        for (NeedIn n : p.needs()) {
            if (matchingService(p, n, keys) != null) {
                out.add(n.id());
            }
        }
        return out;
    }

    static String matchingService(Prepared p, NeedIn n, Set<String> keys) {
        if (n.item() != null && !n.item().isBlank()) {
            return keys.contains(n.item().strip()) ? n.item().strip() : null;
        }
        for (String k : keys) {
            ServiceEntity s = p.services().get(k);
            if (s != null && s.getDomainCode().equals(n.domain().strip())) {
                return k;
            }
        }
        return null;
    }

    private static String reasonFor(Prepared p, NeedIn n, Map<String, String> gates) {
        if (n.item() == null || n.item().isBlank()) {
            List<String> inDomain = p.services().values().stream()
                    .filter(s -> s.getDomainCode().equals(n.domain().strip())).map(ServiceEntity::getServiceCode).toList();
            if (inDomain.isEmpty()) {
                return "no_service";
            }
            return p.axisPinned().containsAll(inDomain) ? "same_axis_as_requested" : "not_selected";
        }
        String code = n.item().strip();
        if (p.excluded().contains(code)) {
            return "excluded_by_user";
        }
        if (p.trimmed().contains(code)) {
            return "trimmed";
        }
        String gate = gates.get(code);
        if (gate != null && !"allow".equals(gate)) {
            return gate;
        }
        return "not_selected";
    }

    // ---- 엔진 JSON 읽기 ----

    @SuppressWarnings("unchecked")
    static Map<String, Map<String, Object>> plans(Map<String, Object> res) {
        Object v = res.get("plans");
        return v instanceof Map<?, ?> m ? (Map<String, Map<String, Object>>) m : new LinkedHashMap<>();
    }

    static Set<String> itemKeys(Map<String, Object> plan) {
        Set<String> out = new LinkedHashSet<>();
        for (Map<String, Object> it : list(plan.get("items"))) {
            out.add(String.valueOf(it.get("id")));
        }
        return out;
    }

    @SuppressWarnings("unchecked")
    private static List<Map<String, Object>> list(Object v) {
        return v instanceof List<?> l ? (List<Map<String, Object>>) l : List.of();
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> mapOf(Object v) {
        return v instanceof Map<?, ?> m ? (Map<String, Object>) m : Map.of();
    }

    static Map<String, String> stringMap(Object v) {
        Map<String, String> out = new LinkedHashMap<>();
        mapOf(v).forEach((k, val) -> out.put(k, String.valueOf(val)));
        return out;
    }
}
