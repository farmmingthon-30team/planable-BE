package kr.planable.api.plan;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import kr.planable.api.plan.PlanDtos.PlanInput;

import java.util.List;

/** POST /api/simulate/ratios 요청·응답. JSON 필드는 전역 SNAKE_CASE 설정으로 바뀐다. */
public final class SimulateDtos {

    private SimulateDtos() {
    }

    /**
     * @param optionKind #11 의 5종(balanced · keep_care · other_goals · save_cost · keep_current). 없으면 balanced.
     * @param ratios     0 · 10 · 15 · 20 중에서. 없으면 [0, 10, 15, 20]. 0 은 신청하는 전환율이 아니라 미참여 대안이다.
     */
    public record SimulateRequest(@NotNull @Valid PlanInput input, String optionKind, List<Integer> ratios) {
    }

    public record SimulateResponse(String optionKind, List<Row> rows, Note insight, SixMonths sixMonths) {
    }

    public record Row(
            int ratio,
            long budgetKrw,
            long careMinutesLost,
            /** 그 비율에서 option_kind 안의 목표 채움 정도. 필수 돌봄을 깨거나 안이 없으면 null. */
            Double fillRate,
            boolean feasible,
            long shortageMinutes,
            String reason,
            boolean recommended,
            boolean current,
            /** 10·15·20 은 true. 0 은 신청하는 전환율이 아니라 미참여 대안이라 false. */
            boolean isApplicationRatio) {
    }

    public record Note(String code, String text) {
    }

    /** 엔진 밖에서 산수로 전개한 6개월 표(엔진은 한 달만 계산한다). 최적화 결과가 아니다. */
    public record SixMonths(
            Integer ratio,
            List<Month> months,
            long transferTotalKrw,
            long expenseTotalKrw,
            long unfundedTotalKrw,
            long carryoverEndKrw,
            /** 한 달에 쓸 수 있는 돈의 상한(월 한도액). 이월은 이 안에서만 된다. */
            long carryoverCapKrw,
            /** 상한을 넘어 넘어가지 못한 돈의 합. */
            long expiredTotalKrw,
            /** 고시 근거가 있는 규칙(이월 등). */
            List<Note> rules,
            /** 우리가 정한 가정. */
            List<Note> assumptions) {
    }

    public record Month(
            int month,
            long transferKrw,
            long availableKrw,
            long expenseKrw,
            long coveredKrw,
            long unfundedKrw,
            long carryoverKrw,
            long expiredKrw) {
    }
}
