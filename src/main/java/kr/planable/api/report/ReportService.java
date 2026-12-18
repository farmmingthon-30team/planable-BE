package kr.planable.api.report;

import kr.planable.api.budget.BudgetCalculator;
import kr.planable.api.budget.MonthlyLimit;
import kr.planable.api.common.ApiException;
import kr.planable.api.common.ApiWarning;
import kr.planable.api.common.ErrorCode;
import kr.planable.api.plan.DetailDtos.DetailItem;
import kr.planable.api.plan.DetailDtos.DetailRequest;
import kr.planable.api.plan.DetailDtos.Source;
import kr.planable.api.plan.DetailService;
import kr.planable.api.plan.PlanAdapter;
import kr.planable.api.plan.PlanDtos.BenefitIn;
import kr.planable.api.plan.PlanDtos.PlanInput;
import kr.planable.api.plan.PlanService;
import kr.planable.api.plan.SimulateDtos.SimulateRequest;
import kr.planable.api.plan.SimulateService;
import kr.planable.api.report.ReportDtos.ReportRequest;
import kr.planable.api.report.ReportDtos.ReportResponse;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;

@Service
public class ReportService {

    private final ReportFormRepository forms;
    private final PlanService plans;
    private final PlanAdapter adapter;
    private final DetailService details;
    private final SimulateService simulations;

    public ReportService(
            ReportFormRepository forms,
            PlanService plans,
            PlanAdapter adapter,
            DetailService details,
            SimulateService simulations
    ) {
        this.forms = forms;
        this.plans = plans;
        this.adapter = adapter;
        this.details = details;
        this.simulations = simulations;
    }

    public record Result(
            ReportResponse data,
            List<ApiWarning> warnings
    ) {
    }

