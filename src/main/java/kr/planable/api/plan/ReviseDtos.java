package kr.planable.api.plan;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import kr.planable.api.plan.PlanDtos.OptionItem;
import kr.planable.api.plan.PlanDtos.OptionOut;
import kr.planable.api.plan.PlanDtos.PlanInput;
import kr.planable.api.plan.PlanDtos.PlanOptionsResponse;

import java.util.List;

public final class ReviseDtos {

    private ReviseDtos() {
    }

    public record ReviseRequest(@NotNull @Valid PlanInput input, String optionKind,
                                @NotEmpty List<@NotNull @Valid Command> commands) {
    }

    public record Command(@NotBlank String type, String service, Integer ratio, List<String> priority) {
    }

    public record ReviseResponse(PlanInput revisedInput, OptionOut before, OptionOut after,
                                 PlanOptionsResponse options, PlanDiff diff, List<Command> appliedCommands) {
    }

    public record PlanDiff(List<OptionItem> addedItems, List<OptionItem> removedItems,
                           long budgetChangeKrw, long monthlyCostChangeKrw, long oneTimeCostChangeKrw,
                           long remainingChangeKrw, Long careMinutesLostChange, int coveredChange) {
    }
}
