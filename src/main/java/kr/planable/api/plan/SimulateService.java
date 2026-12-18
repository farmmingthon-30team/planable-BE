package kr.planable.api.plan;

import kr.planable.api.budget.BudgetCalculator;
import kr.planable.api.common.ApiException;
import kr.planable.api.common.ApiWarning;
import kr.planable.api.common.ErrorCode;
import kr.planable.api.meta.MetaService;
import kr.planable.api.plan.PlanAdapter.Prepared;
import kr.planable.api.plan.PlanDtos.NeedIn;
import kr.planable.api.plan.PlanDtos.OptionOut;
import kr.planable.api.plan.SimulateDtos.Month;
import kr.planable.api.plan.SimulateDtos.Note;
import kr.planable.api.plan.SimulateDtos.Row;
import kr.planable.api.plan.SimulateDtos.SimulateRequest;
import kr.planable.api.plan.SimulateDtos.SimulateResponse;
import kr.planable.api.plan.SimulateDtos.SixMonths;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * 피그마 B5 「더 옮기면 뭐가 달라질까요?」. 비율마다 엔진을 다시 불러 그 option_kind 안을 찾는다
 * (엔진은 전수탐색 + lexsort 라 같은 입력이면 같은 답이다. 저장해 둔 상태는 없다).
 * 더 옮기는 게 늘 이득이 아니라는 걸 보여 주는 게 목적이다. 전환율을 최대화하지 않는다.
 */
@Service
public class SimulateService {

    /** 전환하지 않는 안. 신청하는 전환율이 아니라 미참여 대안이다. */
    static final int NO_TRANSFER = 0;
    static final String DEFAULT_KIND = "balanced";
    static final String KEEP_CURRENT = "keep_current";
    private static final double EPS = 1e-9;

    public record Result(SimulateResponse data, List<ApiWarning> warnings) {
    }

    /** 한 비율을 계산한 중간 결과. */
    private record Calc(Row row, OptionOut option, Set<String> covered) {
    }

    private final PlanAdapter adapter;
    private final PlanService plans;

    public SimulateService(PlanAdapter adapter, PlanService plans) {
        this.adapter = adapter;
        this.plans = plans;
    }

    public Result simulate(SimulateRequest req) {
        String kind = req.optionKind() == null || req.optionKind().isBlank() ? DEFAULT_KIND : req.optionKind().strip();
        String engineLabel = PlanService.KIND_BY_ENGINE_LABEL.entrySet().stream()
                .filter(e -> e.getValue().equals(kind)).map(Map.Entry::getKey).findFirst()
                .orElseThrow(() -> new ApiException(ErrorCode.NOT_FOUND, ErrorCode.NOT_FOUND.defaultMessage(), "option_kind"));
        List<Integer> ratios = ratios(req.ratios());

        Prepared original = adapter.prepare(req.input()); // 입력 검증(비율·욕구·지역 등)은 #11 과 같다
        Integer current = currentRatio(original);
        Prepared p = original.withAllRatiosOpen();          // 비율은 이 표가 정한다

        long deadline = plans.deadline();
        List<Calc> calcs = new ArrayList<>();
        for (int r : ratios) {
            calcs.add(r == NO_TRANSFER ? noTransfer() : transfer(p, r, kind, engineLabel, current, deadline));
        }

        Integer recommended = recommend(p, calcs, kind);
        List<Row> rows = calcs.stream().map(c -> withRecommended(c.row(), recommended)).toList();
        Calc forSix = calcs.stream().filter(c -> recommended != null && c.row().ratio() == recommended).findFirst()
                .or(() -> calcs.stream().filter(c -> c.row().current() && c.row().feasible()).findFirst())
                .orElse(null);

        List<ApiWarning> warnings = new ArrayList<>();
        if (forSix != null && forSix.option() != null
                && forSix.option().items().stream().anyMatch(i -> "estimated".equals(i.priceStatus()))) {
            warnings.add(new ApiWarning("PRICE_ESTIMATED", "가정 금액이 들어 있어요. 실제 금액은 다를 수 있어요"));
        }
        if (!p.pilot()) {
            warnings.add(PlanService.notPilotWarning());
        }
        return new Result(new SimulateResponse(kind, rows, insight(p, calcs), sixMonths(p, forSix)), warnings);
    }

    // ---- 비율 한 줄 ----

