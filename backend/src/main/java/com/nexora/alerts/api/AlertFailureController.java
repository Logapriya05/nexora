package com.nexora.alerts.api;

import com.nexora.alerts.service.AlertFailureService;
import com.nexora.alerts.service.AlertFailureService.AlertFailureDto;
import io.swagger.v3.oas.annotations.Operation;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import java.util.List;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/admin/alert-failures")
public class AlertFailureController {

    private final AlertFailureService failures;

    public AlertFailureController(AlertFailureService failures) {
        this.failures = failures;
    }

    @Operation(summary = "Alert checks that failed, newest first, with the reason and whether a retry worked (ADMIN)")
    @GetMapping
    public List<AlertFailureDto> latest(@RequestParam(defaultValue = "20") @Min(1) @Max(100) int limit) {
        return failures.latest(limit);
    }
}
