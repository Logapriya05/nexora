package com.nexora.matching.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.Instant;

/** Audit record of one matching decision, automatic or manual. Never updated after insert. */
@Entity
@Table(name = "match_decisions")
public class MatchDecision {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "listing_id", nullable = false)
    private Long listingId;

    /** Linked product (AUTO_MATCHED, APPROVED) or suggested product (NEEDS_REVIEW). */
    @Column(name = "canonical_product_id")
    private Long canonicalProductId;

    @Column(precision = 5, scale = 4)
    private BigDecimal score;

    @Column(name = "rule_version", nullable = false)
    private String ruleVersion;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private MatchDecisionType decision;

    @Column(nullable = false, length = 1000)
    private String reasons;

    @Column(name = "reviewer_id")
    private Long reviewerId;

    @Column(name = "decided_at", nullable = false)
    private Instant decidedAt;

    protected MatchDecision() {
    }

    public MatchDecision(Long listingId, Long canonicalProductId, BigDecimal score, String ruleVersion,
                         MatchDecisionType decision, String reasons, Long reviewerId, Instant decidedAt) {
        this.listingId = listingId;
        this.canonicalProductId = canonicalProductId;
        this.score = score;
        this.ruleVersion = ruleVersion;
        this.decision = decision;
        this.reasons = reasons.length() > 1000 ? reasons.substring(0, 997) + "..." : reasons;
        this.reviewerId = reviewerId;
        this.decidedAt = decidedAt;
    }

    public Long getId() { return id; }
    public Long getListingId() { return listingId; }
    public Long getCanonicalProductId() { return canonicalProductId; }
    public BigDecimal getScore() { return score; }
    public String getRuleVersion() { return ruleVersion; }
    public MatchDecisionType getDecision() { return decision; }
    public String getReasons() { return reasons; }
    public Long getReviewerId() { return reviewerId; }
    public Instant getDecidedAt() { return decidedAt; }
}
