package com.nexora.storefront.service;

import com.nexora.catalog.api.CatalogDtos.AttributeDto;
import com.nexora.catalog.api.CatalogDtos.CategoryDto;
import com.nexora.catalog.domain.CanonicalProduct;
import com.nexora.catalog.domain.CanonicalProductRepository;
import com.nexora.catalog.domain.CanonicalProductRepository.CategoryProducts;
import com.nexora.catalog.domain.Category;
import com.nexora.catalog.domain.CategoryRepository;
import com.nexora.catalog.domain.ProductAttribute;
import com.nexora.catalog.service.PackSize;
import com.nexora.common.api.InvalidRequestException;
import com.nexora.common.api.PageResponse;
import com.nexora.common.api.ResourceNotFoundException;
import com.nexora.pricing.domain.Listing;
import com.nexora.pricing.domain.ListingRepository;
import com.nexora.pricing.domain.OfferSummary;
import com.nexora.pricing.service.FreshnessPolicy;
import com.nexora.source.domain.Store;
import com.nexora.storefront.api.StorefrontDtos.ListingDto;
import com.nexora.storefront.api.StorefrontDtos.ProductDetailDto;
import com.nexora.storefront.api.StorefrontDtos.ProductSummaryDto;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Read side of the catalog. readOnly transactions let Hibernate skip dirty checking,
 * and all entity-to-DTO mapping happens inside the transaction (open-in-view is off).
 */
@Service
@Transactional(readOnly = true)
public class CatalogService {

    private static final Sort NAME_SORT = Sort.by("brand", "model", "id");
    private static final int MAX_ATTRIBUTE_VALUES = 200;

    private final CanonicalProductRepository products;
    private final CategoryRepository categories;
    private final ListingRepository listings;
    private final FreshnessPolicy freshness;

    public CatalogService(CanonicalProductRepository products, CategoryRepository categories,
                          ListingRepository listings, FreshnessPolicy freshness) {
        this.products = products;
        this.categories = categories;
        this.listings = listings;
        this.freshness = freshness;
    }

    public List<CategoryDto> listCategories() {
        List<Category> all = categories.findAllByOrderByNameAsc();
        Map<Long, List<Category>> children = all.stream().filter(c -> c.getParentId() != null)
                .collect(Collectors.groupingBy(Category::getParentId));
        Map<Long, Long> active = products.countActiveByCategory().stream()
                .collect(Collectors.toMap(CategoryProducts::getCategoryId, CategoryProducts::getActive));
        return all.stream().filter(c -> !isRetired(c, children, active)).map(CategoryDto::from).toList();
    }

    /** Only discontinued products are left in it and below it. A new category without any product is not retired. */
    private static boolean isRetired(Category c, Map<Long, List<Category>> children, Map<Long, Long> active) {
        List<Category> below = children.getOrDefault(c.getId(), List.of());
        boolean everHadSomething = active.containsKey(c.getId()) || !below.isEmpty();
        return everHadSomething && active.getOrDefault(c.getId(), 0L) == 0
                && below.stream().allMatch(child -> isRetired(child, children, active));
    }

    /** Most common first, so a large catalog still offers useful values. */
    public List<AttributeDto> listAttributes() {
        return products.findCommonAttributes(PageRequest.of(0, MAX_ATTRIBUTE_VALUES)).stream()
                .map(a -> new AttributeDto(a.getKey(), a.getValue())).toList();
    }

    public PageResponse<ProductSummaryDto> searchProducts(ProductSearchCriteria criteria, ProductSort sort, int page, int size) {
        if (criteria.minPrice() != null && criteria.maxPrice() != null
                && criteria.minPrice().compareTo(criteria.maxPrice()) > 0) {
            throw new InvalidRequestException("minPrice must not be greater than maxPrice");
        }
        Optional<Specification<CanonicalProduct>> spec = buildSpecification(criteria);
        if (spec.isEmpty()) {
            // An unknown category slug cannot match anything.
            return new PageResponse<>(List.of(), page, size, 0, 0);
        }
        // The lowest price is not a column of the product, so that order is part of the specification.
        Page<CanonicalProduct> result = sort == ProductSort.NAME
                ? products.findAll(spec.get(), PageRequest.of(page, size, NAME_SORT))
                : products.findAll(spec.get().and(ProductSpecifications.orderByLowestPrice(sort == ProductSort.PRICE_ASC)),
                        PageRequest.of(page, size));

        Map<Long, OfferSummary> offers = result.isEmpty()
                ? Map.of()
                : listings.summarizeInStockOffers(result.map(CanonicalProduct::getId).getContent()).stream()
                        .collect(Collectors.toMap(OfferSummary::productId, Function.identity()));

        // Category is LAZY; the page is small (max 50) and categories sit in the
        // persistence context after the first load, so this costs a handful of lookups.
        Map<Long, Map<String, String>> attributes = result.isEmpty()
                ? Map.of()
                : products.findAttributes(result.map(CanonicalProduct::getId).getContent()).stream()
                        .collect(Collectors.groupingBy(a -> a.getProduct().getId(),
                                Collectors.toMap(ProductAttribute::getAttributeKey, ProductAttribute::getNormalizedValue)));
        return PageResponse.from(result,
                p -> toSummary(p, offers.get(p.getId()), attributes.getOrDefault(p.getId(), Map.of())));
    }

