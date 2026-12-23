package com.nexora.storefront.api;

import com.nexora.catalog.api.CatalogDtos.AttributeDto;
import com.nexora.catalog.api.CatalogDtos.CategoryDto;
import com.nexora.catalog.api.CatalogDtos.UnitPriceDto;
import com.nexora.pricing.service.Freshness;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

/** Response DTOs of the product pages. */
public final class StorefrontDtos {

    private StorefrontDtos() {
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
            BigDecimal highestPrice,
            String currency,
            String variant,
            String imageKey,
            UnitPriceDto unitPrice) {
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
            BigDecimal highestPrice,
            String currency,
            String variant,
            String imageKey,
            UnitPriceDto unitPrice) {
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
