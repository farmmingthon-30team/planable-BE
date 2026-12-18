package kr.planable.api.plan;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;

import java.util.List;
import java.util.Map;

/**
 * POST /api/plans/options 요청·응답. JSON 필드는 전역 SNAKE_CASE 설정으로 바뀐다.
 * 이름·연락처·주소 같은 인적사항 필드는 두지 않는다(지역은 시도·시군구 이름까지만).
 */
public final class PlanDtos {

    private PlanDtos() {
    }

    // ---- 요청 ----

    public record PlanRequest(@NotNull @Valid PlanInput input) {
    }

    public record PlanInput(
            @NotNull @Valid Profile profile,
            @NotEmpty List<@NotNull @Valid BenefitIn> benefits,
            @NotNull List<@NotNull @Valid NeedIn> needs,
            List<String> priority,
            Boolean mobilityDifficulty,
            Map<String, Object> constraints,
            Locks locks,
            String enteredBy) {
    }

    public record Profile(
            @NotBlank String ageGroup,
            List<String> disabilityTypes,
            String severity,
            @NotBlank String sido,
            @NotBlank String sigungu) {
    }

    /** tier 대신 plan_type(주간활동 basic·extended)이나 income_grade(발달재활 da~ma)로 와도 같은 tier_key 로 찾는다. */
    /**
     * familyCaregiver: 가족인 활동지원사가 제공하는가(활동지원에만). 월 한도액을 감산한다(고시 제2장 제3호 다목).
     * 주간활동 확장형은 따로 적지 않는다: day_activity 의 tier(또는 plan_type)가 'extended' 면 확장형이다.
     */
    public record BenefitIn(@NotBlank String type, String tier, String planType, String incomeGrade, Integer ratio,
                            Boolean familyCaregiver) {

        public BenefitIn withRatio(int newRatio) {
            return new BenefitIn(type, tier, planType, incomeGrade, newRatio, familyCaregiver);
        }

        String tierKey() {
            if (tier != null && !tier.isBlank()) {
                return tier.strip();
            }
            if (planType != null && !planType.isBlank()) {
                return planType.strip();
            }
            return incomeGrade == null ? null : incomeGrade.strip();
        }
    }

    public record NeedIn(
            @NotBlank String id,
            @NotBlank String domain,
            String item,
            String label,
            String kind,
            String evidence,
            Boolean confirmed) {
    }

    public record Locks(List<String> fixed, List<String> excluded) {
    }

    // ---- 응답 ----

    public record PlanOptionsResponse(
            String status,
            Integer recommendedRatio,
            /** regions.is_pilot (/meta/regions 와 같은 이름). */
            boolean isPilot,
            /** 시범지역이 아니라 신청할 수 없는 지역의 모의계산인가. 어느 쪽이든 승인·선정 결과가 아니다(선택지 status = draft). */
            boolean isSimulation,
            List<OptionOut> options,
            List<UncoveredReason> uncoveredReasons,
            List<OtherProgram> otherProgramsFirst) {
    }

    public record OptionOut(
            String id,
            String kind,
            String title,
            boolean recommended,
            String status,
            /** 신청하는 전환율(10·15·20). 전환하지 않는 안(keep_current)은 null. */
            Integer ratio,
            long budgetKrw,
            long monthlyCostKrw,
            long oneTimeCostKrw,
            long remainingKrw,
            Long careMinutesLost,
            Coverage coverage,
            double fillRate,
            List<OptionItem> items,
            List<String> uncovered,
            List<Why> why,
            HardFilter hardFilter,
            boolean usesOtherPrograms,
            List<String> otherPrograms) {
    }

    public record OptionItem(String service, String label, long monthlyKrw, String priceStatus) {
    }

    public record Coverage(int covered, int total) {
    }

    public record Why(String code, String needId, String text) {
    }

    public record HardFilter(boolean passed, List<Blocked> blocked) {
    }

    public record Blocked(String service, String reason) {
    }

    public record UncoveredReason(String needId, String reason, String text, String askWhere) {
    }

    public record OtherProgram(
            String name,
            String level,
            String target,
            String howToApply,
            String why,
            String matchMethod,
            String source) {
    }
}
