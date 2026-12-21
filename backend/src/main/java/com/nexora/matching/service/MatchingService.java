package com.nexora.matching.service;

import com.nexora.alerts.service.AlertEvaluator;
import com.nexora.audit.domain.AuditAction;
import com.nexora.audit.service.AuditService;
import com.nexora.catalog.domain.CanonicalProduct;
import com.nexora.catalog.domain.CanonicalProductRepository;
import com.nexora.catalog.domain.ProductAttribute;
import com.nexora.catalog.domain.ProductStatus;
import com.nexora.common.api.ConflictException;
import com.nexora.common.api.InvalidRequestException;
import com.nexora.common.api.ResourceNotFoundException;
import com.nexora.matching.domain.MatchDecision;
import com.nexora.matching.domain.MatchDecisionRepository;
import com.nexora.matching.domain.MatchDecisionType;
import com.nexora.pricing.domain.Listing;
import com.nexora.pricing.domain.ListingRepository;
import com.nexora.pricing.domain.MatchStatus;
import java.time.Clock;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Applies {@link ProductMatcher} to listings and records every decision in match_decisions.
 * Runs inside the caller's transaction, so a listing, its observation and its match decision
 * are committed together or not at all.
 */
@Service
public class MatchingService {

    public enum ReviewAction { APPROVE, REJECT }

    private final CanonicalProductRepository products;
    private final ListingRepository listings;
    private final MatchDecisionRepository decisions;
    private final ProductMatcher matcher;
    private final AuditService audit;
    private final AlertEvaluator alerts;
    private final Clock clock;

    public MatchingService(CanonicalProductRepository products, ListingRepository listings,
                           MatchDecisionRepository decisions, MatchingProperties properties, AuditService audit,
                           AlertEvaluator alerts, Clock clock) {
        this.products = products;
        this.listings = listings;
        this.decisions = decisions;
        this.matcher = new ProductMatcher(properties.autoThreshold(), properties.reviewThreshold());
        this.audit = audit;
        this.alerts = alerts;
        this.clock = clock;
    }

    /** Automatic matching for a new or changed listing. The listing must already be saved. */
    @Transactional
    public MatchDecision matchAutomatically(Listing listing) {
        String brand = ProductNormalizer.normalizeBrand(listing.getBrand());
        List<ProductMatcher.Candidate> candidates = brand.isEmpty() ? List.of()
                : products.findByBrandIgnoreCaseAndStatus(brand, ProductStatus.ACTIVE).stream()
                        .map(MatchingService::toCandidate)
                        .toList();
        String model = listing.getModel() == null ? null : ProductNormalizer.compactModel(listing.getModel());
        ProductMatcher.ListingIdentity identity = new ProductMatcher.ListingIdentity(
                brand, model, ProductNormalizer.titleTokens(listing.getTitle()), listing.getIdentityAttributes());

        ProductMatcher.Result result = matcher.match(identity, candidates);
        MatchDecisionType type = switch (result.outcome()) {
            case AUTO_MATCH -> {
                listing.matchTo(products.getReferenceById(result.productId()));
                yield MatchDecisionType.AUTO_MATCHED;
            }
            case REVIEW -> {
                listing.holdForReview(MatchStatus.NEEDS_REVIEW);
                yield MatchDecisionType.NEEDS_REVIEW;
            }
            case NO_CANDIDATE -> {
                listing.holdForReview(MatchStatus.PENDING);
                yield MatchDecisionType.NO_CANDIDATE;
            }
        };
        return decisions.save(new MatchDecision(listing.getId(), result.productId(), result.score(),
                ProductMatcher.RULE_VERSION, type, String.join("; ", result.reasons()), null, clock.instant()));
    }

    /**
     * A reviewer's decision. Approval is still refused when the product's identity attributes
     * contradict the listing's (for example 256 GB vs 128 GB): a person can resolve doubt, not a contradiction.
     */
    @Transactional
    public MatchDecision review(Long listingId, ReviewAction action, Long productId, Long reviewerId, String note) {
        Listing listing = listings.findByIdForUpdate(listingId)
                .orElseThrow(() -> new ResourceNotFoundException("Listing", listingId));
        if (listing.getMatchStatus() != MatchStatus.NEEDS_REVIEW && listing.getMatchStatus() != MatchStatus.PENDING) {
            throw new ConflictException("Listing " + listingId + " is " + listing.getMatchStatus()
                    + "; only PENDING or NEEDS_REVIEW listings can be reviewed");
        }
        String reason = note == null || note.isBlank() ? "manual review" : "manual review: " + note.trim();
        if (action == ReviewAction.REJECT) {
            listing.holdForReview(MatchStatus.REJECTED);
            audit.record(AuditAction.MATCH_REJECTED, listingId, Map.of("title", listing.getTitle(), "reason", reason));
            return decisions.save(new MatchDecision(listingId, null, null, "manual", MatchDecisionType.REJECTED,
                    reason, reviewerId, clock.instant()));
        }
        if (productId == null) {
            throw new InvalidRequestException("productId is required to approve a match");
        }
        CanonicalProduct product = products.findWithDetailsById(productId)
                .orElseThrow(() -> new ResourceNotFoundException("Product", productId));
        List<String> conflicts = ProductMatcher.conflicts(listing.getIdentityAttributes(), attributesOf(product));
        if (!conflicts.isEmpty()) {
            throw new ConflictException("Listing and product are different variants: " + String.join(", ", conflicts));
        }
        listing.matchTo(product);
        alerts.offersChanged(List.of(productId)); // the product may just have got a cheaper offer
        audit.record(AuditAction.MATCH_APPROVED, listingId,
                Map.of("title", listing.getTitle(), "productId", productId, "reason", reason));
        return decisions.save(new MatchDecision(listingId, productId, null, "manual", MatchDecisionType.APPROVED,
                reason, reviewerId, clock.instant()));
    }

    private static ProductMatcher.Candidate toCandidate(CanonicalProduct p) {
        return new ProductMatcher.Candidate(p.getId(), p.getBrand(), p.getModel(), p.getNormalizedTitle(),
                attributesOf(p));
    }

    private static Map<String, String> attributesOf(CanonicalProduct p) {
        return p.getAttributes().stream()
                .collect(Collectors.toMap(ProductAttribute::getAttributeKey, ProductAttribute::getNormalizedValue));
    }
}
