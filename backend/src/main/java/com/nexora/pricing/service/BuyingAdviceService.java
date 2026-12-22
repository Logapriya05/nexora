package com.nexora.pricing.service;

import com.nexora.catalog.domain.CanonicalProductRepository;
import com.nexora.common.api.ResourceNotFoundException;
import com.nexora.pricing.domain.Availability;
import com.nexora.pricing.domain.Listing;
import com.nexora.pricing.domain.ListingRepository;
import com.nexora.pricing.service.DailyLowestPrices.StorePrice;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Compares a product's lowest price now with its lowest price on each of the days before (DECISIONS.md D39). */
@Service
public class BuyingAdviceService {

    public static final int WINDOW_DAYS = 60;
    /** Prices are in rupees, so a day is a day in India. */
    static final ZoneId ZONE = ZoneId.of("Asia/Kolkata");

    /** One row per store and day, however often a source reports. Served by the unique (listing_id, observed_at) index. */
    private static final String LAST_PRICE_OF_EACH_DAY = """
            select distinct on (listing_id, day) listing_id, (observed_at at time zone ?)::date as day, price
            from price_observations
            where listing_id = any (?) and observed_at >= ? and observed_at < ?
            order by listing_id, day, observed_at desc
            """;

    private final CanonicalProductRepository products;
    private final ListingRepository listings;
    private final JdbcTemplate jdbc;
    private final FreshnessPolicy freshness;
    private final PricingProperties properties;
    private final Clock clock;

    public BuyingAdviceService(CanonicalProductRepository products, ListingRepository listings, JdbcTemplate jdbc,
                               FreshnessPolicy freshness, PricingProperties properties, Clock clock) {
        this.products = products;
        this.listings = listings;
        this.jdbc = jdbc;
        this.freshness = freshness;
        this.properties = properties;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public BuyingAdvice advise(Long productId) {
        if (!products.existsById(productId)) {
            throw new ResourceNotFoundException("Product", productId);
        }
        // The past is looked up for the same stores: a cheap store that is sold out would make today look dear.
        List<Listing> offers = listings.findMatchedByProductId(productId).stream()
                .filter(l -> l.getAvailability() == Availability.IN_STOCK
                        && freshness.classify(l.getLastObservedAt()) != Freshness.STALE)
                .toList();
        if (offers.isEmpty()) {
            return BuyingAdvice.withoutPrice();
        }
        LocalDate today = LocalDate.ofInstant(clock.instant(), ZONE);
        LocalDate from = today.minusDays(WINDOW_DAYS);
        int carryDays = (int) properties.staleAfter().toDays();
        List<StorePrice> past = pricesPerDay(offers, from.minusDays(carryDays), today);
        return BuyingAdvice.of(offers.get(0).getCurrentPrice(), DailyLowestPrices.of(past, from, carryDays)); // cheapest first
    }

    private List<StorePrice> pricesPerDay(List<Listing> offers, LocalDate from, LocalDate before) {
        Long[] ids = offers.stream().map(Listing::getId).toArray(Long[]::new);
        return jdbc.query(connection -> {
            var statement = connection.prepareStatement(LAST_PRICE_OF_EACH_DAY);
            statement.setString(1, ZONE.getId());
            statement.setArray(2, connection.createArrayOf("bigint", ids));
            statement.setTimestamp(3, Timestamp.from(from.atStartOfDay(ZONE).toInstant()));
            statement.setTimestamp(4, Timestamp.from(before.atStartOfDay(ZONE).toInstant()));
            return statement;
        }, (rs, i) -> new StorePrice(rs.getLong("listing_id"), rs.getObject("day", LocalDate.class), rs.getBigDecimal("price")));
    }
}
