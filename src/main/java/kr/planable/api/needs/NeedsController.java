package kr.planable.api.needs;

import jakarta.validation.Valid;
import kr.planable.api.common.ApiResponse;
import kr.planable.api.needs.NeedsDtos.ParseRequest;
import kr.planable.api.needs.NeedsDtos.ParseResponse;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/needs")
public class NeedsController {

    private final NeedsService needsService;

    public NeedsController(NeedsService needsService) {
        this.needsService = needsService;
    }

    @PostMapping("/parse")
    public ApiResponse<ParseResponse> parse(
            @Valid @RequestBody ParseRequest request
    ) {
        var result = needsService.parse(request);

        return ApiResponse.ok(result.data(), result.warnings());
    }
}