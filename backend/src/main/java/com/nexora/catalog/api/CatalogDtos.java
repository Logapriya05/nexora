package com.nexora.catalog.api;

import com.nexora.pricing.service.Freshness;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

/** Response DTOs for the catalog API. JPA entities never leave the service layer. */
public final class CatalogDtos {

    private CatalogDtos() {
    }

    public record CategoryDto(Long id, Long parentId, String name, String slug) {
    }

    /** Search row. lowestPrice is null when no in-stock matched offer exists. */
    public record ProductSummaryDto(
            Long id,
            String brand,
            String model,
            String title,
            String categorySlug,
            String status,
            long inStockOfferCount,
            BigDecimal lowestPrice,
            String currency) {
    }

    public record AttributeDto(String key, String value) {
    }

    public record ProductDetailDto(
            Long id,
            String brand,
            String model,
            String title,
            CategoryDto category,
            String status,
            List<AttributeDto> attributes,
            long inStockOfferCount,
            BigDecimal lowestPrice,
            String currency) {
    }

    public record ListingDto(
            Long id,
            Long storeId,
            String storeName,
            String storeRegion,
            String sourceName,
            boolean synthetic,
            String title,
            String url,
            String availability,
            String currency,
            BigDecimal price,
            BigDecimal shippingCost,
            Instant lastObservedAt,
            Freshness freshness) {
    }
}
