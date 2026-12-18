package kr.planable.api.budget;

import java.math.BigDecimal;
import java.math.RoundingMode;

/**
 * 전환 계산식. 반올림은 {@link #roundDiv} 한 군데에서만 한다(테스트도 이 함수를 쓴다).
 *
 * <pre>
 *   전환액        = 월 급여 × 비율 / 100
 *   줄어드는 시간(분) = round(전환액 ÷ 시간당 단가 × 60)
 * </pre>
 */
public final class BudgetCalculator {

    private static final long PERCENT = 100L;
    private static final long MINUTES_PER_HOUR = 60L;

    private BudgetCalculator() {
    }

    /** 원 단위 전환액. */
    public static long budgetKrw(long monthlyKrw, int ratio) {
        return roundDiv(monthlyKrw * ratio, PERCENT);
    }

    /**
     * 줄어드는 시간(분). 반올림 전 전환액(정확한 분수)으로 계산해 반올림을 한 번만 한다.
     * 시간당 단가가 없으면(월 단위 바우처) null.
     */
    public static Long careMinutesLost(long monthlyKrw, int ratio, Integer hourlyRateKrw) {
        if (hourlyRateKrw == null || hourlyRateKrw <= 0) {
            return null;
        }
        return roundDiv(monthlyKrw * ratio * MINUTES_PER_HOUR, PERCENT * hourlyRateKrw);
    }

    /** 바우처 전체를 시간으로 바꾼 분(엔진 Case.care_minutes). 시간당 단가가 없으면 0. */
    public static long totalCareMinutes(long monthlyKrw, Integer hourlyRateKrw) {
        if (hourlyRateKrw == null || hourlyRateKrw <= 0) {
            return 0L;
        }
        return roundDiv(monthlyKrw * MINUTES_PER_HOUR, hourlyRateKrw);
    }

    /**
     * 화면 문장에 넣을 시간 글. 1시간 미만이면 「45분」, 그 이상이면 시간으로 소수 첫째 자리까지(「5.5시간」, 「27시간」).
     * 필드 값은 분 그대로 두고 문장에만 쓴다.
     */
    public static String durationText(long minutes) {
        if (minutes < MINUTES_PER_HOUR) {
            return String.format("%,d분", minutes);
        }
        long tenths = roundDiv(minutes * 10, MINUTES_PER_HOUR);
        return tenths % 10 == 0
                ? String.format("%,d시간", tenths / 10)
                : String.format("%,d.%d시간", tenths / 10, tenths % 10);
    }

    /** numerator ÷ denominator 를 정수로 반올림(0.5 는 올림). 유일한 반올림 함수. */
    public static long roundDiv(long numerator, long denominator) {
        return BigDecimal.valueOf(numerator)
                .divide(BigDecimal.valueOf(denominator), 0, RoundingMode.HALF_UP)
                .longValueExact();
    }
}
