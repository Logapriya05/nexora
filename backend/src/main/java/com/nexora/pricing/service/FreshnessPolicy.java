package com.nexora.pricing.service;

import java.time.Clock;
import java.time.Instant;
import org.springframework.stereotype.Component;

/** Classifies an observation time against the configured windows, using the injected clock. */
@Component
public class FreshnessPolicy {

    private final PricingProperties properties;
    private final Clock clock;

    public FreshnessPolicy(PricingProperties properties, Clock clock) {
        this.properties = properties;
        this.clock = clock;
    }

    public Freshness classify(Instant observedAt) {
        Instant now = clock.instant();
        if (!observedAt.isBefore(now.minus(properties.freshFor()))) {
            return Freshness.FRESH;
        }
        return observedAt.isBefore(now.minus(properties.staleAfter())) ? Freshness.STALE : Freshness.AGING;
    }

    /** Observations at or after this instant are FRESH. */
    public Instant freshCutoff() {
        return clock.instant().minus(properties.freshFor());
    }

    /** Observations before this instant are STALE. */
    public Instant staleCutoff() {
        return clock.instant().minus(properties.staleAfter());
    }
}
