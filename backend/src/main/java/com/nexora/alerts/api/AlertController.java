package com.nexora.alerts.api;

import com.nexora.alerts.domain.AlertCondition;
import com.nexora.alerts.service.AlertService;
import com.nexora.alerts.service.AlertService.AlertDto;
import com.nexora.alerts.service.AlertService.DeliveryDto;
import com.nexora.common.api.PageResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import java.math.BigDecimal;
import java.net.URI;
import java.util.List;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@Tag(name = "Price alerts", description = "The logged-in user's alerts and in-app notifications")
@RestController
@RequestMapping("/api/v1/price-alerts")
public class AlertController {

    public record CreateAlertRequest(@NotNull @Min(1) Long productId, @NotNull AlertCondition conditionType,
                                     @NotNull @DecimalMin("0.01") @Digits(integer = 10, fraction = 2) BigDecimal threshold) {
    }

    /** Fields left out stay as they are. */
    public record UpdateAlertRequest(@DecimalMin("0.01") @Digits(integer = 10, fraction = 2) BigDecimal threshold,
                                     Boolean active) {
    }

    public record MarkReadRequest(@NotNull @Min(1) Long upToId) {
    }

    public record UnreadDto(long unread) {
    }

    private final AlertService service;

    public AlertController(AlertService service) {
        this.service = service;
    }

    @GetMapping
    public List<AlertDto> list() {
        return service.list();
    }

    @Operation(summary = "Create an alert; if its condition is already true it notifies at once")
    @PostMapping
    public ResponseEntity<AlertDto> create(@Valid @RequestBody CreateAlertRequest request) {
        AlertDto alert = service.create(request.productId(), request.conditionType(), request.threshold());
        return ResponseEntity.created(URI.create("/api/v1/price-alerts/" + alert.id())).body(alert);
    }

    @Operation(summary = "Change the threshold, or pause and resume with active")
    @PatchMapping("/{alertId}")
    public AlertDto update(@PathVariable @Min(1) Long alertId, @Valid @RequestBody UpdateAlertRequest request) {
        return service.update(alertId, request.threshold(), request.active());
    }

    @Operation(summary = "Delete an alert together with its notifications")
    @DeleteMapping("/{alertId}")
    public ResponseEntity<Void> delete(@PathVariable @Min(1) Long alertId) {
        service.delete(alertId);
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/deliveries")
    public PageResponse<DeliveryDto> deliveries(@RequestParam(defaultValue = "0") @Min(0) @Max(PageResponse.LAST_PAGE) int page,
                                                @RequestParam(defaultValue = "20") @Min(1) @Max(50) int size) {
        return service.deliveries(page, size);
    }

    @GetMapping("/deliveries/unread")
    public UnreadDto unread() {
        return new UnreadDto(service.unreadCount());
    }

    @PostMapping("/deliveries/read")
    public ResponseEntity<Void> markRead(@Valid @RequestBody MarkReadRequest request) {
        service.markRead(request.upToId());
        return ResponseEntity.noContent().build();
    }
}
