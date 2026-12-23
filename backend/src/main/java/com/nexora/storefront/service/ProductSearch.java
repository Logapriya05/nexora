package com.nexora.storefront.service;

import com.nexora.common.api.PageResponse;
import com.nexora.common.cache.SharedCache;
import com.nexora.storefront.api.StorefrontDtos.ProductSummaryDto;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Arrays;
import java.util.HexFormat;
import org.springframework.stereotype.Component;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

/**
 * Product search with the slow part cached: sorting by price reads the offers of every matching product. Text searches
 * have too many different answers to be worth storing, and the order by name is fast without help.
 */
@Component
public class ProductSearch {

    private static final TypeReference<PageResponse<ProductSummaryDto>> PAGE = new TypeReference<>() {
    };

    private final CatalogService catalog;
    private final SharedCache cache;
    private final JsonMapper json;

    public ProductSearch(CatalogService catalog, SharedCache cache, JsonMapper json) {
        this.catalog = catalog;
        this.cache = cache;
        this.json = json;
    }

    public PageResponse<ProductSummaryDto> search(ProductSearchCriteria criteria, ProductSort sort, int page, int size) {
        boolean textSearch = criteria.query() != null && !criteria.query().isBlank();
        if (sort == ProductSort.NAME || textSearch) {
            return catalog.searchProducts(criteria, sort, page, size);
        }
        return cache.get("products-by-price", keyOf(criteria, sort, page, size), PAGE,
                () -> catalog.searchProducts(criteria, sort, page, size));
    }

    /** A hash of the JSON: a fixed length, and no typed text can imitate another search. */
    private String keyOf(ProductSearchCriteria criteria, ProductSort sort, int page, int size) {
        String text = json.writeValueAsString(Arrays.asList(criteria, sort, page, size));
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(text.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 is always available", e);
        }
    }
}
