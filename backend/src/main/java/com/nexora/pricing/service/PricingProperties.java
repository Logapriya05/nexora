package com.nexora.pricing.service;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * nexora.pricing.*
 *
 * @param freshFor   a price observed within this window is FRESH
 * @param staleAfter older than this is STALE (between the two: AGING)
 */
@ConfigurationProperties("nexora.pricing")
public record PricingProperties(
        @DefaultValue("24h") Duration freshFor,
        @DefaultValue("7d") Duration staleAfter) {

    public PricingProperties {
        if (freshFor.compareTo(staleAfter) >= 0) {
            throw new IllegalArgumentException("nexora.pricing.fresh-for must be shorter than stale-after");
        }
    }
}
