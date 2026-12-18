package kr.planable.api.budget;

import kr.planable.api.common.ApiException;
import kr.planable.api.common.ErrorCode;
import kr.planable.api.meta.BenefitTierEntity;
import kr.planable.api.meta.BenefitTypeEntity;

import java.util.ArrayList;
import java.util.List;

/**
 * 입력 바우처 → 계산에 쓸 월 한도액. /budget/preview 와 PlanAdapter(/plans/options · /simulate/ratios · /plans/detail)가
 * 같이 쓴다. 금액 조정식 자체는 {@link BudgetCalculator#monthlyLimitKrw} 한 곳에 있다.
 */
public final class MonthlyLimit {

    public static final String ACTIVITY_SUPPORT = "activity_support";
    public static final String DAY_ACTIVITY = "day_activity";
    /** day_activity 의 tier_key. 주간활동 확장형(활동지원 일부 차감). */
    public static final String DAY_ACTIVITY_EXTENDED = "extended";
    /** activity_support 의 tier_key='default' 는 구간이 아니라 1인 월평균 개인예산 예시(42만 원)라 계산에 쓰지 않는다. */
    public static final String EXAMPLE_TIER = "default";

    static final String ADJ_EXTENDED = "day_activity_extended";
    static final String ADJ_FAMILY = "family_caregiver";

    private MonthlyLimit() {
    }

    /** 구간을 모르는 활동지원(tier='default')은 계산하지 않고 구간부터 확인하게 한다. */
    public static void requireTier(String type, String tierKey, String field) {
        if (ACTIVITY_SUPPORT.equals(type) && EXAMPLE_TIER.equals(tierKey)) {
            throw new ApiException(ErrorCode.INVALID_INPUT, "활동지원 구간을 확인해 주세요", field);
        }
    }

    /** family_caregiver 는 활동지원에만 쓴다. */
    public static boolean familyCaregiver(String type, Boolean family, String field) {
        if (Boolean.TRUE.equals(family) && !ACTIVITY_SUPPORT.equals(type)) {
            throw new ApiException(ErrorCode.INVALID_INPUT, "가족 활동지원사 여부는 활동지원에만 적어 주세요", field);
        }
        return Boolean.TRUE.equals(family);
    }

    /** 입력 바우처 중에 주간활동 확장형이 있는가. */
    public static boolean dayActivityExtended(List<String[]> typeAndTierKeys) {
        return typeAndTierKeys.stream().anyMatch(t -> DAY_ACTIVITY.equals(t[0]) && DAY_ACTIVITY_EXTENDED.equals(t[1]));
    }

    /** 이 바우처의 계산용 월 한도액. 활동지원만 확장형·가족 조정을 받는다. */
    public static long of(BenefitTypeEntity type, BenefitTierEntity tier, boolean dayActivityExtended, boolean family) {
        if (!ACTIVITY_SUPPORT.equals(type.getBenefitCode())) {
            return tier.getMonthlyKrw();
        }
        Byte pct = type.getFamilyReductionPct();
        return BudgetCalculator.monthlyLimitKrw(tier.getMonthlyKrw(), tier.getMonthlyKrwExtended(), dayActivityExtended,
                pct == null ? null : pct.intValue(), family);
    }

    /** 응답에 보여 줄 조정 표시(day_activity_extended · family_caregiver). */
    public static List<String> adjustments(BenefitTypeEntity type, boolean dayActivityExtended, boolean family) {
        List<String> out = new ArrayList<>();
        if (ACTIVITY_SUPPORT.equals(type.getBenefitCode())) {
            if (dayActivityExtended) {
                out.add(ADJ_EXTENDED);
            }
            if (family) {
                out.add(ADJ_FAMILY);
            }
        }
        return List.copyOf(out);
    }
}