    public Result report(ReportRequest req) {

        // 1. 활성화된 계획서 양식 조회
        var form = forms.findFirstByActiveTrue()
                .orElseThrow(() -> new ApiException(
                        ErrorCode.NOT_FOUND,
                        "활성화된 계획서 양식이 없어요",
                        "form"
                ));

        // 2. 선택한 추천안 확인
        String kind = req.optionKind();

        if (kind == null || kind.isBlank()) {
            kind = "balanced";
        } else {
            kind = kind.strip();
        }

        if (!List.of(
                "balanced",
                "keep_care",
                "other_goals",
                "save_cost",
                "keep_current"
        ).contains(kind)) {
            throw new ApiException(
                    ErrorCode.NOT_FOUND,
                    "선택한 계획안을 찾을 수 없어요",
                    "option_kind"
            );
        }

        // 3. 요청한 전환 비율 검사
        Integer requestedRatio = req.ratio();

        if (requestedRatio != null && !List.of(10, 15, 20).contains(requestedRatio)) {
            throw new ApiException(
                    ErrorCode.RATIO_OUT_OF_RANGE,
                    ErrorCode.RATIO_OUT_OF_RANGE.defaultMessage(),
                    "ratio"
            );
        }

        PlanInput input = req.input();

        // 요청 비율이 있으면 모든 바우처에 같은 비율 적용
        if (requestedRatio != null) {
            input = withRatio(input, requestedRatio);
        }

        // 4. 기존 추천 서비스 호출
        var options = plans.options(input);
        var plan = options.data();

        Integer recommended = plan.recommendedRatio();

        int ratio;

        if (recommended == null || "keep_current".equals(kind)) {
            ratio = 0;
            kind = "keep_current";
        } else {
            ratio = requestedRatio == null
                    ? recommended
                    : requestedRatio;
        }

        // 현재 시뮬레이션은 공통 전환율만 지원
        if (ratio > 0) {
            for (var benefit : input.benefits()) {
                if (benefit.ratio() != null
                        && benefit.ratio() != ratio) {
                    throw new ApiException(
                            ErrorCode.INVALID_INPUT,
                            "계획서에 사용할 공통 전환 비율을 선택해 주세요",
                            "ratio"
                    );
                }
            }

            input = withRatio(input, ratio);
        }

        // 5. 상세 정보와 6개월 계산 결과 조회
        var detail = details.detail(
                new DetailRequest(input, kind)
        );

        var simulation = simulations.simulate(
                new SimulateRequest(
                        input,
                        kind,
                        List.of(ratio)
                )
        );

        var prepared = adapter.prepare(input);
        var items = detail.data().items();


        var row = simulation.data().rows().getFirst();
        var six = simulation.data().sixMonths();

        if (!row.feasible() || six == null) {
            throw new ApiException(
                    ErrorCode.INVALID_INPUT,
                    "선택한 비율로 계획서를 만들 수 없어요",
                    "ratio"
            );
        }

        // 6. 경고 합치기
        var warnings = new LinkedHashSet<ApiWarning>();

        warnings.addAll(options.warnings());
        warnings.addAll(detail.warnings());
        warnings.addAll(simulation.warnings());

        // 7. 계획서 본문 만들기
        var sections = new LinkedHashMap<String, Object>();

        // 섹션 1. 나에 대해
        var profile = new LinkedHashMap<String, Object>();

        profile.put("age_group", input.profile().ageGroup());
        profile.put("disability_types", input.profile().disabilityTypes());
        profile.put("severity", input.profile().severity());
        profile.put("sido", input.profile().sido());
        profile.put("sigungu", input.profile().sigungu());
        profile.put("entered_by", input.enteredBy());

        sections.put("profile", profile);

        // 섹션 2. 지금 받고 있는 지원
        var benefits = new ArrayList<Map<String, Object>>();

        boolean extended = prepared.benefits().stream()
                .anyMatch(b ->
                        "day_activity".equals(b.type().getBenefitCode())
                                && "extended".equals(b.tier().getTierKey())
                );

        for (var b : prepared.benefits()) {

            var benefit = new LinkedHashMap<String, Object>();

            boolean family = Boolean.TRUE.equals(
                    b.input().familyCaregiver()
            );

            benefit.put("type", b.type().getBenefitCode());
            benefit.put("type_label", b.type().getLabel());
            benefit.put("tier", b.tier().getTierKey());

            benefit.put(
                    "base_monthly_krw",
                    b.tier().getMonthlyKrw()
            );

            benefit.put(
                    "monthly_benefit_krw",
                    b.monthlyKrw()
            );

            benefit.put(
                    "adjustments",
                    MonthlyLimit.adjustments(
                            b.type(),
                            extended,
                            family
                    )
            );

            benefits.add(benefit);
        }

        sections.put("benefits", benefits);

        // 섹션 3. 개인예산으로 옮기는 금액
        var transfer = new LinkedHashMap<String, Object>();

        transfer.put("ratio", ratio);
        transfer.put("budget_krw", row.budgetKrw());
        transfer.put("transfer_total_krw", six.transferTotalKrw());
        transfer.put("care_minutes_lost", row.careMinutesLost());

        transfer.put(
                "care_hours_lost_text",
                BudgetCalculator.durationText(row.careMinutesLost())
        );

        transfer.put("months", six.months());
        transfer.put("carryover_cap_krw", six.carryoverCapKrw());
        transfer.put("carryover_end_krw", six.carryoverEndKrw());
        transfer.put("expired_total_krw", six.expiredTotalKrw());
        transfer.put("expense_total_krw", six.expenseTotalKrw());
        transfer.put("unfunded_total_krw", six.unfundedTotalKrw());

        sections.put("transfer", transfer);

        // 섹션 4. 필요한 도움
        var needs = new ArrayList<Map<String, Object>>();

        for (var need : input.needs()) {

            var needRow = new LinkedHashMap<String, Object>();

            var matchedItems = new ArrayList<String>();
            var reasons = new LinkedHashSet<String>();

            for (var item : items) {

                for (var why : item.why()) {

                    if (need.id().equals(why.needId())) {

                        if (!matchedItems.contains(item.label())) {
                            matchedItems.add(item.label());
                        }

                        reasons.add(why.text());
                    }
                }
            }

            needRow.put("need_id", need.id());
            needRow.put("label", need.label());
            needRow.put("domain", need.domain());
            needRow.put("covered", !matchedItems.isEmpty());
            needRow.put("items", matchedItems);
            needRow.put("why", reasons);

            needs.add(needRow);
        }

        sections.put("needs", needs);

        // 섹션 5. 확인해 주세요
        var checks = new LinkedHashMap<String, Object>();

        var assumptions = new LinkedHashSet<String>();
        var unconfirmedPrices = new ArrayList<String>();
        var notFoundServices = new ArrayList<String>();
        var sources = new LinkedHashSet<Source>();

        for (var item : items) {

            if (item.assumption() != null
                    && !item.assumption().isBlank()) {
                assumptions.add(item.assumption());
            }

            if (!"confirmed".equals(item.priceStatus())) {
                unconfirmedPrices.add(item.label());
            }

            if (item.notFound()) {
                notFoundServices.add(item.label());
            }

            for (var resource : item.resources()) {
                if (resource.source() != null) {
                    sources.add(resource.source());
                }
            }
        }

        checks.put("assumptions", assumptions);
        checks.put("unconfirmed_prices", unconfirmedPrices);
        checks.put("not_found_services", notFoundServices);
        checks.put("sources", sources);

        String pilotNotice = null;

        if (!plan.isPilot()) {
            pilotNotice =
                    "모의계산이며 실제 신청·승인·선정과는 관계없어요.";
        }

        checks.put("pilot_notice", pilotNotice);

        sections.put("checks", checks);

        // 8. 예산표 만들기
        var budgetTable = createBudgetTable(items);

        // 9. 계산 결과가 일치하는지 확인
        long expenseTotal =
                (long) budgetTable.get("six_month_total_krw");

        if (expenseTotal != six.expenseTotalKrw()
                || detail.data().budgetKrw() != row.budgetKrw()) {
            throw new ApiException(
                    ErrorCode.INTERNAL_ERROR,
                    "계획서 금액을 다시 확인해 주세요",
                    "budget_table"
            );
        }

        // 10. 최종 결과 반환
        var response = new ReportResponse(
                form.getFormVersion(),
                form.getTitle(),
                plan.isPilot(),
                plan.isSimulation(),
                sections,
                budgetTable,
                "인적사항과 서명은 출력 후 직접 작성해 주세요."
        );

        return new Result(
                response,
                List.copyOf(warnings)
        );
    }

