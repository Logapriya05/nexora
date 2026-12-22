package com.nexora.optimization.domain;

import com.nexora.optimization.engine.DiscountType;
import jakarta.persistence.CollectionTable;
import jakarta.persistence.Column;
import jakarta.persistence.ElementCollection;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.HashSet;
import java.util.Set;

@Entity
@Table(name = "store_coupons")
public class StoreCoupon {

    @Id
    private Long id;

    @Column(name = "store_id", nullable = false)
    private Long storeId;

    @Column(nullable = false)
    private String code;

    @Enumerated(EnumType.STRING)
    @Column(name = "discount_type", nullable = false)
    private DiscountType discountType;

    @Column(name = "discount_value", nullable = false, precision = 12, scale = 2)
    private BigDecimal discountValue;

    @Column(name = "max_discount", precision = 12, scale = 2)
    private BigDecimal maxDiscount;

    @Column(name = "min_subtotal", nullable = false, precision = 12, scale = 2)
    private BigDecimal minSubtotal;

    @Column(nullable = false, length = 3, columnDefinition = "bpchar(3)")
    private String currency;

    @Column(name = "valid_from", nullable = false)
    private Instant validFrom;

    @Column(name = "valid_to", nullable = false)
    private Instant validTo;

    @Column(nullable = false)
    private boolean active;

    /** Empty: the coupon counts for the whole order. */
    @ElementCollection
    @CollectionTable(name = "store_coupon_products", joinColumns = @JoinColumn(name = "coupon_id"))
    @Column(name = "canonical_product_id", nullable = false)
    private Set<Long> productIds = new HashSet<>();

    protected StoreCoupon() {
    }

    public Long getId() { return id; }
    public Long getStoreId() { return storeId; }
    public String getCode() { return code; }
    public DiscountType getDiscountType() { return discountType; }
    public BigDecimal getDiscountValue() { return discountValue; }
    public BigDecimal getMaxDiscount() { return maxDiscount; }
    public BigDecimal getMinSubtotal() { return minSubtotal; }
    public String getCurrency() { return currency; }
    public Instant getValidFrom() { return validFrom; }
    public Instant getValidTo() { return validTo; }
    public boolean isActive() { return active; }
    public Set<Long> getProductIds() { return productIds; }
}
