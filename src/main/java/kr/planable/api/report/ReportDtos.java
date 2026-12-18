package kr.planable.api.report;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import kr.planable.api.plan.PlanDtos.PlanInput;

import java.util.Map;

public final class ReportDtos {

    private ReportDtos() {
    }

    public record ReportRequest(
            @NotNull @Valid PlanInput input,
            String optionKind,
            Integer ratio
    ) {
    }

    public record ReportResponse(
            String formVersion,
            String formTitle,
            boolean isPilot,
            boolean isSimulation,
            Map<String, Object> sections,
            Map<String, Object> budgetTable,
            String signature
    ) {
    }

}