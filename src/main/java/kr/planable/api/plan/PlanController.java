package kr.planable.api.plan;

import jakarta.validation.Valid;
import kr.planable.api.common.ApiResponse;
import kr.planable.api.plan.PlanDtos.PlanOptionsResponse;
import kr.planable.api.plan.PlanDtos.PlanRequest;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/plans")
public class PlanController {

    private final PlanService planService;

    public PlanController(PlanService planService) {
        this.planService = planService;
    }

    /** 조건을 채우는 안이 없어도 200 에 data.status = "hold" 다(에러가 아니다). */
    @PostMapping("/options")
    public ApiResponse<PlanOptionsResponse> options(@Valid @RequestBody PlanRequest request) {
        PlanService.Result result = planService.options(request.input());
        return ApiResponse.ok(result.data(), result.warnings());
    }
}
