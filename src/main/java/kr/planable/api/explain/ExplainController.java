package kr.planable.api.explain;

import jakarta.validation.Valid;
import kr.planable.api.common.ApiResponse;
import kr.planable.api.common.LlmUsage;
import kr.planable.api.explain.ExplainDtos.EasyTextRequest;
import kr.planable.api.explain.ExplainDtos.EasyTextResponse;
import kr.planable.api.explain.ExplainDtos.ExplainRequest;
import kr.planable.api.explain.ExplainDtos.ExplainResponse;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api")
public class ExplainController {

    private final ExplainService explanations;
    private final EasyTextService easyText;
    private final LlmUsage llmUsage;

    public ExplainController(ExplainService explanations, EasyTextService easyText, LlmUsage llmUsage) {
        this.explanations = explanations;
        this.easyText = easyText;
        this.llmUsage = llmUsage;
    }

    @PostMapping("/explain")
    public ApiResponse<ExplainResponse> explain(@Valid @RequestBody ExplainRequest request) {
        var result = explanations.explain(request);
        if ("llm".equals(result.data().generatedBy())) {
            llmUsage.mark();
        }
        return ApiResponse.ok(result.data(), result.warnings());
    }

    @PostMapping("/easy-text")
    public ApiResponse<EasyTextResponse> easyText(@RequestBody EasyTextRequest request) {
        var result = easyText.convert(request);
        if ("llm".equals(result.data().generatedBy())) {
            llmUsage.mark();
        }
        return ApiResponse.ok(result.data(), result.warnings());
    }
}
