package com.nexora.optimization.api;

import com.nexora.optimization.api.OptimizationDtos.OptimizationRunDto;
import com.nexora.optimization.api.OptimizationDtos.OptimizeRequest;
import com.nexora.optimization.service.OptimizationService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Min;
import java.net.URI;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

@Tag(name = "Optimization", description = "Baseline, single-store and bounded multi-store plans with explanations")
@RestController
public class OptimizationController {

    private final OptimizationService service;

    public OptimizationController(OptimizationService service) {
        this.service = service;
    }

    @Operation(summary = "Compute and store an explained optimization run for a list",
            description = "An infeasible list (for example an item with no valid offer) still returns 201 with "
                    + "status INFEASIBLE and the reasons. An empty list returns 409.")
    @PostMapping("/api/v1/shopping-lists/{listId}/optimization-runs")
    public ResponseEntity<OptimizationRunDto> optimize(@PathVariable @Min(1) Long listId,
                                                       @Valid @RequestBody(required = false) OptimizeRequest request) {
        OptimizeRequest r = request != null ? request : new OptimizeRequest(null, null);
        OptimizationRunDto run = service.optimize(listId, r.maxStores(), r.excludeStale());
        return ResponseEntity.created(URI.create("/api/v1/optimization-runs/" + run.runId())).body(run);
    }

    @Operation(summary = "Replay a stored run exactly as it was computed")
    @GetMapping("/api/v1/optimization-runs/{runId}")
    public OptimizationRunDto get(@PathVariable @Min(1) Long runId) {
        return service.getRun(runId);
    }
}
