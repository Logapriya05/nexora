package com.nexora.storefront.api;

import com.nexora.catalog.api.CatalogDtos.AttributeDto;
import com.nexora.catalog.api.CatalogDtos.CategoryDto;
import com.nexora.common.api.InvalidRequestException;
import com.nexora.common.api.PageResponse;
import com.nexora.pricing.domain.Availability;
import com.nexora.pricing.service.Freshness;
import com.nexora.storefront.api.StorefrontDtos.ListingDto;
import com.nexora.storefront.api.StorefrontDtos.ProductDetailDto;
import com.nexora.storefront.api.StorefrontDtos.ProductSummaryDto;
import com.nexora.storefront.service.CatalogService;
import com.nexora.storefront.service.ProductSearch;
import com.nexora.storefront.service.ProductSearchCriteria;
import com.nexora.storefront.service.ProductSort;
import io.swagger.v3.oas.annotations.Operation;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Public, read-only catalog endpoints. */
@RestController
@RequestMapping("/api/v1")
public class CatalogController {

    static final int MAX_PAGE_SIZE = 50;

    private final CatalogService catalog;
    private final ProductSearch search;

    public CatalogController(CatalogService catalog, ProductSearch search) {
        this.catalog = catalog;
        this.search = search;
    }

    @GetMapping("/categories")
    public List<CategoryDto> categories() {
        return catalog.listCategories();
    }

    @Operation(summary = "The most common identity attribute values, for the attribute filter")
    @GetMapping("/product-attributes")
    public List<AttributeDto> attributes() {
        return catalog.listAttributes();
    }

    @Operation(summary = "Search products", description = "attribute is key:value, e.g. storage_gb:128, and may be repeated. "
            + "storeId, minPrice, maxPrice, availability and freshness must all hold for one offer; "
            + "without availability only in-stock offers count")
    @GetMapping("/products")
    public PageResponse<ProductSummaryDto> searchProducts(
            @RequestParam(required = false) @Size(max = 100) String query,
            @RequestParam(required = false) @Size(max = 120) String category,
            @RequestParam(required = false) @Size(max = 120) String brand,
            @RequestParam(required = false) @Size(max = 6) List<String> attribute,
            @RequestParam(required = false) @Min(1) Long storeId,
            @RequestParam(required = false) @DecimalMin("0") @Digits(integer = 10, fraction = 4) BigDecimal minPrice,
            @RequestParam(required = false) @DecimalMin("0") @Digits(integer = 10, fraction = 4) BigDecimal maxPrice,
            @RequestParam(required = false) Availability availability,
            @RequestParam(required = false) Freshness freshness,
            @RequestParam(defaultValue = "NAME") ProductSort sort,
            @RequestParam(defaultValue = "0") @Min(0) @Max(PageResponse.LAST_PAGE) int page,
            @RequestParam(defaultValue = "20") @Min(1) @Max(MAX_PAGE_SIZE) int size) {
        return search.search(new ProductSearchCriteria(query, category, brand, parseAttributes(attribute),
                storeId, minPrice, maxPrice, availability, freshness), sort, page, size);
    }

    private static Map<String, String> parseAttributes(List<String> attributes) {
        Map<String, String> parsed = new LinkedHashMap<>();
        for (String attribute : attributes == null ? List.<String>of() : attributes) {
            String[] parts = attribute.trim().toLowerCase(Locale.ROOT).split(":", 2);
            if (parts.length != 2 || parts[0].isBlank() || parts[1].isBlank()) {
                throw new InvalidRequestException("attribute must look like key:value, for example storage_gb:128");
            }
            if (parsed.put(parts[0].trim(), parts[1].trim()) != null) {
                throw new InvalidRequestException("attribute " + parts[0].trim() + " is given twice");
            }
        }
        return parsed;
    }

    @GetMapping("/products/{productId}")
    public ProductDetailDto product(@PathVariable @Min(1) Long productId) {
        return catalog.getProduct(productId);
    }

    @GetMapping("/products/{productId}/listings")
    public List<ListingDto> listings(@PathVariable @Min(1) Long productId) {
        return catalog.getListings(productId);
    }
}
