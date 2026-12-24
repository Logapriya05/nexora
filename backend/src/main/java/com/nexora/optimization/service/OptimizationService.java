package com.nexora.optimization.service;

import com.nexora.catalog.domain.CanonicalProduct;
import com.nexora.catalog.domain.ProductAttribute;
import com.nexora.catalog.service.PackSize;
import com.nexora.common.api.ConflictException;
import com.nexora.common.api.ResourceNotFoundException;
import com.nexora.identity.domain.UserPreferences;
import com.nexora.identity.service.AccountService;
import com.nexora.identity.service.CurrentUser;
import com.nexora.lists.domain.ShoppingList;
import com.nexora.lists.service.ShoppingListService;
import com.nexora.optimization.api.OptimizationDtos.ConstraintsDto;
import com.nexora.optimization.api.OptimizationDtos.LineDto;
import com.nexora.optimization.api.OptimizationDtos.OptimizationRunDto;
import com.nexora.optimization.api.OptimizationDtos.OrderDto;
import com.nexora.optimization.api.OptimizationDtos.PlanDto;
import com.nexora.optimization.api.OptimizationDtos.StatsDto;
import com.nexora.optimization.domain.OptimizationRun;
import com.nexora.optimization.domain.OptimizationRunRepository;
import com.nexora.optimization.domain.StoreCostRule;
import com.nexora.optimization.domain.StoreCostRuleRepository;
import com.nexora.optimization.domain.StoreCoupon;
import com.nexora.optimization.domain.StoreCouponRepository;
import com.nexora.optimization.engine.Coupon;
import com.nexora.optimization.engine.Demand;
import com.nexora.optimization.engine.Line;
import com.nexora.optimization.engine.Offer;
import com.nexora.optimization.engine.OptimizationConstraints;
import com.nexora.optimization.engine.OptimizationOutcome;
import com.nexora.optimization.engine.OrderCost;
import com.nexora.optimization.engine.Plan;
import com.nexora.optimization.engine.ShoppingOptimizer;
import com.nexora.optimization.engine.StoreTerms;
import com.nexora.pricing.domain.Availability;
import com.nexora.pricing.domain.Listing;
import com.nexora.pricing.domain.ListingRepository;
import com.nexora.pricing.service.FreshnessPolicy;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.TimeUnit;
import java.util.stream.Collectors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.ObjectMapper;

/**
 * Loads a list's demand, the matching offers and store rules, runs the pure {@link ShoppingOptimizer},
 * and stores the explained result. PostgreSQL is the only data source; nothing is cached.
 */
@Service
public class OptimizationService {

    public static final String CURRENCY = "INR";

    static final List<String> ASSUMPTIONS = List.of(
            "Only listings matched to the canonical product, IN_STOCK and priced in INR are used. Unmatched or "
                    + "review-pending listings are never used, so variants are never mixed.",
            "Prices are each listing's latest observed price; an IN_STOCK seller is assumed to have the requested quantity.",
            "Item shipping is per unit as reported by the source. Delivery and order fees are per store order.",
            "A store's minimum order value is checked against the item subtotal before discounts.",
            "At most one coupon per order: the best eligible one. Coupons apply to the item subtotal only; "
                    + "one limited to certain products counts only those.",
            "Excluded costs: optional services (express delivery, gift wrap, extended warranty), payment-method "
                    + "offers, cashback and taxes not included in the listed price.");

    private static final Logger log = LoggerFactory.getLogger(OptimizationService.class);

    private final ShoppingListService lists;
    private final ListingRepository listings;
    private final StoreCostRuleRepository costRules;
    private final StoreCouponRepository coupons;
    private final OptimizationRunRepository runs;
    private final FreshnessPolicy freshness;
    private final CurrentUser currentUser;
    private final AccountService accounts;
    private final OptimizationProperties properties;
    private final ObjectMapper json;
    private final MeterRegistry meters;
    private final Clock clock;
    private final ShoppingOptimizer optimizer = new ShoppingOptimizer();

    public OptimizationService(ShoppingListService lists, ListingRepository listings, StoreCostRuleRepository costRules,
                               StoreCouponRepository coupons, OptimizationRunRepository runs, FreshnessPolicy freshness,
                               CurrentUser currentUser, AccountService accounts, OptimizationProperties properties, ObjectMapper json,
                               MeterRegistry meters, Clock clock) {
        this.lists = lists;
        this.listings = listings;
        this.costRules = costRules;
        this.coupons = coupons;
        this.runs = runs;
        this.freshness = freshness;
        this.currentUser = currentUser;
        this.accounts = accounts;
        this.properties = properties;
        this.json = json;
        this.meters = meters;
        this.clock = clock;
    }

