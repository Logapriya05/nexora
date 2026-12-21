package com.nexora.catalog.api;

import com.nexora.catalog.api.CatalogDtos.CategoryDto;
import com.nexora.catalog.api.CatalogDtos.ListingDto;
import com.nexora.catalog.api.CatalogDtos.ProductDetailDto;
import com.nexora.catalog.api.CatalogDtos.ProductSummaryDto;
import com.nexora.catalog.service.CatalogService;
import com.nexora.catalog.service.ProductSearchCriteria;
import com.nexora.common.api.PageResponse;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Size;
import java.util.List;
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

    public CatalogController(CatalogService catalog) {
        this.catalog = catalog;
    }

    @GetMapping("/categories")
    public List<CategoryDto> categories() {
        return catalog.listCategories();
    }

    @GetMapping("/products")
    public PageResponse<ProductSummaryDto> searchProducts(
            @RequestParam(required = false) @Size(max = 100) String query,
            @RequestParam(required = false) @Size(max = 120) String category,
            @RequestParam(required = false) @Size(max = 120) String brand,
            @RequestParam(defaultValue = "0") @Min(0) int page,
            @RequestParam(defaultValue = "20") @Min(1) @Max(MAX_PAGE_SIZE) int size) {
        return catalog.searchProducts(new ProductSearchCriteria(query, category, brand), page, size);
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
