package com.nexora.matching.service;

import com.nexora.catalog.domain.CanonicalProduct;
import com.nexora.catalog.domain.CanonicalProductRepository;
import com.nexora.common.api.PageResponse;
import com.nexora.matching.domain.MatchDecision;
import com.nexora.matching.domain.MatchDecisionRepository;
import com.nexora.pricing.domain.Listing;
import com.nexora.pricing.domain.ListingRepository;
import com.nexora.pricing.domain.MatchStatus;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Listings by match status, each with its latest decision and the product it is linked to or was compared with. */
@Service
public class ReviewQueueService {

    public record ReviewItemDto(
            Long listingId, String title, String brand, String model, String barcode, Map<String, String> attributes,
            String storeName, String sourceName, boolean synthetic, BigDecimal price, String currency,
            String matchStatus, Long suggestedProductId, String suggestedProductTitle, BigDecimal score,
            String reasons, Instant decidedAt) {
    }

    private final ListingRepository listings;
    private final MatchDecisionRepository decisions;
    private final CanonicalProductRepository products;

    public ReviewQueueService(ListingRepository listings, MatchDecisionRepository decisions,
                              CanonicalProductRepository products) {
        this.listings = listings;
        this.decisions = decisions;
        this.products = products;
    }

    @Transactional(readOnly = true)
    public PageResponse<ReviewItemDto> page(MatchStatus status, int page, int size) {
        Specification<Listing> spec = (root, q, cb) -> cb.equal(root.get("matchStatus"), status);
        Page<Listing> result = listings.findAll(spec, PageRequest.of(page, size, Sort.by("id")));
        List<Long> ids = result.map(Listing::getId).getContent();
        Map<Long, MatchDecision> latest = new HashMap<>();
        if (!ids.isEmpty()) {
            decisions.findByListingIdInOrderByDecidedAtDescIdDesc(ids).forEach(d -> latest.putIfAbsent(d.getListingId(), d));
        }
        List<Long> productIds = result.stream().map(l -> productId(l, latest.get(l.getId())))
                .filter(Objects::nonNull).distinct().toList();
        Map<Long, CanonicalProduct> suggested = productIds.isEmpty() ? Map.of()
                : products.findAllById(productIds).stream()
                        .collect(Collectors.toMap(CanonicalProduct::getId, Function.identity()));
        return PageResponse.from(result, l -> {
            MatchDecision d = latest.get(l.getId());
            Long productId = productId(l, d);
            CanonicalProduct p = productId == null ? null : suggested.get(productId);
            return new ReviewItemDto(l.getId(), l.getTitle(), l.getBrand(), l.getModel(), l.getBarcode(), l.getIdentityAttributes(),
                    l.getStore().getName(), l.getStore().getSource().getName(), l.getStore().getSource().isSynthetic(),
                    l.getCurrentPrice(), l.getCurrency(), l.getMatchStatus().name(),
                    p == null ? null : p.getId(), p == null ? null : p.getNormalizedTitle(),
                    d == null ? null : d.getScore(), d == null ? null : d.getReasons(),
                    d == null ? null : d.getDecidedAt());
        });
    }

    private static Long productId(Listing listing, MatchDecision latest) {
        if (listing.getCanonicalProduct() != null) {
            return listing.getCanonicalProduct().getId();
        }
        return latest == null ? null : latest.getCanonicalProductId();
    }
}
