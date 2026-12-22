package com.nexora.matching.domain;

public enum MatchDecisionType {
    /** Automatic: high confidence, listing linked. */
    AUTO_MATCHED,
    /** Automatic: plausible candidate, a person must confirm. */
    NEEDS_REVIEW,
    /** Automatic: no compatible candidate; listing stays unmatched. */
    NO_CANDIDATE,
    /** Manual: reviewer linked the listing to a product. */
    APPROVED,
    /** Manual: reviewer said the listing matches no existing product. */
    REJECTED,
    /** Manual: reviewer moved an already decided listing to another product. */
    REASSIGNED
}
