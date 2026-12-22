package com.nexora.alerts.service;

import com.nexora.alerts.domain.AlertCondition;
import com.nexora.alerts.domain.PriceAlert;
import com.nexora.alerts.domain.PriceAlertRepository;
import com.nexora.alerts.domain.PriceAlertRepository.BestOffer;
import com.nexora.catalog.domain.CanonicalProduct;
import com.nexora.catalog.domain.CanonicalProductRepository;
import com.nexora.catalog.domain.ProductAttribute;
import com.nexora.catalog.service.PackSize;
import com.nexora.common.api.ConflictException;
import com.nexora.common.api.InvalidRequestException;
import com.nexora.common.api.PageResponse;
import com.nexora.common.api.ResourceNotFoundException;
import com.nexora.identity.service.CurrentUser;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** The logged-in user's alerts and notifications. Another user's alert is a 404. */
@Service
public class AlertService {

    public record AlertDto(Long id, Long productId, String productTitle, String conditionType, BigDecimal threshold,
                           BigDecimal baselinePrice, BigDecimal targetPrice, String currency, boolean active,
                           boolean triggered, Instant createdAt) {
    }

    /** price is the observed price that met the condition; it may have changed since. */
    public record DeliveryDto(Long id, Long alertId, Long productId, String productTitle, BigDecimal price,
                              BigDecimal targetPrice, String currency, Long listingId, String storeName,
                              Instant observedAt, Instant deliveredAt, boolean read) {
    }

    private static final String CURRENCY = "INR"; // the only currency the import accepts
    private static final BigDecimal HUNDRED = BigDecimal.valueOf(100);

    private final PriceAlertRepository alerts;
    private final CanonicalProductRepository products;
    private final AlertEvaluator evaluator;
    private final CurrentUser currentUser;
    private final AlertProperties properties;
    private final JdbcTemplate jdbc;
    private final Clock clock;

