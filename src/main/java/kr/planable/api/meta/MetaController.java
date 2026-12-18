package kr.planable.api.meta;

import kr.planable.api.common.ApiResponse;
import kr.planable.api.meta.MetaResponses.BenefitTiersResponse;
import kr.planable.api.meta.MetaResponses.GlossaryResponse;
import kr.planable.api.meta.MetaResponses.OptionsResponse;
import kr.planable.api.meta.MetaResponses.RegionsResponse;
import kr.planable.api.meta.MetaResponses.ServicesResponse;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/meta")
public class MetaController {

    private final MetaService metaService;

    public MetaController(MetaService metaService) {
        this.metaService = metaService;
    }

    @GetMapping("/options")
    public ApiResponse<OptionsResponse> options() {
        return ApiResponse.ok(metaService.options());
    }

    @GetMapping("/regions")
    public ApiResponse<RegionsResponse> regions(@RequestParam(name = "sido", required = false) String sido) {
        MetaService.Result<RegionsResponse> result = metaService.regions(sido);
        return ApiResponse.ok(result.data(), result.warnings());
    }

    @GetMapping("/benefit-tiers")
    public ApiResponse<BenefitTiersResponse> benefitTiers() {
        return ApiResponse.ok(metaService.benefitTiers());
    }

    @GetMapping("/glossary")
    public ApiResponse<GlossaryResponse> glossary(@RequestParam(name = "q", required = false) String query) {
        return ApiResponse.ok(metaService.glossary(query));
    }

    @GetMapping("/services")
    public ApiResponse<ServicesResponse> services() {
        return ApiResponse.ok(metaService.services());
    }
}
