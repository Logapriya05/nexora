package com.nexora.pricing.domain;

/** Whether a listing has been linked to a canonical product. Only MATCHED listings appear under a product. */
public enum MatchStatus {
    PENDING,
    MATCHED,
    NEEDS_REVIEW,
    REJECTED
}