    // 모든 바우처에 선택한 전환 비율을 적용
    private PlanInput withRatio(
            PlanInput input,
            int ratio
    ) {

        var benefits = new ArrayList<BenefitIn>();

        for (var b : input.benefits()) {

            benefits.add(new BenefitIn(
                    b.type(),
                    b.tier(),
                    b.planType(),
                    b.incomeGrade(),
                    ratio,
                    b.familyCaregiver()
            ));
        }

        return new PlanInput(
                input.profile(),
                benefits,
                input.needs(),
                input.priority(),
                input.mobilityDifficulty(),
                input.constraints(),
                input.locks(),
                input.enteredBy()
        );
    }

    // 품목별 예산표 만들기
    private Map<String, Object> createBudgetTable(
            List<DetailItem> items
    ) {

        var table = new LinkedHashMap<String, Object>();

        var rows = new ArrayList<Map<String, Object>>();

        long monthlyTotal = 0;
        long oneTimeTotal = 0;

        for (var item : items) {

            var row = new LinkedHashMap<String, Object>();

            long sixMonthKrw =
                    item.monthlyKrw() * 6 + item.oneTimeKrw();

            String where;

            if (item.notFound() || item.resources().isEmpty()) {
                where = "직접 알아봐요";
            } else {
                where = item.resources().getFirst().title();
            }

            row.put("service", item.service());
            row.put("label", item.label());
            row.put("monthly_krw", item.monthlyKrw());
            row.put("one_time_krw", item.oneTimeKrw());
            row.put("frequency", item.frequency());
            row.put("unit_price_krw", item.unitPriceKrw());
            row.put("six_month_krw", sixMonthKrw);
            row.put("where", where);
            row.put("price_status", item.priceStatus());

            rows.add(row);

            monthlyTotal += item.monthlyKrw();
            oneTimeTotal += item.oneTimeKrw();
        }

        table.put("items", rows);
        table.put("monthly_total_krw", monthlyTotal);
        table.put("one_time_total_krw", oneTimeTotal);

        table.put(
                "six_month_total_krw",
                monthlyTotal * 6 + oneTimeTotal
        );

        return table;
    }
}