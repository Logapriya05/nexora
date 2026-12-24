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
import java.util.Map;
import java.util.Objects;
import java.util.TreeMap;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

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

    @Column(length = 120)
    private String brand;

    @Column(length = 120)
    private String model;

    /** GTIN with 14 digits, or null if the source sends none. */
    @Column(length = 14)
    private String barcode;

    /** Normalized identity attributes (storage_gb, color, net_weight_g ...) from the latest source row. */
    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "identity_attributes", nullable = false, columnDefinition = "jsonb")
    private Map<String, String> identityAttributes = new TreeMap<>();

    protected Listing() {
    }

    /** A new, not yet matched listing created from its first observation. */
    public Listing(SourceProduct sourceProduct, Store store, ListingSnapshot snapshot) {
        this.sourceProduct = sourceProduct;
        this.matchStatus = MatchStatus.PENDING;
        apply(store, snapshot);
    }

    /**
     * Moves the current-price projection to a newer observation. Returns true when the
     * identity fields (title, brand, model, attributes, barcode) changed, which means matching must run again.
     * A barcode that is only added to a matched listing is kept for later and does not undo the match.
     */
    public boolean applyNewerObservation(Store store, ListingSnapshot snapshot) {
        boolean identityChanged = !Objects.equals(title, snapshot.title())
                || !Objects.equals(brand, snapshot.brand())
                || !Objects.equals(model, snapshot.model())
                || !Objects.equals(identityAttributes, snapshot.identityAttributes());
        String oldBarcode = barcode;
        apply(store, snapshot);
        if (!identityChanged && barcode == null) {
            barcode = oldBarcode; // this row just does not mention it
        }
        boolean onlyAdded = oldBarcode == null && matchStatus == MatchStatus.MATCHED;
        return identityChanged || !Objects.equals(barcode, oldBarcode) && !onlyAdded;
    }

    private void apply(Store store, ListingSnapshot s) {
        this.store = store;
        this.title = s.title();
        this.url = s.url();
        this.brand = s.brand();
        this.model = s.model();
        this.barcode = s.barcode();
        this.identityAttributes = new TreeMap<>(s.identityAttributes());
        this.availability = s.availability();
        this.currency = s.currency();
        this.currentPrice = s.price();
        this.shippingCost = s.shippingCost();
        this.lastObservedAt = s.observedAt();
    }

    public void matchTo(CanonicalProduct product) {
        this.canonicalProduct = product;
        this.matchStatus = MatchStatus.MATCHED;
    }

    /** Uncertain: keep it out of product pages until a reviewer decides. */
    public void holdForReview(MatchStatus status) {
        if (status == MatchStatus.MATCHED) {
            throw new IllegalArgumentException("Use matchTo for MATCHED");
        }
        this.canonicalProduct = null;
        this.matchStatus = status;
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
    public String getBrand() { return brand; }
    public String getModel() { return model; }
    public String getBarcode() { return barcode; }
    public Map<String, String> getIdentityAttributes() { return identityAttributes; }
}
