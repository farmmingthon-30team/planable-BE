package kr.planable.api.plan;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** 이월은 월 한도액 범위 안에서만(고시 제2025-226호 제2장 제3호 바목). 당겨쓰기는 넣지 않는다. */
class SixMonthsCarryoverTest {

    @Test
    void 쓸_수_있는_돈은_월_한도액을_넘지_않고_넘친_만큼은_소멸로_센다() {
        List<SimulateDtos.Month> m = SimulateService.months(466_500, 0, 0, 1_000_000);
        assertThat(m).hasSize(PlanAdapter.CAP_MONTHS);
        assertThat(m.get(0).availableKrw()).isEqualTo(466_500);
        assertThat(m.get(1).availableKrw()).isEqualTo(933_000);
        assertThat(m.get(2).availableKrw()).isEqualTo(1_000_000);            // 1,399,500 → 상한 1,000,000
        assertThat(m.get(2).expiredKrw()).isEqualTo(399_500);
        for (SimulateDtos.Month month : m) {
            assertThat(month.availableKrw()).isLessThanOrEqualTo(1_000_000);
            assertThat(month.carryoverKrw()).isEqualTo(month.availableKrw() - month.coveredKrw());
        }
    }

    @Test
    void 상한에_안_닿으면_이월은_그대로_쌓이고_미래_돈을_당겨_쓰지_않는다() {
        List<SimulateDtos.Month> m = SimulateService.months(466_500, 270_000, 0, 4_665_000);
        assertThat(m.get(0).carryoverKrw()).isEqualTo(196_500);
        assertThat(m.get(5).carryoverKrw()).isEqualTo(196_500 * 6);
        assertThat(m.stream().mapToLong(SimulateDtos.Month::expiredKrw).sum()).isZero();
        // 첫 달에 그달 전환액보다 큰 물품: 다음 달 돈을 당겨 쓰지 않으므로 모자란 만큼 unfunded
        List<SimulateDtos.Month> big = SimulateService.months(466_500, 0, 600_000, 4_665_000);
        assertThat(big.get(0).coveredKrw()).isEqualTo(466_500);
        assertThat(big.get(0).unfundedKrw()).isEqualTo(133_500);
    }
}
