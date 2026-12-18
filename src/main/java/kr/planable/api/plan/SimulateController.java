package kr.planable.api.plan;

import jakarta.validation.Valid;
import kr.planable.api.common.ApiResponse;
import kr.planable.api.plan.SimulateDtos.SimulateRequest;
import kr.planable.api.plan.SimulateDtos.SimulateResponse;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/simulate")
public class SimulateController {

    private final SimulateService simulateService;

    public SimulateController(SimulateService simulateService) {
        this.simulateService = simulateService;
    }

    /** 필수 돌봄을 깨는 비율도 빼지 않고 feasible: false 와 사유를 붙여 돌려준다. */
    @PostMapping("/ratios")
    public ApiResponse<SimulateResponse> ratios(@Valid @RequestBody SimulateRequest request) {
        SimulateService.Result result = simulateService.simulate(request);
        return ApiResponse.ok(result.data(), result.warnings());
    }
}
