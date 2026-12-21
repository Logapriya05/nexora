package com.nexora.ingestion.api;

import com.nexora.ingestion.service.SourceHealthService;
import com.nexora.ingestion.service.SourceHealthService.SourceHealthDto;
import io.swagger.v3.oas.annotations.Operation;
import java.util.List;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class SourceHealthController {

    private final SourceHealthService health;

    public SourceHealthController(SourceHealthService health) {
        this.health = health;
    }

    @Operation(summary = "Per source: fresh, aging and stale listing counts, newest price and last import")
    @GetMapping("/api/v1/admin/sources/health")
    public List<SourceHealthDto> list() {
        return health.list();
    }
}