    private static Calc noTransfer() {
        // 아무것도 사지 않으므로 채움 정도는 0 이다.
        Row row = new Row(NO_TRANSFER, 0, 0, 0.0, true, 0, null, false, false, false);
        return new Calc(row, null, Set.of());
    }

    private Calc transfer(Prepared p, int r, String kind, String engineLabel, Integer current, long deadline) {
        long budget = PlanService.budgetKrw(p, r);
        long lost = PlanService.careMinutesLost(p, r);
        long shortage = PlanService.careShortage(p, r);
        boolean isCurrent = current != null && current == r;
        if (shortage > 0) {
            String reason = "꼭 남겨야 할 돌봄 시간보다 " + BudgetCalculator.durationText(shortage) + " 모자라요";
            return new Calc(new Row(r, budget, lost, null, false, shortage, reason, false, isCurrent, true), null, Set.of());
        }
        if (KEEP_CURRENT.equals(kind)) {
            // 0% 안을 고르면 비율을 올려도 사는 것이 없다. 엔진을 부를 필요가 없다.
            return new Calc(new Row(r, budget, lost, 0.0, true, 0, null, false, isCurrent, true), null, Set.of());
        }
        Map<String, Object> res = plans.solveWithin(p, r, deadline);
        if (!"ok".equals(res.get("status"))) {
            String code = res.get("reasons") instanceof List<?> l && !l.isEmpty() ? String.valueOf(l.get(0)) : "hold";
            String reason = PlanService.REASON_TEXT.getOrDefault(code, PlanService.REASON_TEXT.get("hold"));
            return new Calc(new Row(r, budget, lost, null, true, 0, reason, false, isCurrent, true), null, Set.of());
        }
        Map<String, Object> plan = PlanService.plans(res).get(engineLabel);
        if (plan == null) {
            String reason = "이 비율에서는 '" + engineLabel + "' 안이 나오지 않아요";
            return new Calc(new Row(r, budget, lost, null, true, 0, reason, false, isCurrent, true), null, Set.of());
        }
        OptionOut o = plans.option(p, r, budget, lost, kind, engineLabel, plan,
                PlanService.blocked(p, PlanService.stringMap(res.get("item_gates"))));
        Set<String> covered = PlanService.coveredNeeds(p, PlanService.itemKeys(plan));
        return new Calc(new Row(r, budget, lost, o.fillRate(), true, 0, null, false, isCurrent, true), o, covered);
    }

    private static Row withRecommended(Row r, Integer recommended) {
        boolean rec = recommended != null && recommended == r.ratio();
        return new Row(r.ratio(), r.budgetKrw(), r.careMinutesLost(), r.fillRate(), r.feasible(), r.shortageMinutes(),
                r.reason(), rec, r.current(), r.isApplicationRatio());
    }

    /**
     * #11 과 같은 기준: 필수 돌봄을 지키는 신청 비율 중, 욕구를 다 채우는 가장 작은 비율. 없으면 가장 많이 채우는
     * 비율(같으면 작은 것). 필수 돌봄을 지키는 신청 비율이 하나도 없으면 0% 안.
     */
    private static Integer recommend(Prepared p, List<Calc> calcs, String kind) {
        boolean hasZero = calcs.stream().anyMatch(c -> c.row().ratio() == NO_TRANSFER);
        if (KEEP_CURRENT.equals(kind)) {
            return hasZero ? NO_TRANSFER : null;
        }
        List<Calc> ok = calcs.stream().filter(c -> c.row().isApplicationRatio() && c.row().feasible()).toList();
        if (ok.isEmpty()) {
            return hasZero ? NO_TRANSFER : null;
        }
        Calc best = null;
        for (Calc c : ok) { // ratios 는 오름차순
            if (c.option() == null) {
                continue;
            }
            if (c.covered().size() == p.needs().size()) {
                return c.row().ratio();
            }
            if (best == null || c.covered().size() > best.covered().size()) {
                best = c;
            }
        }
        return best == null || best.covered().isEmpty() ? null : best.row().ratio();
    }

    // ---- insight ----

