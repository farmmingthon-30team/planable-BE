package kr.planable.api.report;

import jakarta.validation.Valid;
import kr.planable.api.common.ApiResponse;
import kr.planable.api.report.ReportDtos.ReportRequest;
import kr.planable.api.report.ReportDtos.ReportResponse;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/report")
public class ReportController {

    private final ReportService reportService;

    public ReportController(ReportService reportService) {
        this.reportService = reportService;
    }

    @PostMapping
    public ApiResponse<ReportResponse> report(
            @Valid @RequestBody ReportRequest request
    ) {

        var result = reportService.report(request);

        return ApiResponse.ok(
                result.data(),
                result.warnings()
        );
    }

}