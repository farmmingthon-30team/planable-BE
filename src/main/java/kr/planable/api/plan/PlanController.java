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
    private final DetailService detailService;

    private final ReviseService reviseService;

    public PlanController(PlanService planService, DetailService detailService, ReviseService reviseService) {
        this.planService = planService;
        this.detailService = detailService;
        this.reviseService = reviseService;
    }

    /** 한 안의 자세한 내용. 저장된 안이 없으므로 같은 입력으로 다시 계산해 option_kind 안을 찾는다. */
    @PostMapping("/detail")
    public ApiResponse<DetailDtos.DetailResponse> detail(@Valid @RequestBody DetailDtos.DetailRequest request) {
        DetailService.Result result = detailService.detail(request);
        return ApiResponse.ok(result.data(), result.warnings());
    }

    @PostMapping("/revise")
    public ApiResponse<ReviseDtos.ReviseResponse> revise(@Valid @RequestBody ReviseDtos.ReviseRequest request) {
        ReviseService.Result result = reviseService.revise(request);
        return ApiResponse.ok(result.data(), result.warnings());
    }

    /** 조건을 채우는 안이 없어도 200 에 data.status = "hold" 다(에러가 아니다). */
    @PostMapping("/options")
    public ApiResponse<PlanOptionsResponse> options(@Valid @RequestBody PlanRequest request) {
        PlanService.Result result = planService.options(request.input());
        return ApiResponse.ok(result.data(), result.warnings());
    }
}
