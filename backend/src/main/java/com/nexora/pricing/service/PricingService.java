package com.nexora.pricing.service;

import com.nexora.catalog.domain.CanonicalProductRepository;
import com.nexora.common.api.InvalidRequestException;
import com.nexora.common.api.PageResponse;
import com.nexora.common.api.ResourceNotFoundException;
import com.nexora.pricing.domain.Listing;
import com.nexora.pricing.domain.ListingRepository;
import com.nexora.pricing.domain.PriceObservationRepository;
import com.nexora.source.domain.Store;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Read side of pricing: listing search, listing detail and bounded price history. */
@Service
@Transactional(readOnly = true)
public class PricingService {

    public static final Duration DEFAULT_HISTORY_WINDOW = Duration.ofDays(90);
    public static final Duration MAX_HISTORY_WINDOW = Duration.ofDays(366);
    /** A chart never needs more points than this; ask for a narrower window instead. */
    public static final int MAX_HISTORY_POINTS = 1000;

    public enum ListingSort {
        PRICE_ASC(Sort.by(Sort.Direction.ASC, "currentPrice", "id")),
        PRICE_DESC(Sort.by(Sort.Direction.DESC, "currentPrice").and(Sort.by("id"))),
        OBSERVED_DESC(Sort.by(Sort.Direction.DESC, "lastObservedAt").and(Sort.by("id"))),
        TITLE_ASC(Sort.by("title", "id"));

        final Sort sort;

        ListingSort(Sort sort) {
            this.sort = sort;
        }
    }

    public record ListingRowDto(
            Long id, String title, String brand, String model, Map<String, String> attributes,
            Long storeId, String storeName, String storeRegion, String sourceName, boolean synthetic,
            Long productId, String matchStatus, String availability, BigDecimal price, BigDecimal shippingCost,
            String currency, String url, Instant lastObservedAt, Freshness freshness) {
    }

    public record PriceHistoryDto(
            ListingRowDto listing, Instant from, Instant to,
            List<PriceHistorySummary.Point> points, PriceHistorySummary summary) {
    }

    public record SellerHistoryDto(ListingRowDto listing, List<PriceHistorySummary.Point> points, PriceHistorySummary summary) {
    }

    public record ProductPriceHistoryDto(Long productId, Instant from, Instant to, List<SellerHistoryDto> sellers) {
    }

    private final CanonicalProductRepository products;
    private final ListingRepository listings;
    private final PriceObservationRepository observations;
    private final FreshnessPolicy freshness;
    private final Clock clock;

    public PricingService(CanonicalProductRepository products, ListingRepository listings, PriceObservationRepository observations,
                          FreshnessPolicy freshness, Clock clock) {
        this.products = products;
        this.listings = listings;
        this.observations = observations;
        this.freshness = freshness;
        this.clock = clock;
    }

    public PageResponse<ListingRowDto> searchListings(ListingSearchCriteria c, ListingSort sort, int page, int size) {
        if (c.minPrice() != null && c.maxPrice() != null && c.minPrice().compareTo(c.maxPrice()) > 0) {
            throw new InvalidRequestException("minPrice must not be greater than maxPrice");
        }
        Specification<Listing> spec = Specification.unrestricted();
        if (c.query() != null && !c.query().isBlank()) {
            spec = spec.and(ListingSpecifications.titleContains(c.query()));
        }
        if (c.storeId() != null) {
            spec = spec.and(ListingSpecifications.storeIs(c.storeId()));
        }
        if (c.productId() != null) {
            spec = spec.and(ListingSpecifications.productIs(c.productId()));
        }
        if (c.matchStatus() != null) {
            spec = spec.and(ListingSpecifications.matchStatusIs(c.matchStatus()));
        }
        if (c.availability() != null) {
            spec = spec.and(ListingSpecifications.availabilityIs(c.availability()));
        } else {
            spec = spec.and(ListingSpecifications.notDiscontinued()); // shown only when asked for
        }
        if (c.freshness() != null) {
            spec = spec.and(switch (c.freshness()) {
                case FRESH -> ListingSpecifications.observedBetween(freshness.freshCutoff(), null);
                case AGING -> ListingSpecifications.observedBetween(freshness.staleCutoff(), freshness.freshCutoff());
                case STALE -> ListingSpecifications.observedBetween(null, freshness.staleCutoff());
            });
        }
        if (c.minPrice() != null) {
            spec = spec.and(ListingSpecifications.priceAtLeast(c.minPrice()));
        }
        if (c.maxPrice() != null) {
            spec = spec.and(ListingSpecifications.priceAtMost(c.maxPrice()));
        }
        return PageResponse.from(listings.findAll(spec, PageRequest.of(page, size, sort.sort)), this::toRow);
    }

