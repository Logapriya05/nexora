package com.nexora.pricing.api;

import com.nexora.common.api.PageResponse;
import com.nexora.pricing.domain.Availability;
import com.nexora.pricing.domain.MatchStatus;
import com.nexora.pricing.service.Freshness;
import com.nexora.pricing.service.ListingSearchCriteria;
import com.nexora.pricing.service.PricingService;
import com.nexora.pricing.service.PricingService.ListingRowDto;
import com.nexora.pricing.service.PricingService.ListingSort;
import com.nexora.pricing.service.PricingService.PriceHistoryDto;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.time.Instant;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Seller listings (matched or not), their freshness and price history. */
@RestController
@RequestMapping("/api/v1/listings")
public class PricingController {

    private final PricingService pricing;

    public PricingController(PricingService pricing) {
        this.pricing = pricing;
    }

    @GetMapping
    public PageResponse<ListingRowDto> search(
            @RequestParam(required = false) @Size(max = 100) String query,
            @RequestParam(required = false) @Min(1) Long storeId,
            @RequestParam(required = false) @Min(1) Long productId,
            @RequestParam(required = false) MatchStatus matchStatus,
            @RequestParam(required = false) Availability availability,
            @RequestParam(required = false) Freshness freshness,
            @RequestParam(required = false) @DecimalMin("0") @Digits(integer = 10, fraction = 4) BigDecimal minPrice,
            @RequestParam(required = false) @DecimalMin("0") @Digits(integer = 10, fraction = 4) BigDecimal maxPrice,
            @RequestParam(defaultValue = "OBSERVED_DESC") ListingSort sort,
            @RequestParam(defaultValue = "0") @Min(0) @Max(PageResponse.LAST_PAGE) int page,
            @RequestParam(defaultValue = "20") @Min(1) @Max(50) int size) {
        return pricing.searchListings(new ListingSearchCriteria(query, storeId, productId, matchStatus, availability,
                freshness, minPrice, maxPrice), sort, page, size);
    }

    @GetMapping("/{listingId}")
    public ListingRowDto get(@PathVariable @Min(1) Long listingId) {
        return pricing.getListing(listingId);
    }

    @GetMapping("/{listingId}/price-history")
    public PriceHistoryDto priceHistory(
            @PathVariable @Min(1) Long listingId,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant to) {
        return pricing.priceHistory(listingId, from, to);
    }
}