    @Transactional
    public OptimizationRunDto optimize(long listId, Integer maxStores, Boolean excludeStale) {
        long started = System.nanoTime();
        ShoppingList list = lists.requireOwned(listId);
        if (list.getItems().isEmpty()) {
            throw new ConflictException("Shopping list " + listId + " has no items to optimize");
        }
        // The request wins, then what the user saved, then the application's defaults.
        Optional<UserPreferences> saved = accounts.findPreferences(list.getUserId());
        OptimizationConstraints constraints = new OptimizationConstraints(
                maxStores != null ? maxStores
                        : saved.map(UserPreferences::getMaxStores).orElse(properties.defaultMaxStores()),
                excludeStale != null ? excludeStale : saved.map(UserPreferences::isExcludeStale).orElse(false),
                properties.maxCombinations());
        Computed computed = compute(list.getItems().stream().map(i -> toDemand(i.getProduct(), i.getQuantity())).toList(),
                constraints);
        OptimizationOutcome outcome = computed.outcome();
        OptimizationRunDto result = computed.dto();
        String status = result.status();

        Plan best = outcome.recommendedPlan();
        OptimizationRun run = new OptimizationRun(list.getUserId(), list.getId(), ShoppingOptimizer.ALGORITHM_VERSION,
                status, best == null ? null : best.total(), CURRENCY,
                outcome.recommended() == null ? null : outcome.recommended().name(), result.durationMs(), result.createdAt());
        if (best != null) {
            for (OrderCost order : best.orders()) {
                for (Line line : order.lines()) {
                    run.addResult(order.storeId(), line.offer().listingId(), line.demand().quantity(),
                            line.subtotal().add(line.shipping()),
                            line.demand().productName() + " x" + line.demand().quantity() + " from " + order.storeName()
                                    + " at " + line.offer().unitPrice() + " + " + line.offer().unitShipping()
                                    + " shipping each");
                }
            }
        }
        runs.save(run);
        OptimizationRunDto dto = result.of(run.getId(), list.getId(), list.getName());
        run.setResultJson(write(dto));

        Timer.builder("nexora.optimization.duration")
                .description("Time to load data and compute an optimization run")
                .tag("status", status)
                .register(meters)
                .record(System.nanoTime() - started, TimeUnit.NANOSECONDS);
        log.atInfo()
                .addKeyValue("runId", run.getId())
                .addKeyValue("listId", listId)
                .addKeyValue("status", status)
                .addKeyValue("recommended", outcome.recommended())
                .addKeyValue("items", list.getItems().size())
                .addKeyValue("offers", outcome.offersConsidered())
                .addKeyValue("combinations", outcome.combinationsEvaluated())
                .addKeyValue("durationMs", dto.durationMs())
                .log("Optimization run {} for list {} finished: {} {} ({} assignments, {} ms)", run.getId(), listId, status,
                        outcome.recommended(), outcome.combinationsEvaluated(), dto.durationMs());
        return dto;
    }

    /** The same calculation for products that are not on anybody's list. Nothing is stored, so the result has no ids. */
    @Transactional(readOnly = true)
    public OptimizationRunDto compare(Map<CanonicalProduct, Integer> quantities) {
        return compute(quantities.entrySet().stream().map(e -> toDemand(e.getKey(), e.getValue())).toList(),
                new OptimizationConstraints(properties.defaultMaxStores(), false, properties.maxCombinations())).dto();
    }

    @Transactional(readOnly = true)
    public OptimizationRunDto getRun(long runId) {
        OptimizationRun run = runs.findByIdAndUserId(runId, currentUser.requireId())
                .orElseThrow(() -> new ResourceNotFoundException("Optimization run", runId));
        try {
            return json.readValue(run.getResultJson(), OptimizationRunDto.class);
        } catch (JacksonException e) {
            throw new IllegalStateException("Stored optimization run " + runId + " cannot be read", e);
        }
    }

    private record Computed(OptimizationOutcome outcome, OptimizationRunDto dto) {
    }

