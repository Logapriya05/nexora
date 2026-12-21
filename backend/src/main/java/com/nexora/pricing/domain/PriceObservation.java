package com.nexora.pricing.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.Instant;

/** One observed price at one instant. Append-only: never updated after insert. */
@Entity
@Table(name = "price_observations")
public class PriceObservation {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "listing_id", nullable = false)
    private Listing listing;

    @Column(nullable = false, precision = 12, scale = 2)
    private BigDecimal price;

    @Column(nullable = false, length = 3, columnDefinition = "bpchar(3)")
    private String currency;

    @Column(name = "observed_at", nullable = false)
    private Instant observedAt;

    // Plain id: provenance only.
    @Column(name = "ingestion_job_id")
    private Long ingestionJobId;

    protected PriceObservation() {
    }

    public PriceObservation(Listing listing, BigDecimal price, String currency, Instant observedAt, Long ingestionJobId) {
        this.listing = listing;
        this.price = price;
        this.currency = currency;
        this.observedAt = observedAt;
        this.ingestionJobId = ingestionJobId;
    }

    public Long getId() { return id; }
    public Listing getListing() { return listing; }
    public BigDecimal getPrice() { return price; }
    public String getCurrency() { return currency; }
    public Instant getObservedAt() { return observedAt; }
    public Long getIngestionJobId() { return ingestionJobId; }
}
