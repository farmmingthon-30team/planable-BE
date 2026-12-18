package kr.planable.api.meta;

import java.util.List;

/** /api/meta/** 응답 모양. JSON 필드는 전역 SNAKE_CASE 설정으로 바뀐다. */
public final class MetaResponses {

    private MetaResponses() {
    }

    public record CodeLabel(String code, String label) {
    }

    public record DomainOption(String code, String label, String icon, int sortOrder) {
    }

    public record OptionsResponse(
            List<CodeLabel> ageGroups,
            List<CodeLabel> disabilityTypes,
            List<CodeLabel> severities,
            List<DomainOption> domains) {
    }

    public record RegionItem(String sigunguCode, String sido, String sigungu, boolean isPilot, boolean programLevel) {
    }

    public record RegionsResponse(List<String> sidoList, List<RegionItem> regions) {
    }

    /**
     * hours 는 고시에 없는 값이다(활동지원은 월 한도액 ÷ 시간당 단가로 계산). hoursStatus 가 calculated 면 계산값.
     * monthlyKrwExtended 는 주간활동 확장형 이용자의 월 한도액(고시 제2장 제2호 가목). scoreRange 는 참고용.
     */
    public record TierItem(String tierKey, Integer hours, String hoursStatus, int monthlyKrw, Integer monthlyKrwExtended,
                           String status, String copayNote, String scoreRange) {
    }

    public record BenefitItem(
            String type,
            String label,
            String unitName,
            Integer unitPriceKrw,
            String unitPriceStatus,
            String unitPriceNote,
            int maxRatio,
            List<Integer> allowedRatios,
            List<TierItem> tiers) {
    }

    public record BenefitTiersResponse(
            List<BenefitItem> benefits,
            /** 20%를 옮겼을 때 1인 월평균 개인예산액으로 알려진 예시 값. 월 급여액이 아니다. 계산에 쓰지 않는다. */
            Integer defaultMonthlyBudgetKrw,
            boolean defaultMonthlyBudgetIsExample,
            /** 「구간을 확인해 주세요」로 시작하는 안내와 출처(DB). */
            String defaultMonthlyBudgetNote,
            String defaultMonthlyBudgetSource,
            String ratioChangeNote) {
    }

    public record GlossaryItem(String term, String plainText, String signVideoUrl, String sourceId) {
    }

    public record GlossaryResponse(List<GlossaryItem> items, int total) {
    }

    public record ServiceItem(String code, String label, String domain, String kind, String scope) {
    }

    public record ServicesResponse(List<ServiceItem> services) {
    }
}