    private static Note insight(Prepared p, List<Calc> calcs) {
        Calc limit = calcs.stream().filter(c -> c.row().isApplicationRatio() && !c.row().feasible()).findFirst().orElse(null);
        if (limit != null) {
            return new Note("CARE_LIMIT", String.format("%d%%부터는 꼭 남겨야 할 돌봄 시간이 %s 모자라요",
                    limit.row().ratio(), BudgetCalculator.durationText(limit.row().shortageMinutes())));
        }
        List<Calc> filled = calcs.stream()
                .filter(c -> c.row().isApplicationRatio() && c.row().feasible() && c.row().fillRate() != null).toList();
        if (filled.size() < 2) {
            return null;
        }
        Calc lo = filled.get(0);
        Calc hi = filled.get(filled.size() - 1);
        if (hi.row().fillRate() <= lo.row().fillRate() + EPS) {
            long more = hi.row().careMinutesLost() - lo.row().careMinutesLost();
            String text = more > 0
                    ? String.format("%d%%에서 %d%%로 더 옮겨도 채워지는 정도는 같고, 활동지원 시간만 %s 더 줄어요",
                    lo.row().ratio(), hi.row().ratio(), BudgetCalculator.durationText(more))
                    : String.format("%d%%에서 %d%%로 더 옮겨도 채워지는 정도는 같아요", lo.row().ratio(), hi.row().ratio());
            return new Note("SAME_FILL_MORE_LOSS", text);
        }
        // 가장 많이 채우는 정도에 처음 닿는 비율을 말한다. 그보다 더 옮겨도 더 채워지지 않는다.
        double top = filled.stream().mapToDouble(c -> c.row().fillRate()).max().orElse(0);
        Calc reach = filled.stream().filter(c -> c.row().fillRate() >= top - EPS).findFirst().orElse(hi);
        List<String> gained = p.needs().stream()
                .filter(n -> reach.covered().contains(n.id()) && !lo.covered().contains(n.id()))
                .map(SimulateService::needLabel).toList();
        String text = gained.isEmpty()
                ? String.format("%d%%까지 옮기면 채워지는 정도가 %d%%에서 %d%%로 올라요", reach.row().ratio(),
                Math.round(lo.row().fillRate() * 100), Math.round(reach.row().fillRate() * 100))
                : String.format("%d%%까지 옮기면 %s까지 채울 수 있어요", reach.row().ratio(),
                gained.stream().map(l -> "'" + l + "'").collect(Collectors.joining(", ")));
        if (reach != hi) {
            text += ". 그보다 더 옮겨도 더 채워지지 않아요";
        }
        return new Note("MORE_FILL", text);
    }

    private static String needLabel(NeedIn n) {
        return n.label() == null || n.label().isBlank() ? n.id() : n.label();
    }

    // ---- 6개월 전개 (엔진 밖 산수) ----

    /**
     * 6개월 전개. 이월은 고시 제2025-226호 제2장 제3호 바목이 근거다: 안 쓴 월 한도액은 「본인의 월 한도액 범위 내에서」
     * 다음 달로 넘겨 쓸 수 있다. 그래서 한 달에 쓸 수 있는 돈(그달 전환액 + 이월)은 월 한도액을 넘지 않는다.
     * 월 한도액은 활동지원의 조정된 월 한도액(확장형·가족 조정 뒤)이고, 활동지원이 없으면 바우처 월 한도액의 합이다.
     * 당겨쓰기(다음 달에서 일부 당겨 사용)는 세부기준이 고시에 없어 넣지 않는다. 미래 급여를 앞당겨 쓰지 않는다.
     */
    static SixMonths sixMonths(Prepared p, Calc c) {
        if (c == null) {
            return null;
        }
        long monthly = c.option() == null ? 0 : c.option().monthlyCostKrw();
        long oneTime = c.option() == null ? 0 : c.option().oneTimeCostKrw();
        long cap = carryoverCapKrw(p);
        List<Month> months = months(c.row().budgetKrw(), monthly, oneTime, cap);
        long transferTotal = months.stream().mapToLong(Month::transferKrw).sum();
        long expenseTotal = months.stream().mapToLong(Month::expenseKrw).sum();
        long unfundedTotal = months.stream().mapToLong(Month::unfundedKrw).sum();
        long expiredTotal = months.stream().mapToLong(Month::expiredKrw).sum();
        long carryEnd = months.isEmpty() ? 0 : months.get(months.size() - 1).carryoverKrw();
        List<Note> rules = List.of(
                new Note("CARRYOVER_WITHIN_LIMIT", "안 쓴 돈은 월 한도액 안에서 다음 달로 넘겨 쓸 수 있어요(고시 제2025-226호 제2장 제3호 바목)"),
                new Note("NO_ADVANCE_USE", "다음 달 돈을 미리 당겨 쓰는 것은 계산에 넣지 않았어요. 그 세부기준은 고시에 없어요"));
        List<Note> assumptions = List.of(
                new Note("SAME_MONTHLY_TRANSFER", "매달 같은 금액을 옮긴다고 두고 계산했어요"),
                new Note("ONE_TIME_FIRST_MONTH", "한 번 사는 물품은 첫 달에만 돈이 들어요"),
                new Note("PROJECTION_ONLY", "한 달 계산을 그대로 늘어놓은 표예요. 여섯 달을 한꺼번에 맞춘 계획이 아니에요"));
        return new SixMonths(c.row().ratio(), months, transferTotal, expenseTotal, unfundedTotal, carryEnd,
                cap, expiredTotal, rules, assumptions);
    }