    public ProductDetailDto getProduct(Long productId) {
        CanonicalProduct product = products.findWithDetailsById(productId)
                .orElseThrow(() -> new ResourceNotFoundException("Product", productId));
        OfferSummary offer = listings.summarizeInStockOffers(List.of(productId)).stream().findFirst().orElse(null);
        List<AttributeDto> attributes = product.getAttributes().stream()
                .map(a -> new AttributeDto(a.getAttributeKey(), a.getNormalizedValue()))
                .toList();
        Map<String, String> identity = attributes.stream().collect(Collectors.toMap(AttributeDto::key, AttributeDto::value));
        return new ProductDetailDto(
                product.getId(),
                product.getBrand(),
                product.getModel(),
                product.getNormalizedTitle(),
                CategoryDto.from(product.getCategory()),
                product.getStatus().name(),
                attributes,
                offer == null ? 0 : offer.inStockOfferCount(),
                offer == null ? null : offer.lowestPrice(),
                offer == null ? null : offer.highestPrice(),
                offer == null ? null : offer.currency(),
                PackSize.describe(identity),
                product.getImageKey(),
                offer == null ? null : PackSize.unitPrice(offer.lowestPrice(), identity));
    }

    public List<ListingDto> getListings(Long productId) {
        if (!products.existsById(productId)) {
            throw new ResourceNotFoundException("Product", productId);
        }
        return listings.findMatchedByProductId(productId).stream().map(this::toDto).toList();
    }

    /** Returns empty when the requested category does not exist. */
    private Optional<Specification<CanonicalProduct>> buildSpecification(ProductSearchCriteria criteria) {
        Specification<CanonicalProduct> spec = ProductSpecifications.isActive();
        if (hasText(criteria.query())) {
            spec = spec.and(ProductSpecifications.textContains(criteria.query()));
        }
        if (hasText(criteria.brand())) {
            spec = spec.and(ProductSpecifications.brandEquals(criteria.brand()));
        }
        if (hasText(criteria.categorySlug())) {
            Set<Long> ids = categoryWithDescendants(criteria.categorySlug().trim());
            if (ids.isEmpty()) {
                return Optional.empty();
            }
            spec = spec.and(ProductSpecifications.categoryIn(ids));
        }
        for (Map.Entry<String, String> attribute : criteria.attributes().entrySet()) {
            spec = spec.and(ProductSpecifications.hasAttribute(attribute.getKey(), attribute.getValue()));
        }
        if (criteria.filtersOffers()) {
            spec = spec.and(ProductSpecifications.hasOffer(criteria, freshness));
        }
        return Optional.of(spec);
    }

    /** "groceries" should also return products filed under "fruits". */
    private Set<Long> categoryWithDescendants(String slug) {
        List<Category> all = categories.findAll(); // small reference table
        Optional<Category> root = all.stream().filter(c -> c.getSlug().equals(slug)).findFirst();
        if (root.isEmpty()) {
            return Set.of();
        }
        Map<Long, List<Long>> childrenByParent = all.stream()
                .filter(c -> c.getParentId() != null)
                .collect(Collectors.groupingBy(Category::getParentId,
                        Collectors.mapping(Category::getId, Collectors.toList())));
        Set<Long> result = new HashSet<>();
        Deque<Long> queue = new ArrayDeque<>(List.of(root.get().getId()));
        while (!queue.isEmpty()) {
            Long id = queue.pop();
            if (result.add(id)) {
                queue.addAll(childrenByParent.getOrDefault(id, List.of()));
            }
        }
        return result;
    }

    private static ProductSummaryDto toSummary(CanonicalProduct p, OfferSummary offer, Map<String, String> attributes) {
        return new ProductSummaryDto(
                p.getId(),
                p.getBrand(),
                p.getModel(),
                p.getNormalizedTitle(),
                p.getCategory().getSlug(),
                p.getStatus().name(),
                offer == null ? 0 : offer.inStockOfferCount(),
                offer == null ? null : offer.lowestPrice(),
                offer == null ? null : offer.highestPrice(),
                offer == null ? null : offer.currency(),
                PackSize.describe(attributes),
                p.getImageKey(),
                offer == null ? null : PackSize.unitPrice(offer.lowestPrice(), attributes));
    }

    private ListingDto toDto(Listing l) {
        Store store = l.getStore();
        return new ListingDto(
                l.getId(),
                store.getId(),
                store.getName(),
                store.getRegion(),
                store.getSource().getName(),
                store.getSource().isSynthetic(),
                l.getTitle(),
                l.getUrl(),
                l.getAvailability().name(),
                l.getCurrency(),
                l.getCurrentPrice(),
                l.getShippingCost(),
                l.getLastObservedAt(),
                freshness.classify(l.getLastObservedAt()));
    }

    private static boolean hasText(String s) {
        return s != null && !s.isBlank();
    }
}
