package com.nexora.storefront.service;

import com.nexora.optimization.service.ExampleComparison;
import com.nexora.optimization.service.ExampleComparison.ExampleDto;
import com.nexora.pricing.service.FreshnessPolicy;
import java.math.BigDecimal;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** The compared example list for the start page; how much is tracked, today's price drops and the categories for the catalog. */
@Service
public class HomeService {

    /** example is null when the catalog lacks the products of the example list. */
    public record HomeDto(StatsDto stats, List<PriceDropDto> priceDrops, List<CategoryCountDto> categories,
                          ExampleDto example) {
    }

    /** lastUpdated is the newest observation of any matched offer; null without offers. */
    public record StatsDto(long products, long stores, long pricePoints, Instant lastUpdated) {
    }

    /** The product's cheapest current offer, compared with what the same seller asked on average in the last 30 days. */
    public record PriceDropDto(Long productId, String brand, String model, String imageKey, String storeName,
                               BigDecimal price, BigDecimal averagePrice, BigDecimal percentBelow, String currency) {
    }

    public record CategoryCountDto(String slug, String name, long products, String imageKey) {
    }

    static final int MAX_DROPS = 8;
    static final int MIN_OBSERVATIONS = 7;
    private static final Duration AVERAGE_OVER = Duration.ofDays(30);

    private static final String STATS = """
            select (select count(*) from canonical_products where status = 'ACTIVE') as products,
                   count(distinct store_id) as stores, max(last_observed_at) as updated,
                   (select count(*) from price_observations) as points
            from listings where match_status = 'MATCHED' and availability <> 'DISCONTINUED'
            """;

    private static final String DROPS = """
            select p.id, p.brand, p.model, p.image_key, s.name as store, b.current_price, b.currency,
                   round(h.average, 2) as average, round(100 * (h.average - b.current_price) / h.average, 1) as percent
            from (select distinct on (canonical_product_id) id, canonical_product_id, store_id, current_price, currency
                  from listings
                  where match_status = 'MATCHED' and availability = 'IN_STOCK' and last_observed_at >= ?
                  order by canonical_product_id, current_price, id) b
            join lateral (select avg(o.price) as average, count(*) as observations
                          from price_observations o where o.listing_id = b.id and o.observed_at >= ?) h on true
            join canonical_products p on p.id = b.canonical_product_id and p.status = 'ACTIVE'
            join stores s on s.id = b.store_id
            where h.observations >= ? and b.current_price < h.average
            order by (h.average - b.current_price) / h.average desc, p.id
            limit ?
            """;

    private static final String CATEGORIES = """
            select c.slug, c.name, count(*) as products, min(p.image_key) as image_key
            from categories c join canonical_products p on p.category_id = c.id and p.status = 'ACTIVE'
            group by c.id order by count(*) desc, c.name
            """;

    private final JdbcTemplate jdbc;
    private final FreshnessPolicy freshness;
    private final Clock clock;
    private final ExampleComparison example;

    public HomeService(JdbcTemplate jdbc, FreshnessPolicy freshness, Clock clock, ExampleComparison example) {
        this.jdbc = jdbc;
        this.freshness = freshness;
        this.clock = clock;
        this.example = example;
    }

    @Transactional(readOnly = true)
    public HomeDto home() {
        StatsDto stats = jdbc.queryForObject(STATS, (rs, i) -> {
            Timestamp updated = rs.getTimestamp("updated");
            return new StatsDto(rs.getLong("products"), rs.getLong("stores"), rs.getLong("points"),
                    updated == null ? null : updated.toInstant());
        });
        List<PriceDropDto> drops = jdbc.query(DROPS, (rs, i) -> new PriceDropDto(rs.getLong("id"), rs.getString("brand"),
                        rs.getString("model"), rs.getString("image_key"), rs.getString("store"),
                        rs.getBigDecimal("current_price"), rs.getBigDecimal("average"), rs.getBigDecimal("percent"),
                        rs.getString("currency")),
                Timestamp.from(freshness.staleCutoff()), Timestamp.from(clock.instant().minus(AVERAGE_OVER)),
                MIN_OBSERVATIONS, MAX_DROPS);
        List<CategoryCountDto> categories = jdbc.query(CATEGORIES, (rs, i) -> new CategoryCountDto(rs.getString("slug"),
                rs.getString("name"), rs.getLong("products"), rs.getString("image_key")));
        return new HomeDto(stats, drops, categories, example.get().orElse(null));
    }
}
