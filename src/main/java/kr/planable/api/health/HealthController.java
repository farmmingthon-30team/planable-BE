package kr.planable.api.health;

import kr.planable.api.common.ApiResponse;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class HealthController {

    public record HealthResponse(String status, boolean aiAvailable, String dataVersion) {
    }

    private final boolean aiAvailable;
    private final String dataVersion;

    /** 키 값 자체는 보관하지 않고 있는지 여부만 남긴다. */
    public HealthController(@Value("${app.openrouter-api-key:}") String openrouterApiKey,
                            @Value("${app.data-version}") String dataVersion) {
        this.aiAvailable = openrouterApiKey != null && !openrouterApiKey.isBlank();
        this.dataVersion = dataVersion;
    }

    @GetMapping("/api/health")
    public ApiResponse<HealthResponse> health() {
        return ApiResponse.ok(new HealthResponse("ok", aiAvailable, dataVersion));
    }
}