    private Computed compute(List<Demand> demands, OptimizationConstraints constraints) {
        long started = System.nanoTime();
        Instant now = clock.instant();
        List<Long> productIds = demands.stream().map(Demand::productId).toList();
        List<Offer> offers = new ArrayList<>();
        int outOfStock = 0;
        int otherCurrency = 0;
        for (Listing l : listings.findMatchedByProductIdIn(productIds)) {
            if (l.getAvailability() != Availability.IN_STOCK) {
                outOfStock++;
            } else if (!CURRENCY.equals(l.getCurrency())) {
                otherCurrency++;
            } else {
                offers.add(new Offer(l.getId(), l.getStore().getId(), l.getStore().getName(),
                        l.getCanonicalProduct().getId(), l.getTitle(), l.getCurrentPrice(), l.getShippingCost(),
                        freshness.classify(l.getLastObservedAt()), l.getLastObservedAt(),
                        l.getStore().getSource().isSynthetic()));
            }
        }
        Map<Long, StoreTerms> terms = loadTerms(offers);

        OptimizationOutcome outcome = optimizer.optimize(demands, offers, terms, constraints, now);
        int durationMs = (int) TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - started);
        String status = outcome.feasible() ? "COMPLETED" : "INFEASIBLE";
        StatsDto stats = new StatsDto(outcome.offersConsidered(), outOfStock, otherCurrency, outcome.staleOffersExcluded(),
                outcome.combinationsEvaluated());
        return new Computed(outcome, toDto(outcome, constraints, status, durationMs, now, stats));
    }

    private Map<Long, StoreTerms> loadTerms(List<Offer> offers) {
        Map<Long, String> storeNames = offers.stream()
                .collect(Collectors.toMap(Offer::storeId, Offer::storeName, (a, b) -> a));
        Set<Long> storeIds = storeNames.keySet();
        if (storeIds.isEmpty()) {
            return Map.of();
        }
        Map<Long, List<Coupon>> couponsByStore = new HashMap<>();
        for (StoreCoupon c : coupons.findByStoreIdInOrderByStoreIdAscCodeAsc(storeIds)) {
            if (CURRENCY.equals(c.getCurrency())) {
                couponsByStore.computeIfAbsent(c.getStoreId(), k -> new ArrayList<>()).add(new Coupon(c.getCode(),
                        c.getDiscountType(), c.getDiscountValue(), c.getMaxDiscount(), c.getMinSubtotal(),
                        c.getValidFrom(), c.getValidTo(), c.isActive(), c.getProductIds()));
            }
        }
        Map<Long, StoreTerms> terms = new HashMap<>();
        for (StoreCostRule r : costRules.findByStoreIdIn(storeIds)) {
            if (CURRENCY.equals(r.getCurrency())) {
                terms.put(r.getStoreId(), new StoreTerms(r.getStoreId(), storeNames.get(r.getStoreId()),
                        r.getDeliveryFee(), r.getFreeDeliveryThreshold(), r.getOrderFee(), r.getMinOrderValue(),
                        couponsByStore.getOrDefault(r.getStoreId(), List.of()), true));
            }
        }
        return terms;
    }

    private static Demand toDemand(CanonicalProduct p, int quantity) {
        String attributes = PackSize.describe(p.getAttributes().stream()
                .collect(Collectors.toMap(ProductAttribute::getAttributeKey, ProductAttribute::getNormalizedValue)));
        String name = p.getBrand() + " " + p.getModel() + (attributes.isEmpty() ? "" : " (" + attributes + ")");
        return new Demand(p.getId(), name, quantity);
    }

    private static OptimizationRunDto toDto(OptimizationOutcome o, OptimizationConstraints c, String status,
                                            int durationMs, Instant now, StatsDto stats) {
        Plan best = o.recommendedPlan();
        return new OptimizationRunDto(null, null, null, status, ShoppingOptimizer.ALGORITHM_VERSION,
                now, durationMs, CURRENCY, o.recommended() == null ? null : o.recommended().name(),
                best == null ? null : best.total(), o.summary(), o.warnings(), ASSUMPTIONS,
                new ConstraintsDto(c.maxStores(), c.excludeStale(), c.maxCombinations()),
                toDto(o.baseline()), toDto(o.singleStore()), toDto(o.multiStore()), o.storeCandidates(),
                o.unavailableItems(), stats);
    }

    private static PlanDto toDto(Plan plan) {
        List<OrderDto> orders = plan.orders().stream().map(order -> new OrderDto(order.storeId(), order.storeName(),
                order.lines().stream().map(l -> new LineDto(l.demand().productId(), l.demand().productName(),
                        l.demand().quantity(), l.offer().listingId(), l.offer().title(), l.offer().unitPrice(),
                        l.offer().unitShipping(), l.subtotal().add(l.shipping()), l.offer().freshness(),
                        l.offer().observedAt(), l.offer().synthetic())).toList(),
                order.itemSubtotal(), order.itemShipping(), order.deliveryFee(), order.orderFee(), order.discount(),
                order.couponCode(), order.total(), order.meetsMinimum(), order.notes())).toList();
        return new PlanDto(plan.type().name(), plan.status().name(), plan.total(), plan.storeCount(), orders,
                plan.explanation());
    }

    private String write(OptimizationRunDto dto) {
        try {
            return json.writeValueAsString(dto);
        } catch (JacksonException e) {
            throw new IllegalStateException("Cannot serialize optimization run", e);
        }
    }
}
