package com.nexora.pricing.domain;

import com.nexora.catalog.domain.CanonicalProduct;
import com.nexora.source.domain.SourceProduct;
import com.nexora.source.domain.Store;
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
import jakarta.persistence.OneToOne;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.Instant;

/**
 * One store's offer. currentPrice is a projection of the latest price observation;
 * the observations table stays the history of record.
 */
@Entity
@Table(name = "listings")
public class Listing {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @OneToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "source_product_id", nullable = false, unique = true)
    private SourceProduct sourceProduct;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "store_id", nullable = false)
    private Store store;

    /** Null until matching links this listing; never guessed. */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "canonical_product_id")
    private CanonicalProduct canonicalProduct;

    @Enumerated(EnumType.STRING)
    @Column(name = "match_status", nullable = false)
    private MatchStatus matchStatus;

    @Column(nullable = false)
    private String title;

    private String url;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private Availability availability;

    @Column(nullable = false, length = 3, columnDefinition = "bpchar(3)")
    private String currency;

    @Column(name = "current_price", nullable = false, precision = 12, scale = 2)
    private BigDecimal currentPrice;

    @Column(name = "shipping_cost", nullable = false, precision = 12, scale = 2)
    private BigDecimal shippingCost;

    @Column(name = "last_observed_at", nullable = false)
    private Instant lastObservedAt;

    protected Listing() {
    }

    public Long getId() { return id; }
    public SourceProduct getSourceProduct() { return sourceProduct; }
    public Store getStore() { return store; }
    public CanonicalProduct getCanonicalProduct() { return canonicalProduct; }
    public MatchStatus getMatchStatus() { return matchStatus; }
    public String getTitle() { return title; }
    public String getUrl() { return url; }
    public Availability getAvailability() { return availability; }
    public String getCurrency() { return currency; }
    public BigDecimal getCurrentPrice() { return currentPrice; }
    public BigDecimal getShippingCost() { return shippingCost; }
    public Instant getLastObservedAt() { return lastObservedAt; }
}
