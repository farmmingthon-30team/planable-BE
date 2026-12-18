package kr.planable.api.plan;

import java.util.List;

/**
 * 엔진(engine.py) dataclass 와 같은 모양. 전역 SNAKE_CASE 로 직렬화되면 필드 이름이 engine.py 와 같아진다.
 * 단위는 engine.py 를 따른다: 금액 원(int), 시간 분(int), care_rate 는 원/시간
 * (engine.capacities: 분 × care_rate // 60 = 원), max_bps 는 1/10000(2000 = 20%).
 */
public final class EngineDtos {

    private EngineDtos() {
    }

    public record Voucher(String kind, int monthlyWon, int maxBps) {
    }

    public record Item(
            String key,
            int price,
            int upperPrice,
            List<Double> effects,
            int travel,
            String policy,
            Boolean available,
            Boolean accessible,
            boolean confirmedPrice,
            String source,
            boolean alternative,
            Integer waitDays,
            int units,
            boolean oneTime,
            int actorCost) {
    }

    public record Case(
            String key,
            int age,
            String region,
            List<Voucher> vouchers,
            int careMinutes,
            int minimumCare,
            int careRate,
            List<Double> weights,
            List<Double> goals,
            int travelLimit,
            List<Item> items,
            List<String> locked,
            List<String> excluded,
            List<Double> essential,
            Integer maximumWaitDays,
            int maxOutOfPocket) {
    }

    /** welfare.Program. 모르는 값은 null 로 보내면 welfare.match() 가 '확인 필요(verify)'로 돌린다. */
    public record Program(
            String key,
            List<Double> effects,
            Boolean eligible,
            Boolean seatConfirmed,
            Boolean accessConfirmed,
            Boolean duplicationClear,
            Integer waitDays,
            Integer outOfPocketWon,
            int travelMinutes,
            String source,
            String exclusive) {
    }
}
