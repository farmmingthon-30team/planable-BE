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

    public record TierItem(String tierKey, Integer hours, int monthlyKrw, String status, String copayNote) {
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
            Integer defaultMonthlyBudgetKrw,
            String ratioChangeNote) {
    }

    public record ServiceItem(String code, String label, String domain, String kind, String scope) {
    }

    public record ServicesResponse(List<ServiceItem> services) {
    }
}
