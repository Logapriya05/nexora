package com.nexora.matching.service;

import com.nexora.alerts.service.AlertEvaluator;
import com.nexora.audit.domain.AuditAction;
import com.nexora.audit.service.AuditService;
import com.nexora.catalog.domain.CanonicalProduct;
import com.nexora.catalog.domain.CanonicalProductRepository;
import com.nexora.catalog.domain.Category;
import com.nexora.catalog.domain.CategoryRepository;
import com.nexora.catalog.domain.ProductAttribute;
import com.nexora.catalog.domain.ProductBarcode;
import com.nexora.catalog.domain.ProductBarcodeRepository;
import com.nexora.catalog.domain.ProductStatus;
import com.nexora.common.api.ConflictException;
import com.nexora.common.api.InvalidRequestException;
import com.nexora.common.api.ResourceNotFoundException;
import com.nexora.common.cache.CatalogChanged;
import com.nexora.matching.domain.MatchDecision;
import com.nexora.matching.domain.MatchDecisionRepository;
import com.nexora.matching.domain.MatchDecisionType;
import com.nexora.normalization.ProductNormalizer;
import com.nexora.pricing.domain.Listing;
import com.nexora.pricing.domain.ListingRepository;
import com.nexora.pricing.domain.MatchStatus;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import java.math.BigDecimal;
import java.time.Clock;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/**
 * Applies {@link ProductMatcher} to listings and records every decision in match_decisions.
 * Runs inside the caller's transaction, so a listing, its observation and its match decision
 * are committed together or not at all.
 */
@Service
public class MatchingService {

    public enum ReviewAction { APPROVE, REJECT, REASSIGN }

    /** Other waiting listings of the brand that are matched again when a product is created. */
    static final int REMATCH_LIMIT = 200;

    public record NewProduct(Long categoryId, String brand, String model, String title) {
    }

    public record CreatedProduct(Long productId, int listingsMatched) {
    }

    private final CanonicalProductRepository products;
    private final ProductBarcodeRepository barcodes;
    private final CategoryRepository categories;
    private final ListingRepository listings;
    private final MatchDecisionRepository decisions;
    private final ProductMatcher matcher;
    private final AuditService audit;
    private final AlertEvaluator alerts;
    private final MeterRegistry meters;
    private final ApplicationEventPublisher events;
    private final Clock clock;

    public MatchingService(CanonicalProductRepository products, ProductBarcodeRepository barcodes, CategoryRepository categories, ListingRepository listings,
                           MatchDecisionRepository decisions, MatchingProperties properties, AuditService audit,
                           AlertEvaluator alerts, MeterRegistry meters, ApplicationEventPublisher events, Clock clock) {
        this.events = events;
        this.products = products;
        this.barcodes = barcodes;
        this.categories = categories;
        this.listings = listings;
        this.decisions = decisions;
        this.matcher = new ProductMatcher(properties.autoThreshold(), properties.reviewThreshold());
        this.audit = audit;
        this.alerts = alerts;
        this.meters = meters;
        this.clock = clock;
    }

    /** Automatic matching for a new or changed listing. The listing must already be saved. */
    @Transactional
    public MatchDecision matchAutomatically(Listing listing) {
        String brand = ProductNormalizer.brandKey(listing.getBrand());
        List<String> shorterBrands = ProductNormalizer.shorterBrandKeys(listing.getBrand());
        List<ProductMatcher.Candidate> candidates = brand.isEmpty() ? List.of()
                : toCandidates(withOwnerOfBarcode(listing.getBarcode(), candidatesOf(listing.getBrand(), shorterBrands)),
                        listing.getBarcode() != null);
        String model = listing.getModel() == null ? null : ProductNormalizer.compactModel(listing.getModel());
        ProductMatcher.ListingIdentity identity = new ProductMatcher.ListingIdentity(
                brand, shorterBrands, model, listing.getBarcode(), ProductNormalizer.titleTokens(listing.getTitle()), listing.getIdentityAttributes());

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
        countAfterCommit(type, result.score());
        return decisions.save(new MatchDecision(listing.getId(), result.productId(), result.score(),
                ProductMatcher.RULE_VERSION, type, String.join("; ", result.reasons()), null, clock.instant()));
    }

