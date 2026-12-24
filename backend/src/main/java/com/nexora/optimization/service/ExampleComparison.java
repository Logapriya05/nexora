package com.nexora.optimization.service;

import com.nexora.catalog.domain.CanonicalProduct;
import com.nexora.catalog.domain.CanonicalProductRepository;
import com.nexora.catalog.domain.ProductAttribute;
import com.nexora.catalog.domain.ProductStatus;
import com.nexora.catalog.service.PackSize;
import com.nexora.optimization.api.OptimizationDtos.OptimizationRunDto;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * The shopping list that the start page explains, compared by the same optimizer as everybody's own lists
 * (DECISIONS.md D59). Nothing is stored.
 */
@Service
public class ExampleComparison {

    public record ExampleItemDto(Long productId, String name, String variant, String imageKey, int quantity) {
    }

    public record ExampleDto(List<ExampleItemDto> items, OptimizationRunDto comparison) {
    }

    /**
     * Normalized title and quantity; a demo visitor finds the same list in the account. Seven items in four stores stay
     * below the default limit of the multi-store search.
     */
    public static final Map<String, Integer> WEEKLY_GROCERIES = inOrder(Map.entry("harvest gold sona masoori rice 5kg", 1),
            Map.entry("dalwala toor dal 1kg", 1), Map.entry("pureleaf sunflower oil 1l", 2),
            Map.entry("farm fresh tomato hybrid 1kg", 2), Map.entry("farm fresh onion nashik 1kg", 2),
            Map.entry("farm fresh banana robusta 12 pcs", 1), Map.entry("gokul farms toned milk 1l", 3));

    /** For the small demo catalog, which has no fresh food. */
    private static final Map<String, Integer> STAPLES = inOrder(Map.entry("annapoorna mills whole wheat atta 10kg", 1),
            Map.entry("crunchway california almonds 500g", 1), Map.entry("harvest gold basmati rice 5kg", 1),
            Map.entry("pureleaf sunflower oil 1l", 1));

    private final CanonicalProductRepository products;
    private final OptimizationService optimization;

    public ExampleComparison(CanonicalProductRepository products, OptimizationService optimization) {
        this.products = products;
        this.optimization = optimization;
    }

    /** Empty when the catalog has neither list, or a product of it is sold out everywhere. */
    @Transactional(readOnly = true)
    public Optional<ExampleDto> get() {
        return List.of(WEEKLY_GROCERIES, STAPLES).stream().map(this::find).flatMap(Optional::stream).findFirst()
                .map(this::compare).filter(example -> example.comparison().recommendedPlan() != null);
    }

    private ExampleDto compare(Map<CanonicalProduct, Integer> quantities) {
        List<ExampleItemDto> items = quantities.entrySet().stream().map(e -> toItem(e.getKey(), e.getValue())).toList();
        return new ExampleDto(items, optimization.compare(quantities));
    }

    private Optional<Map<CanonicalProduct, Integer>> find(Map<String, Integer> list) {
        Map<String, CanonicalProduct> found = products
                .findByNormalizedTitleInAndStatusOrderById(list.keySet(), ProductStatus.ACTIVE).stream()
                .collect(Collectors.toMap(CanonicalProduct::getNormalizedTitle, p -> p, (first, later) -> first));
        if (found.size() < list.size()) {
            return Optional.empty();
        }
        Map<CanonicalProduct, Integer> quantities = new LinkedHashMap<>();
        list.forEach((title, quantity) -> quantities.put(found.get(title), quantity));
        return Optional.of(quantities);
    }

    private static ExampleItemDto toItem(CanonicalProduct p, int quantity) {
        String variant = PackSize.describe(p.getAttributes().stream()
                .collect(Collectors.toMap(ProductAttribute::getAttributeKey, ProductAttribute::getNormalizedValue)));
        return new ExampleItemDto(p.getId(), p.getModel(), variant, p.getImageKey(), quantity);
    }

    @SafeVarargs
    private static Map<String, Integer> inOrder(Map.Entry<String, Integer>... entries) {
        Map<String, Integer> map = new LinkedHashMap<>();
        for (Map.Entry<String, Integer> entry : entries) {
            map.put(entry.getKey(), entry.getValue());
        }
        return Collections.unmodifiableMap(map);
    }
}
