package kr.planable.api.explain;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import kr.planable.api.meta.MetaResponses.GlossaryItem;
import kr.planable.api.plan.PlanDtos.PlanInput;

import java.util.List;

public final class ExplainDtos {

    private ExplainDtos() {
    }

    public record ExplainRequest(@NotNull @Valid PlanInput input, String optionKind, String service, String mode) {
    }

    public record ExplainResponse(String title, String summary, List<String> reasons, List<String> cautions,
                                  String generatedBy) {
    }

    public record EasyTextRequest(String text, String level) {
    }

    public record EasyTextResponse(String easyText, List<GlossaryItem> terms, String generatedBy,
                                   List<String> removedKinds) {
    }
}