    /**
     * nexora.matching.decisions: how sure the matcher was, by outcome and score band. Counted after the commit, because an
     * import repeats a row whose transaction failed.
     */
    private void countAfterCommit(MatchDecisionType type, BigDecimal score) {
        Counter counter = meters.counter("nexora.matching.decisions", "outcome", type.name().toLowerCase(Locale.ROOT),
                "score", scoreBand(score));
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCommit() {
                counter.increment();
            }
        });
    }

    /** A tenth wide, for example "0.8-0.9"; the last one includes 1. "none" means there was no product to compare with. */
    static String scoreBand(BigDecimal score) {
        if (score == null) {
            return "none";
        }
        int tenth = Math.min(9, score.movePointRight(1).intValue());
        return "0." + tenth + "-" + (tenth == 9 ? "1.0" : "0." + (tenth + 1));
    }

    /**
     * A reviewer's decision. Approval is still refused when the product's identity attributes
     * contradict the listing's (for example 256 GB vs 128 GB): a person can resolve doubt, not a contradiction.
     */
    @Transactional
    public MatchDecision review(Long listingId, ReviewAction action, Long productId, Long reviewerId, String note) {
        Listing listing = action == ReviewAction.REASSIGN ? lockDecided(listingId) : lockUndecided(listingId);
        events.publishEvent(new CatalogChanged());
        String reason = note == null || note.isBlank() ? "manual review" : "manual review: " + note.trim();
        if (action == ReviewAction.REJECT) {
            listing.holdForReview(MatchStatus.REJECTED);
            audit.record(AuditAction.MATCH_REJECTED, listingId, Map.of("title", listing.getTitle(), "reason", reason));
            return decisions.save(new MatchDecision(listingId, null, null, "manual", MatchDecisionType.REJECTED,
                    reason, reviewerId, clock.instant()));
        }
        if (productId == null) {
            throw new InvalidRequestException("productId is required to link a listing to a product");
        }
        CanonicalProduct product = products.findWithDetailsById(productId)
                .orElseThrow(() -> new ResourceNotFoundException("Product", productId));
        List<String> conflicts = ProductMatcher.conflicts(listing.getIdentityAttributes(), attributesOf(product));
        if (!conflicts.isEmpty()) {
            throw new ConflictException("Listing and product are different variants: " + String.join(", ", conflicts));
        }
        if (action == ReviewAction.REASSIGN) {
            return reassign(listing, product, reviewerId, reason);
        }
        reason += learnBarcode(listing, product);
        listing.matchTo(product);
        alerts.offersChanged(List.of(productId)); // the product may just have got a cheaper offer
        audit.record(AuditAction.MATCH_APPROVED, listingId,
                Map.of("title", listing.getTitle(), "productId", productId, "reason", reason));
        MatchDecision decision = decisions.save(new MatchDecision(listingId, productId, null, "manual",
                MatchDecisionType.APPROVED, reason, reviewerId, clock.instant()));
        matchOthersWithBarcode(listing, null);
        return decision;
    }

    /** Corrects a wrong decision, automatic or manual. Price history belongs to the listing, so it moves along. */
    private MatchDecision reassign(Listing listing, CanonicalProduct product, Long reviewerId, String reason) {
        CanonicalProduct previous = listing.getCanonicalProduct();
        if (previous != null && previous.getId().equals(product.getId())) {
            throw new ConflictException("Listing " + listing.getId() + " is already linked to product " + product.getId());
        }
        if (listing.getBarcode() != null) {
            barcodes.moveTo(listing.getBarcode(), product.getId());
            reason += "; barcode " + listing.getBarcode() + " now belongs to product " + product.getId();
        }
        listing.matchTo(product);
        alerts.offersChanged(previous == null ? List.of(product.getId()) : List.of(previous.getId(), product.getId()));
        audit.record(AuditAction.MATCH_REASSIGNED, listing.getId(), Map.of("title", listing.getTitle(),
                "fromProductId", previous == null ? "none" : previous.getId(), "productId", product.getId(), "reason", reason));
        MatchDecision decision = decisions.save(new MatchDecision(listing.getId(), product.getId(), null, "manual",
                MatchDecisionType.REASSIGNED, reason, reviewerId, clock.instant()));
        matchOthersWithBarcode(listing, previous == null ? null : previous.getId());
        return decision;
    }

    /** Only a person's decision teaches a barcode; a wrong automatic match must not spread to other stores. */
    private String learnBarcode(Listing listing, CanonicalProduct product) {
        String barcode = listing.getBarcode();
        if (barcode == null) {
            return "";
        }
        if (barcodes.addIfFree(barcode, product.getId()) == 0) {
            Long owner = barcodes.findOwner(barcode).orElseThrow();
            if (!owner.equals(product.getId())) {
                throw new ConflictException("Barcode " + barcode + " belongs to product " + owner
                        + "; link the listing to that product, or first move the listing that is wrongly linked to it");
            }
            return "";
        }
        return "; barcode " + barcode + " learned";
    }

    /** One decision about a barcode counts for every store that sends it. Returns how many listings were linked. */
    private int matchOthersWithBarcode(Listing decided, Long previousProductId) {
        if (decided.getBarcode() == null) {
            return 0;
        }
        int matched = 0;
        Set<Long> affected = new HashSet<>();
        for (Listing other : listings.findByBarcodeForUpdate(decided.getBarcode(), decided.getId(),
                previousProductId == null ? -1L : previousProductId, PageRequest.of(0, REMATCH_LIMIT))) {
            if (other.getCanonicalProduct() != null) {
                affected.add(other.getCanonicalProduct().getId());
            }
            if (matchAutomatically(other).getDecision() == MatchDecisionType.AUTO_MATCHED) {
                matched++;
                affected.add(other.getCanonicalProduct().getId());
            }
        }
        if (!affected.isEmpty()) {
            alerts.offersChanged(affected);
        }
        return matched;
    }

    /**
     * A reviewer creates the product that a listing had no match for. Its identity attributes come from the listing, so
     * the two cannot contradict each other. Waiting listings of the same brand are then matched again by the normal rules.
     */
    @Transactional
    public CreatedProduct createProduct(Long listingId, NewProduct request, Long reviewerId) {
        String brand = ProductNormalizer.brandKey(request.brand());
        String model = ProductNormalizer.compactModel(request.model());
        String title = ProductNormalizer.normalizeText(request.title());
        if (brand.isEmpty() || model.isEmpty() || title.isEmpty()) {
            throw new InvalidRequestException("brand, model and title must each contain a letter or a digit");
        }
        events.publishEvent(new CatalogChanged());
        products.lockBrand(brand);
        Listing listing = lockUndecided(listingId);
        Category category = categories.findById(request.categoryId())
                .orElseThrow(() -> new ResourceNotFoundException("Category", request.categoryId()));
        String displayBrand = ProductNormalizer.cleanDisplayText(request.brand());
        for (CanonicalProduct existing : candidatesOf(displayBrand, List.of())) {
            if (ProductNormalizer.compactModel(existing.getModel()).equals(model)
                    && attributesOf(existing).equals(listing.getIdentityAttributes())) {
                throw new ConflictException("Product " + existing.getId() + " (" + existing.getNormalizedTitle()
                        + ") already has this brand, model and attributes; approve the match with it instead");
            }
        }
        CanonicalProduct product = products.saveAndFlush(new CanonicalProduct(category, displayBrand,
                ProductNormalizer.cleanDisplayText(request.model()), title, listing.getIdentityAttributes()));
        String learned = learnBarcode(listing, product);
        listing.matchTo(product);
        decisions.save(new MatchDecision(listingId, product.getId(), null, "manual", MatchDecisionType.APPROVED,
                "manual review: new product created from this listing" + learned, reviewerId, clock.instant()));

        int matched = 1 + matchOthersWithBarcode(listing, null);
        for (Listing waiting : listings.findPendingByBrandForUpdate(displayBrand, brand, PageRequest.of(0, REMATCH_LIMIT))) {
            if (!waiting.getId().equals(listingId) && waiting.getMatchStatus() == MatchStatus.PENDING
                    && matchAutomatically(waiting).getDecision() == MatchDecisionType.AUTO_MATCHED) {
                matched++;
            }
        }
        audit.record(AuditAction.PRODUCT_CREATED, product.getId(),
                Map.of("title", title, "listingId", listingId, "listingsMatched", matched));
        return new CreatedProduct(product.getId(), matched);
    }

    /** By key, and by the plain name for scripts whose letters the database may see differently than Java. */
    private List<CanonicalProduct> candidatesOf(String brand, List<String> shorterBrands) {
        Set<String> keys = new HashSet<>(shorterBrands);
        keys.add(ProductNormalizer.brandKey(brand));
        return products.findCandidatesByBrand(keys, brand.trim().toLowerCase(Locale.ROOT), ProductStatus.ACTIVE);
    }

    private Listing lock(Long listingId) {
        return listings.findByIdForUpdate(listingId).orElseThrow(() -> new ResourceNotFoundException("Listing", listingId));
    }

    private Listing lockDecided(Long listingId) {
        Listing listing = lock(listingId);
        if (listing.getMatchStatus() != MatchStatus.MATCHED && listing.getMatchStatus() != MatchStatus.REJECTED) {
            throw new ConflictException("Listing " + listingId + " is " + listing.getMatchStatus()
                    + "; approve or reject it instead of reassigning it");
        }
        return listing;
    }

    private Listing lockUndecided(Long listingId) {
        Listing listing = lock(listingId);
        if (listing.getMatchStatus() != MatchStatus.NEEDS_REVIEW && listing.getMatchStatus() != MatchStatus.PENDING) {
            throw new ConflictException("Listing " + listingId + " is " + listing.getMatchStatus()
                    + "; only PENDING or NEEDS_REVIEW listings can be reviewed");
        }
        return listing;
    }

    private List<CanonicalProduct> withOwnerOfBarcode(String barcode, List<CanonicalProduct> candidates) {
        Long owner = barcode == null ? null : barcodes.findOwner(barcode).orElse(null);
        if (owner == null || candidates.stream().anyMatch(p -> p.getId().equals(owner))) {
            return candidates;
        }
        List<CanonicalProduct> all = new ArrayList<>(candidates);
        products.findWithDetailsById(owner).filter(p -> p.getStatus() == ProductStatus.ACTIVE).ifPresent(all::add);
        return all;
    }

    /** @param withBarcodes false saves a query: without a barcode in the listing they are not compared */
    private List<ProductMatcher.Candidate> toCandidates(List<CanonicalProduct> found, boolean withBarcodes) {
        Map<Long, Set<String>> byProduct = !withBarcodes || found.isEmpty() ? Map.of()
                : barcodes.findByProductIdIn(found.stream().map(CanonicalProduct::getId).toList()).stream()
                        .collect(Collectors.groupingBy(ProductBarcode::getProductId,
                                Collectors.mapping(ProductBarcode::getBarcode, Collectors.toSet())));
        return found.stream().map(p -> new ProductMatcher.Candidate(p.getId(), p.getBrand(), p.getModel(),
                p.getNormalizedTitle(), attributesOf(p), byProduct.getOrDefault(p.getId(), Set.of()))).toList();
    }

    private static Map<String, String> attributesOf(CanonicalProduct p) {
        return p.getAttributes().stream()
                .collect(Collectors.toMap(ProductAttribute::getAttributeKey, ProductAttribute::getNormalizedValue));
    }
}
