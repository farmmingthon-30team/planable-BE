package kr.planable.api.plan;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import kr.planable.api.plan.PlanDtos.PlanInput;
import kr.planable.api.plan.PlanDtos.Why;

import java.util.List;
import java.util.Map;

/** POST /api/plans/detail 요청·응답. JSON 필드는 전역 SNAKE_CASE 설정으로 바뀐다. */
public final class DetailDtos {

    private DetailDtos() {
    }

    /** @param optionKind #11 의 5종. 없으면 balanced. 저장된 안이 없으므로 다시 계산해 찾는다. */
    public record DetailRequest(@NotNull @Valid PlanInput input, String optionKind) {
    }

    /** 금액 합계는 /plans/options 의 같은 안과 같은 값이다(같은 계산 결과를 그대로 쓴다). */
    public record DetailResponse(
            String optionKind,
            Integer ratio,
            long budgetKrw,
            long monthlyCostKrw,
            long oneTimeCostKrw,
            long remainingKrw,
            List<DetailItem> items,
            List<PlanDtos.OtherProgram> otherProgramsFirst,
            List<LocalSupport> localSupport) {
    }

    public record DetailItem(
            String service,
            String label,
            /** 매달 드는 돈. 한 번 사는 물품이면 0. */
            long monthlyKrw,
            /** 한 번 사는 물품(services.kind='purchase')의 값. 매달 드는 품목이면 0. */
            long oneTimeKrw,
            String frequency,
            Integer unitPriceKrw,
            String priceStatus,
            String assumption,
            List<Why> why,
            /** 자료에 자원이 하나도 없으면 true. 지어내지 않는다. */
            boolean notFound,
            List<ResourceCard> resources,
            /** resources 에 담지 않은 나머지 자원 수. */
            int moreResources) {
    }

    public record ResourceCard(
            String resourceId,
            String resourceType,
            /** display_mode 가 count_only 면 null(곳 수만 보여 준다). */
            String title,
            String displayMode,
            Integer providerCount,
            String priceStatus,
            /** 화면 글: 금액 · 가정 금액 · 가격 문의 · 확인 필요. */
            String priceText,
            Integer amountKrw,
            String priceUnit,
            String programStatus,
            /** same_sigungu(사는 시군구) · same_sido_wide(시도 전체를 맡는 곳) · same_sido(같은 시도 다른 시군구). */
            String scope,
            String sigungu,
            /** 사는 시군구 가운데 점에서 자원이 있는 시군구 가운데 점까지 직선거리. 사는 곳·시도 전체면 null. */
            Double distanceKm,
            /** details_json 에 있는 칸만 그대로. 없는 칸은 만들지 않는다. count_only 면 null. */
            Map<String, Object> details,
            Source source) {
    }

    public record Source(String title, String url) {
    }

    /** 지자체 제도 중 이 품목과 관계가 있을 수 있어 확인해 볼 것(relation = check). 「먼저 알아볼 제도」는 other_programs_first. */
    public record LocalSupport(
            String service,
            String name,
            String level,
            String target,
            String howToApply,
            String why,
            String matchMethod,
            String relation,
            String source) {
    }
}
