package kr.planable.api.budget;

import jakarta.validation.Valid;
import kr.planable.api.budget.BudgetDtos.PreviewRequest;
import kr.planable.api.budget.BudgetDtos.PreviewResponse;
import kr.planable.api.common.ApiResponse;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/budget")
public class BudgetController {

    private final BudgetService budgetService;

    public BudgetController(BudgetService budgetService) {
        this.budgetService = budgetService;
    }

    @PostMapping("/preview")
    public ApiResponse<PreviewResponse> preview(@Valid @RequestBody PreviewRequest request) {
        BudgetService.Result result = budgetService.preview(request);
        return ApiResponse.ok(result.data(), result.warnings());
    }
}
