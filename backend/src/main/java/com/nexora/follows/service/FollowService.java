package com.nexora.follows.service;

import com.nexora.catalog.domain.CanonicalProductRepository;
import com.nexora.common.api.ConflictException;
import com.nexora.common.api.ResourceNotFoundException;
import com.nexora.identity.service.CurrentUser;
import java.math.BigDecimal;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** The logged-in user's followed products. Following only bookmarks a product; notifications need a price alert. */
@Service
public class FollowService {

    /** lowestPrice is the cheapest matched in-stock offer, as in the catalog; null when there is none. */
    public record FollowedProductDto(Long productId, String brand, String model, String title, String status,
                                     long inStockOfferCount, BigDecimal lowestPrice, String currency,
                                     long activeAlerts, Instant followedAt, String imageKey) {
    }

    private static final String LIST = """
            select p.id, p.brand, p.model, p.normalized_title, p.status, p.image_key, f.created_at,
                   coalesce(o.offers, 0) as offers, o.lowest, o.currency,
                   (select count(*) from price_alerts a
                    where a.user_id = f.user_id and a.canonical_product_id = p.id and a.active) as alerts
            from product_follows f
            join canonical_products p on p.id = f.canonical_product_id
            left join lateral (
                select count(*) as offers, min(l.current_price) as lowest, max(l.currency) as currency
                from listings l
                where l.canonical_product_id = p.id and l.match_status = 'MATCHED' and l.availability = 'IN_STOCK'
            ) o on true
            where f.user_id = ?
            order by f.created_at desc, p.id desc
            """;

    private final JdbcTemplate jdbc;
    private final CanonicalProductRepository products;
    private final CurrentUser currentUser;
    private final FollowProperties properties;
    private final Clock clock;

    public FollowService(JdbcTemplate jdbc, CanonicalProductRepository products, CurrentUser currentUser,
                         FollowProperties properties, Clock clock) {
        this.jdbc = jdbc;
        this.products = products;
        this.currentUser = currentUser;
        this.properties = properties;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public List<FollowedProductDto> list() {
        return jdbc.query(LIST, (rs, i) -> new FollowedProductDto(rs.getLong("id"), rs.getString("brand"),
                rs.getString("model"), rs.getString("normalized_title"), rs.getString("status"), rs.getLong("offers"),
                rs.getBigDecimal("lowest"), rs.getString("currency"), rs.getLong("alerts"),
                rs.getTimestamp("created_at").toInstant(), rs.getString("image_key")), currentUser.requireId());
    }

    /** Following again changes nothing, also at the limit. */
    @Transactional
    public void follow(long productId) {
        long userId = currentUser.requireId();
        if (!products.existsById(productId)) {
            throw new ResourceNotFoundException("Product", productId);
        }
        // Two requests of one user take turns, so together they cannot pass the limit.
        jdbc.queryForObject("select id from users where id = ? for no key update", Long.class, userId);
        int added = jdbc.update("insert into product_follows (user_id, canonical_product_id, created_at) values (?, ?, ?)"
                + " on conflict do nothing", userId, productId, Timestamp.from(clock.instant()));
        long total = jdbc.queryForObject("select count(*) from product_follows where user_id = ?", Long.class, userId);
        if (added > 0 && total > properties.maxPerUser()) {
            throw new ConflictException("A user can follow at most " + properties.maxPerUser() + " products"); // rolls back
        }
    }

    @Transactional
    public void unfollow(long productId) {
        jdbc.update("delete from product_follows where user_id = ? and canonical_product_id = ?",
                currentUser.requireId(), productId);
    }
}
