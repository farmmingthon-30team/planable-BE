package kr.planable.api.eligibility;

import kr.planable.api.common.ApiResponse;
import kr.planable.api.eligibility.EligibilityDtos.CheckRequest;
import kr.planable.api.eligibility.EligibilityDtos.CheckResponse;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/eligibility")
public class EligibilityController {

    private final EligibilityService eligibility;

    public EligibilityController(EligibilityService eligibility) {
        this.eligibility = eligibility;
    }

    @PostMapping("/check")
    public ApiResponse<CheckResponse> check(@RequestBody CheckRequest request) {
        EligibilityService.Result result = eligibility.check(request);
        return ApiResponse.ok(result.data(), result.warnings());
    }
}
