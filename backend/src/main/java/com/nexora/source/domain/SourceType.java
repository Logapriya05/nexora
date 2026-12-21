package com.nexora.source.domain;

public enum SourceType {
    /** Synthetic data for deterministic demos. Always shown as synthetic in API responses. */
    MOCK,
    CSV,
    PARTNER_FEED,
    PUBLIC_API
}
