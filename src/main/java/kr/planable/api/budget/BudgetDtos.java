package kr.planable.api.budget;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;

import java.util.List;

/** /api/budget/preview 요청·응답. JSON 필드는 전역 SNAKE_CASE 설정으로 바뀐다. 인적사항 필드는 두지 않는다. */
public final class BudgetDtos {

    private BudgetDtos() {
    }

    /**
     * @param type  benefit_types.benefit_code
     * @param tier  benefit_tiers.tier_key. 숫자(8)로 와도 문자("8")로 받는다.
     * @param ratio 이 바우처만 비율을 정해 둘 때(예: 활동지원 10% + 주간활동 20%). 없으면 ratios 의 각 값을 쓴다.
     * @param familyCaregiver 가족인 활동지원사가 제공하는가(활동지원에만). 월 한도액을 감산한다(고시 제2장 제3호 다목).
     *                        주간활동 확장형은 따로 적지 않는다: day_activity 의 tier 가 'extended' 면 확장형이다.
     */
    public record BenefitInput(@NotBlank String type, @NotBlank String tier, Integer ratio, Boolean familyCaregiver) {
    }

    public record PreviewRequest(
            @NotEmpty List<@NotNull @Valid BenefitInput> benefits,
            @NotEmpty List<@NotNull Integer> ratios) {
    }

    public record BenefitPart(String type, int ratio, long budgetKrw, Long careMinutesLost) {
    }

    public record Row(int ratio, long budgetKrw, Long careMinutesLost, List<BenefitPart> byBenefit) {
    }

    public record BenefitInfo(
            String type,
            String tier,
            /** 계산에 쓴 월 한도액(확장형·가족 조정 뒤). */
            long monthlyBenefitKrw,
            /** 구간 기본 월 한도액(조정 전). */
            long baseMonthlyKrw,
            /** 적용한 조정: day_activity_extended · family_caregiver. */
            List<String> adjustments,
            Integer hourlyRateKrw,
            String unitPriceStatus,
            String tierStatus) {
    }

    public record PreviewResponse(
            List<Row> rows,
            long monthlyBenefitKrw,
            Integer hourlyRateKrw,
            List<BenefitInfo> benefits) {
    }
}
