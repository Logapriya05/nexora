package com.nexora.showcase;

import com.nexora.normalization.ProductNormalizer;
import com.nexora.showcase.ShowcaseCatalog.Product;
import java.math.BigDecimal;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/** Writes the simulated catalog and its past prices. Everything can run again without changing what is there. */
@Component
@ConditionalOnProperty("nexora.showcase.enabled")
class ShowcaseSetup {

    static final String SOURCE = "Simulated market feed";
    static final String REGION = "Chennai";

    private final JdbcTemplate jdbc;

    ShowcaseSetup(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /** @return the id of the source */
    @Transactional
    public long prepare(ShowcaseCatalog catalog) {
        for (ShowcaseCatalog.Category c : ShowcaseCatalog.CATEGORIES) { // parents come first
            jdbc.update("""
                    insert into categories (name, slug, parent_id)
                    values (?, ?, (select id from categories where slug = ?))
                    on conflict (slug) do nothing
                    """, c.name(), c.slug(), c.parentSlug());
        }
        prepareProducts(catalog.products());

        int created = jdbc.update("""
                insert into sources (name, source_type, status, terms_reference, fetcher)
                values (?, 'MOCK', 'ACTIVE', 'Prices are calculated by this application; not real market data.', ?)
                on conflict (name) do nothing
                """, SOURCE, ShowcaseFetcher.KEY);
        long sourceId = jdbc.queryForObject("select id from sources where name = ?", Long.class, SOURCE);
        if (created == 1) {
            prepareStores(sourceId);
            // The few old prices of the demo sources would otherwise look like current offers next to the daily ones.
            jdbc.update("""
                    update listings l set availability = 'DISCONTINUED'
                    from stores s join sources src on src.id = s.source_id
                    where l.store_id = s.id and src.source_type = 'MOCK' and src.id <> ?
                    """, sourceId);
        }
        return sourceId;
    }

    private void prepareProducts(List<Product> products) {
        Map<String, Long> known = new HashMap<>();
        jdbc.query("select id, normalized_title from canonical_products",
                rs -> { known.putIfAbsent(String.join(" ", ProductNormalizer.titleTokens(rs.getString("normalized_title"))),
                        rs.getLong("id")); });
        Map<String, Long> categories = new HashMap<>();
        jdbc.query("select id, slug from categories", rs -> { categories.put(rs.getString("slug"), rs.getLong("id")); });
        for (Product p : products) {
            Long id = known.get(p.normalizedTitle());
            if (id != null) {
                jdbc.update("update canonical_products set image_key = ? where id = ? and image_key is distinct from ?",
                        p.image(), id, p.image());
                addAttributes(id, p); // a newer version may read more from the same title
                continue;
            }
            long newId = jdbc.queryForObject("""
                    insert into canonical_products (category_id, brand, model, normalized_title, image_key)
                    values (?, ?, ?, ?, ?) returning id
                    """, Long.class, categories.get(p.category()), p.brand(), p.model(), p.normalizedTitle(), p.image());
            addAttributes(newId, p);
        }
    }

    private void addAttributes(long productId, Product p) {
        p.attributes().forEach((key, value) -> jdbc.update("insert into product_attributes "
                + "(canonical_product_id, attribute_key, normalized_value) values (?, ?, ?) on conflict do nothing",
                productId, key, value));
    }

    private void prepareStores(long sourceId) {
        for (ShowcaseCatalog.Store s : ShowcaseCatalog.STORES) {
            long storeId = jdbc.queryForObject("insert into stores (source_id, name, region) values (?, ?, ?) returning id",
                    Long.class, sourceId, s.name(), REGION);
            jdbc.update("""
                    insert into store_cost_rules (store_id, currency, delivery_fee, free_delivery_threshold, order_fee)
                    values (?, 'INR', ?, ?, ?)
                    """, storeId, money(s.deliveryFee()), money(s.freeDeliveryFrom()), money(s.orderFee()));
            for (ShowcaseCatalog.Coupon c : ShowcaseCatalog.COUPONS) {
                if (c.store().equals(s.name())) {
                    jdbc.update("""
                            insert into store_coupons (store_id, code, discount_type, discount_value, max_discount,
                                                       min_subtotal, currency, valid_from, valid_to)
                            values (?, ?, ?, ?, ?, ?, 'INR', '2026-12-01T00:00:00Z', '2036-12-01T00:00:00Z')
                            """, storeId, c.code(), c.type(), money(c.value()), money(c.maxDiscount()), money(c.minSubtotal()));
                }
            }
        }
    }

    private static BigDecimal money(String value) {
        return value == null ? null : new BigDecimal(value);
    }

    boolean hasPricesOf(long sourceId, Instant observedAt) {
        return jdbc.queryForObject("""
                select exists (select 1 from source_products where source_id = ? and last_seen_at >= ?)
                """, Boolean.class, sourceId, Timestamp.from(observedAt));
    }

    boolean triedSince(long sourceId, Instant time) {
        return jdbc.queryForObject("select exists (select 1 from ingestion_jobs where source_id = ? and started_at >= ?)",
                Boolean.class, sourceId, Timestamp.from(time));
    }

    /**
     * Adds the past prices that are missing: all of them at first, later the days the application slept through. They go
     * straight into the history, because an old price must not change the current one or notify anybody.
     *
     * @return the number of prices added
     */
    int fillHistory(long sourceId, ShowcaseCatalog catalog, ShowcaseCalendar calendar, LocalDate today, int days) {
        Map<String, ShowcaseCatalog.Offer> offers = catalog.offersByExternalId();
        List<Long> listingIds = new ArrayList<>();
        List<ShowcaseCatalog.Offer> listed = new ArrayList<>();
        jdbc.query("""
                select l.id, sp.external_product_id from listings l join source_products sp on sp.id = l.source_product_id
                where sp.source_id = ? order by l.id
                """, rs -> {
            ShowcaseCatalog.Offer offer = offers.get(rs.getString("external_product_id"));
            if (offer != null) {
                listingIds.add(rs.getLong("id"));
                listed.add(offer);
            }
        }, sourceId);
        Long[] ids = listingIds.toArray(Long[]::new);
        Map<Instant, Long> stored = new HashMap<>();
        jdbc.query(connection -> {
            var statement = connection.prepareStatement("""
                    select observed_at, count(*) as prices from price_observations
                    where listing_id = any (?) and observed_at >= ? group by observed_at
                    """);
            statement.setArray(1, connection.createArrayOf("bigint", ids));
            statement.setTimestamp(2, Timestamp.from(calendar.observedAt(today.minusDays(days))));
            return statement;
        }, rs -> { stored.put(rs.getTimestamp("observed_at").toInstant(), rs.getLong("prices")); });

        int added = 0;
        for (LocalDate day = today.minusDays(days); day.isBefore(today); day = day.plusDays(1)) {
            Instant observedAt = calendar.observedAt(day);
            if (stored.getOrDefault(observedAt, 0L) >= ids.length) {
                continue;
            }
            LocalDate d = day;
            BigDecimal[] prices = listed.stream().map(offer -> ShowcaseMarket.price(offer, d)).toArray(BigDecimal[]::new);
            added += jdbc.update(connection -> {
                var statement = connection.prepareStatement("""
                        insert into price_observations (listing_id, price, currency, observed_at)
                        select listing_id, price, 'INR', ? from unnest(?, ?) as t (listing_id, price)
                        on conflict do nothing
                        """);
                statement.setTimestamp(1, Timestamp.from(observedAt));
                statement.setArray(2, connection.createArrayOf("bigint", ids));
                statement.setArray(3, connection.createArrayOf("numeric", prices));
                return statement;
            });
        }
        return added;
    }
}
