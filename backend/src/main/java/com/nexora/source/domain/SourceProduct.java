package com.nexora.source.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import java.time.Instant;

/**
 * The product as the source identifies it. (source, externalProductId) is unique and is
 * the idempotency key that the Day 2 CSV ingestion uses to update instead of duplicate.
 */
@Entity
@Table(name = "source_products")
public class SourceProduct {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "source_id", nullable = false)
    private Source source;

    @Column(name = "external_product_id", nullable = false)
    private String externalProductId;

    @Column(name = "raw_payload_reference")
    private String rawPayloadReference;

    @Column(name = "last_seen_at", nullable = false)
    private Instant lastSeenAt;

    @Column(name = "source_updated_at")
    private Instant sourceUpdatedAt;

    // Plain id: provenance only, the job is never navigated from here.
    @Column(name = "last_ingestion_job_id")
    private Long lastIngestionJobId;

    protected SourceProduct() {
    }

    public SourceProduct(Source source, String externalProductId, Instant lastSeenAt) {
        this.source = source;
        this.externalProductId = externalProductId;
        this.lastSeenAt = lastSeenAt;
    }

    /** Provenance of the latest import of this record. lastSeenAt never moves backwards. */
    public void recordSeen(Instant observedAt, Instant sourceUpdatedAt, Long jobId, String rawPayloadReference) {
        if (lastSeenAt == null || observedAt.isAfter(lastSeenAt)) {
            this.lastSeenAt = observedAt;
        }
        if (sourceUpdatedAt != null) {
            this.sourceUpdatedAt = sourceUpdatedAt;
        }
        this.lastIngestionJobId = jobId;
        this.rawPayloadReference = rawPayloadReference;
    }

    public Long getId() { return id; }
    public Source getSource() { return source; }
    public String getExternalProductId() { return externalProductId; }
    public String getRawPayloadReference() { return rawPayloadReference; }
    public Instant getLastSeenAt() { return lastSeenAt; }
    public Instant getSourceUpdatedAt() { return sourceUpdatedAt; }
    public Long getLastIngestionJobId() { return lastIngestionJobId; }
}