    /** 이월 상한. 활동지원의 조정된 월 한도액, 활동지원이 없으면 바우처 월 한도액의 합. */
    static long carryoverCapKrw(Prepared p) {
        long activity = p.benefits().stream()
                .filter(b -> PlanAdapter.ACTIVITY_SUPPORT.equals(b.type().getBenefitCode()))
                .mapToLong(PlanAdapter.ResolvedBenefit::monthlyKrw).sum();
        return activity > 0 ? activity : p.benefits().stream().mapToLong(PlanAdapter.ResolvedBenefit::monthlyKrw).sum();
    }

    /**
     * available[t] = min(transfer + carryover[t-1], cap), expired[t] = 넘친 만큼,
     * covered[t] = min(expense[t], available[t]), carryover[t] = available[t] - covered[t].
     */
    static List<Month> months(long transfer, long monthlyExpense, long oneTime, long cap) {
        List<Month> months = new ArrayList<>();
        long carry = 0;
        for (int t = 1; t <= PlanAdapter.CAP_MONTHS; t++) {
            long expense = monthlyExpense + (t == 1 ? oneTime : 0);
            long offered = transfer + carry;
            long available = Math.min(offered, cap);
            long expired = offered - available;
            long covered = Math.min(expense, available);
            long unfunded = expense - covered;
            carry = available - covered;
            months.add(new Month(t, transfer, available, expense, covered, unfunded, carry, expired));
        }
        return months;
    }

    // ---- 입력 ----

    /** 기본값 [0, 10, 15, 20]. 0 이 아닌 값은 MetaService.ALLOWED_RATIOS 안이어야 한다. 중복은 빼고 오름차순. */
    static List<Integer> ratios(List<Integer> raw) {
        if (raw == null) {
            return Stream.concat(Stream.of(NO_TRANSFER), MetaService.ALLOWED_RATIOS.stream()).toList();
        }
        if (raw.isEmpty()) {
            throw new ApiException(ErrorCode.INVALID_INPUT, ErrorCode.INVALID_INPUT.defaultMessage(), "ratios");
        }
        TreeSet<Integer> out = new TreeSet<>();
        for (int i = 0; i < raw.size(); i++) {
            Integer r = raw.get(i);
            if (r == null) {
                throw new ApiException(ErrorCode.INVALID_INPUT, ErrorCode.INVALID_INPUT.defaultMessage(), "ratios[" + i + "]");
            }
            if (r != NO_TRANSFER && !MetaService.ALLOWED_RATIOS.contains(r)) {
                throw new ApiException(ErrorCode.RATIO_OUT_OF_RANGE, ErrorCode.RATIO_OUT_OF_RANGE.defaultMessage(), "ratios[" + i + "]");
            }
            out.add(r);
        }
        return List.copyOf(out);
    }

    /**
     * 입력의 지금 비율. 활동지원이 있으면 그 비율, 없으면 첫 바우처의 비율. ratio 가 null(아직 안 정함)이면 null.
     * (바우처를 먼저 고른 뒤 ratio 를 꺼낸다. ratio 로 map 한 뒤 findFirst 하면 null 원소에서 NPE 가 난다.)
     */
    private static Integer currentRatio(Prepared p) {
        return p.benefits().stream()
                .sorted((a, b) -> Boolean.compare(!PlanAdapter.ACTIVITY_SUPPORT.equals(a.type().getBenefitCode()),
                        !PlanAdapter.ACTIVITY_SUPPORT.equals(b.type().getBenefitCode())))
                .findFirst()
                .map(b -> b.input().ratio())
                .orElse(null);
    }
}
