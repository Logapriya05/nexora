package com.nexora.catalog.api;

import com.nexora.catalog.domain.Category;
import java.math.BigDecimal;

/** Response parts that describe products without their prices. JPA entities never leave the service layer. */
public final class CatalogDtos {

    private CatalogDtos() {
    }

    public record CategoryDto(Long id, Long parentId, String name, String slug, int version) {
        public static CategoryDto from(Category c) {
            return new CategoryDto(c.getId(), c.getParentId(), c.getName(), c.getSlug(), c.getVersion());
        }
    }

    /** What one kg, litre or piece costs at the lowest price, so that pack sizes can be compared. */
    public record UnitPriceDto(BigDecimal amount, String unit) {
    }

    public record AttributeDto(String key, String value) {
    }
}