    public AlertService(PriceAlertRepository alerts, CanonicalProductRepository products, AlertEvaluator evaluator,
                        CurrentUser currentUser, AlertProperties properties, JdbcTemplate jdbc, Clock clock) {
        this.alerts = alerts;
        this.products = products;
        this.evaluator = evaluator;
        this.currentUser = currentUser;
        this.properties = properties;
        this.jdbc = jdbc;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public List<AlertDto> list() {
        return alerts.findByUserIdOrderByIdDesc(currentUser.requireId()).stream().map(AlertService::toDto).toList();
    }

    /** If the condition is already true, the notification is delivered right away. */
    @Transactional
    public AlertDto create(long productId, AlertCondition condition, BigDecimal threshold) {
        long userId = currentUser.requireId();
        checkThreshold(condition, threshold);
        CanonicalProduct product = products.findById(productId)
                .orElseThrow(() -> new ResourceNotFoundException("Product", productId));
        alerts.lockProduct(productId);
        if (alerts.countByUserId(userId) >= properties.maxAlertsPerUser()) {
            throw new ConflictException("A user can have at most " + properties.maxAlertsPerUser() + " alerts");
        }
        if (alerts.existsByUserIdAndProductIdAndConditionType(userId, productId, condition)) {
            throw duplicate();
        }
        BigDecimal baseline = condition == AlertCondition.PRICE_BELOW ? null
                : evaluator.bestOffer(productId, CURRENCY).map(BestOffer::getPrice)
                        .orElseThrow(() -> new ConflictException("Product " + productId + " has no current in-stock price "
                                + "to measure a drop from; set a target price instead"));
        PriceAlert alert;
        try {
            alert = alerts.saveAndFlush(
                    new PriceAlert(userId, product, condition, threshold, baseline, CURRENCY, clock.instant()));
        } catch (DataIntegrityViolationException e) {
            throw duplicate(); // two identical requests raced; the unique constraint decided
        }
        evaluator.evaluate(alert);
        return toDto(alert);
    }

    @Transactional
    public AlertDto update(long alertId, BigDecimal threshold, Boolean active) {
        PriceAlert alert = requireOwned(alertId);
        if (threshold != null) {
            checkThreshold(alert.getConditionType(), threshold);
            alert.changeThreshold(threshold);
        }
        if (active != null) {
            alert.setActive(active);
        }
        evaluator.evaluate(alert);
        return toDto(alert);
    }

    @Transactional
    public void delete(long alertId) {
        alerts.delete(requireOwned(alertId));
    }

    @Transactional(readOnly = true)
    public PageResponse<DeliveryDto> deliveries(int page, int size) {
        long userId = currentUser.requireId();
        long total = jdbc.queryForObject("select count(*) from alert_deliveries d join price_alerts a on a.id = d.alert_id"
                + " where a.user_id = ?", Long.class, userId);
        Map<Long, String> titles = new HashMap<>();
        List<DeliveryDto> rows = jdbc.query("""
                select d.id, d.alert_id, p.id as product_id, o.price, d.target_price, o.currency,
                       l.id as listing_id, s.name as store_name, o.observed_at, d.delivered_at, d.status
                from alert_deliveries d
                join price_alerts a on a.id = d.alert_id
                join canonical_products p on p.id = a.canonical_product_id
                join price_observations o on o.id = d.observation_id
                join listings l on l.id = o.listing_id
                join stores s on s.id = l.store_id
                where a.user_id = ?
                order by d.id desc
                limit ? offset ?
                """, (rs, i) -> new DeliveryDto(rs.getLong("id"), rs.getLong("alert_id"), rs.getLong("product_id"),
                titles.computeIfAbsent(rs.getLong("product_id"), id -> title(products.findById(id).orElseThrow())),
                rs.getBigDecimal("price"), rs.getBigDecimal("target_price"),
                rs.getString("currency"), rs.getLong("listing_id"), rs.getString("store_name"),
                rs.getTimestamp("observed_at").toInstant(), rs.getTimestamp("delivered_at").toInstant(),
                "READ".equals(rs.getString("status"))), userId, size, (long) page * size);
        return new PageResponse<>(rows, page, size, total, (int) Math.ceil((double) total / size));
    }

    @Transactional(readOnly = true)
    public long unreadCount() {
        return jdbc.queryForObject("select count(*) from alert_deliveries d join price_alerts a on a.id = d.alert_id"
                + " where a.user_id = ? and d.status = 'UNREAD'", Long.class, currentUser.requireId());
    }

    /** Only up to the newest one the user has seen, so a notification that arrives meanwhile stays unread. */
    @Transactional
    public void markRead(long upToId) {
        jdbc.update("update alert_deliveries d set status = 'READ' from price_alerts a"
                + " where a.id = d.alert_id and a.user_id = ? and d.id <= ? and d.status = 'UNREAD'",
                currentUser.requireId(), upToId);
    }

    /** Locks the product before loading the alert, so the alert's state is the one an import just left. */
    private PriceAlert requireOwned(long alertId) {
        long userId = currentUser.requireId();
        alerts.findProductId(alertId, userId).ifPresent(alerts::lockProduct);
        return alerts.findByIdAndUserId(alertId, userId)
                .orElseThrow(() -> new ResourceNotFoundException("Price alert", alertId));
    }

    private static void checkThreshold(AlertCondition condition, BigDecimal threshold) {
        if (condition == AlertCondition.PERCENT_DROP && threshold.compareTo(HUNDRED) >= 0) {
            throw new InvalidRequestException("threshold must be below 100 percent for PERCENT_DROP");
        }
    }

    private static ConflictException duplicate() {
        return new ConflictException("You already have this kind of alert for this product; change its threshold instead");
    }

    /** Brand, model and size or colour, because sizes of one model are different products. */
    private static String title(CanonicalProduct p) {
        String variant = PackSize.describe(p.getAttributes().stream()
                .collect(Collectors.toMap(ProductAttribute::getAttributeKey, ProductAttribute::getNormalizedValue)));
        return p.getBrand() + " " + p.getModel() + (variant.isEmpty() ? "" : ", " + variant);
    }

    private static AlertDto toDto(PriceAlert a) {
        return new AlertDto(a.getId(), a.getProduct().getId(), title(a.getProduct()),
                a.getConditionType().name(), a.getThreshold(), a.getBaselinePrice(), a.targetPrice(), a.getCurrency(),
                a.isActive(), a.isTriggered(), a.getCreatedAt());
    }
}