    public ListingRowDto getListing(Long listingId) {
        return toRow(load(listingId));
    }

    /** Observations in [from, to], oldest first. Defaults to the last 90 days. */
    public PriceHistoryDto priceHistory(Long listingId, Instant from, Instant to) {
        Listing listing = load(listingId);
        Window window = window(from, to);
        List<PriceHistorySummary.Point> points = points(List.of(listingId), window).getOrDefault(listingId, List.of());
        return new PriceHistoryDto(toRow(listing), window.from(), window.to(), points, PriceHistorySummary.of(points));
    }

    /**
     * The same for every matched offer of a product, cheapest offer first. Sellers stay separate: a combined "lowest
     * price" line would jump whenever only the dearer seller was observed on a day.
     */
    public ProductPriceHistoryDto productPriceHistory(Long productId, Instant from, Instant to) {
        if (!products.existsById(productId)) {
            throw new ResourceNotFoundException("Product", productId);
        }
        Window window = window(from, to);
        List<Listing> offers = listings.findMatchedByProductId(productId);
        Map<Long, List<PriceHistorySummary.Point>> points = points(offers.stream().map(Listing::getId).toList(), window);
        return new ProductPriceHistoryDto(productId, window.from(), window.to(), offers.stream().map(offer -> {
            List<PriceHistorySummary.Point> series = points.getOrDefault(offer.getId(), List.of());
            return new SellerHistoryDto(toRow(offer), series, PriceHistorySummary.of(series));
        }).toList());
    }

    private record Window(Instant from, Instant to) {
    }

    private Window window(Instant from, Instant to) {
        Instant end = to != null ? to : clock.instant();
        Instant start = from != null ? from : end.minus(DEFAULT_HISTORY_WINDOW);
        if (!start.isBefore(end)) {
            throw new InvalidRequestException("from must be before to");
        }
        if (Duration.between(start, end).compareTo(MAX_HISTORY_WINDOW) > 0) {
            throw new InvalidRequestException("the window may span at most " + MAX_HISTORY_WINDOW.toDays() + " days");
        }
        return new Window(start, end);
    }

    /** Per listing, oldest first. Counted before loading, so a wide window cannot fill the memory. */
    private Map<Long, List<PriceHistorySummary.Point>> points(List<Long> listingIds, Window window) {
        if (listingIds.isEmpty()) {
            return Map.of();
        }
        long count = observations.countByListingIdInAndObservedAtBetween(listingIds, window.from(), window.to());
        if (count > MAX_HISTORY_POINTS) {
            throw new InvalidRequestException("window holds " + count + " observations; the limit is "
                    + MAX_HISTORY_POINTS + ", narrow from/to");
        }
        return observations
                .findByListingIdInAndObservedAtBetweenOrderByObservedAtAsc(listingIds, window.from(), window.to()).stream()
                .collect(Collectors.groupingBy(o -> o.getListing().getId(),
                        Collectors.mapping(o -> new PriceHistorySummary.Point(o.getObservedAt(), o.getPrice()),
                                Collectors.toList())));
    }

    private Listing load(Long listingId) {
        return listings.findWithStoreById(listingId)
                .orElseThrow(() -> new ResourceNotFoundException("Listing", listingId));
    }

    private ListingRowDto toRow(Listing l) {
        Store s = l.getStore();
        return new ListingRowDto(l.getId(), l.getTitle(), l.getBrand(), l.getModel(), l.getIdentityAttributes(),
                s.getId(), s.getName(), s.getRegion(), s.getSource().getName(), s.getSource().isSynthetic(),
                l.getCanonicalProduct() == null ? null : l.getCanonicalProduct().getId(),
                l.getMatchStatus().name(), l.getAvailability().name(), l.getCurrentPrice(), l.getShippingCost(),
                l.getCurrency(), l.getUrl(), l.getLastObservedAt(), freshness.classify(l.getLastObservedAt()));
    }
}
