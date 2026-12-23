package com.nexora.pricing.api;

import com.nexora.common.csv.CsvWriter;
import com.nexora.pricing.service.PricingService;
import com.nexora.pricing.service.PricingService.ProductPriceHistoryDto;
import io.swagger.v3.oas.annotations.Operation;
import jakarta.validation.constraints.Min;
import java.time.Instant;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class ProductPriceHistoryController {

    private final PricingService pricing;

    public ProductPriceHistoryController(PricingService pricing) {
        this.pricing = pricing;
    }

    @Operation(summary = "Price history of every matched offer of a product, one series per seller")
    @GetMapping("/api/v1/products/{productId}/price-history")
    public ProductPriceHistoryDto priceHistory(
            @PathVariable @Min(1) Long productId,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant to) {
        return pricing.productPriceHistory(productId, from, to);
    }

    @Operation(summary = "The same as a CSV file for a spreadsheet, one line per seller and time")
    @GetMapping(value = "/api/v1/products/{productId}/price-history.csv", produces = "text/csv;charset=UTF-8")
    public ResponseEntity<String> priceHistoryFile(
            @PathVariable @Min(1) Long productId,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant to) {
        CsvWriter csv = new CsvWriter().row("observed_at", "store", "listing_title", "price", "currency", "simulated");
        pricing.productPriceHistory(productId, from, to).sellers().forEach(seller -> seller.points().forEach(point ->
                csv.row(point.observedAt(), seller.listing().storeName(), seller.listing().title(), point.price(),
                        seller.listing().currency(), seller.listing().synthetic())));
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"nexora-prices-" + productId + ".csv\"")
                .body(csv.toString());
    }
}
