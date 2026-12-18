package kr.planable.api.eligibility;

import java.util.List;

public final class EligibilityDtos {

    private EligibilityDtos() {
    }

    public record CheckRequest(String text, String service, String providerRelation,
                               Boolean includedInPlan, Boolean disabilityRelated) {
    }

    public record CheckResponse(String verdict, String title, String message, List<String> reasons,
                                List<RuleMatch> matchedRules, List<String> questions, boolean requiresReview,
                                List<Source> sources) {
    }

    public record RuleMatch(String ruleId, String categoryCode, String label, String verdict,
                            String message, String sourceId) {
    }

    public record Source(String sourceId, String title, String url) {
    }
}
