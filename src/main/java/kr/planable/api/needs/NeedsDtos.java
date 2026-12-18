package kr.planable.api.needs;

import jakarta.validation.constraints.NotBlank;
import kr.planable.api.plan.PlanDtos.NeedIn;

import java.util.List;

public final class NeedsDtos {

    private NeedsDtos() {
    }

    public record ParseRequest(
            @NotBlank String text
    ) {
    }

    public record ParseResponse(
            List<NeedIn> needs,
            String parsedBy,
            List<String> removedKinds,
            List<String> forbiddenMentions
    ) {
    }
}