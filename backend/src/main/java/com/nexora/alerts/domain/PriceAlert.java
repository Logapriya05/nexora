package com.nexora.alerts.domain;

import com.nexora.catalog.domain.CanonicalProduct;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;

/**
 * One user's condition on one product. "Triggered" makes it fire once per price drop, not once per import:
 * it is set when the condition is met and cleared when the best price is above the target again.
 */
@Entity
@Table(name = "price_alerts")
public class PriceAlert {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "user_id", nullable = false)
    private Long userId;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "canonical_product_id")
    private CanonicalProduct product;

    @Enumerated(EnumType.STRING)
    @Column(name = "condition_type", nullable = false)
    private AlertCondition conditionType;

    @Column(nullable = false, precision = 12, scale = 2)
    private BigDecimal threshold;

    @Column(name = "baseline_price", precision = 12, scale = 2)
    private BigDecimal baselinePrice;

    @Column(nullable = false, length = 3, columnDefinition = "bpchar(3)")
    private String currency;

    @Column(nullable = false)
    private boolean active = true;

    @Column(nullable = false)
    private boolean triggered;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    protected PriceAlert() {
    }

    public PriceAlert(long userId, CanonicalProduct product, AlertCondition conditionType, BigDecimal threshold,
                      BigDecimal baselinePrice, String currency, Instant createdAt) {
        this.userId = userId;
        this.product = product;
        this.conditionType = conditionType;
        this.threshold = threshold;
        this.baselinePrice = baselinePrice;
        this.currency = currency;
        this.createdAt = createdAt;
    }

    /** The price at or below which this alert fires. A percentage is rounded once, HALF_UP to two decimals. */
    public BigDecimal targetPrice() {
        return switch (conditionType) {
            case PRICE_BELOW -> threshold;
            case PERCENT_DROP -> baselinePrice.multiply(BigDecimal.valueOf(100).subtract(threshold))
                    .divide(BigDecimal.valueOf(100), 2, RoundingMode.HALF_UP);
        };
    }

    /**
     * Takes note of the product's best current price (null: no usable offer).
     *
     * @return true if the condition has just become true, so the user should be told
     */
    public boolean update(BigDecimal bestPrice) {
        boolean met = bestPrice != null && bestPrice.compareTo(targetPrice()) <= 0;
        boolean fires = met && !triggered;
        triggered = met;
        return fires;
    }

    /** A changed condition or a resumed alert is a new question, so it may fire again. */
    public void changeThreshold(BigDecimal newThreshold) {
        if (threshold.compareTo(newThreshold) != 0) {
            threshold = newThreshold;
            triggered = false;
        }
    }

    public void setActive(boolean active) {
        if (active && !this.active) {
            triggered = false;
        }
        this.active = active;
    }

    public Long getId() { return id; }
    public Long getUserId() { return userId; }
    public CanonicalProduct getProduct() { return product; }
    public AlertCondition getConditionType() { return conditionType; }
    public BigDecimal getThreshold() { return threshold; }
    public BigDecimal getBaselinePrice() { return baselinePrice; }
    public String getCurrency() { return currency; }
    public boolean isActive() { return active; }
    public boolean isTriggered() { return triggered; }
    public Instant getCreatedAt() { return createdAt; }
}
