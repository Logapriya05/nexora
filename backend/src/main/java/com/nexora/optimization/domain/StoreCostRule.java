package com.nexora.optimization.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.math.BigDecimal;

/** Mandatory order-level charges of one store (read-only for now; maintained by migrations/seed). */
@Entity
@Table(name = "store_cost_rules")
public class StoreCostRule {

    @Id
    @Column(name = "store_id")
    private Long storeId;

    @Column(nullable = false, length = 3, columnDefinition = "bpchar(3)")
    private String currency;

    @Column(name = "delivery_fee", nullable = false, precision = 12, scale = 2)
    private BigDecimal deliveryFee;

    @Column(name = "free_delivery_threshold", precision = 12, scale = 2)
    private BigDecimal freeDeliveryThreshold;

    @Column(name = "order_fee", nullable = false, precision = 12, scale = 2)
    private BigDecimal orderFee;

    @Column(name = "min_order_value", precision = 12, scale = 2)
    private BigDecimal minOrderValue;

    protected StoreCostRule() {
    }

    public Long getStoreId() { return storeId; }
    public String getCurrency() { return currency; }
    public BigDecimal getDeliveryFee() { return deliveryFee; }
    public BigDecimal getFreeDeliveryThreshold() { return freeDeliveryThreshold; }
    public BigDecimal getOrderFee() { return orderFee; }
    public BigDecimal getMinOrderValue() { return minOrderValue; }
}
