package com.nexora.common.ratelimit;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * Requests per minute for one user, or for one address when nobody is logged in. 0 switches a limit off.
 *
 * @param login    login, registration and password change; always counted per address
 * @param search   product and listing searches
 * @param imports  uploads, fetches and retries
 * @param alerts   creating and changing price alerts
 * @param optimize optimization runs
 */
@ConfigurationProperties("nexora.rate-limits")
public record RateLimitProperties(@DefaultValue("10") int login, @DefaultValue("120") int search,
                                  @DefaultValue("20") int imports, @DefaultValue("30") int alerts,
                                  @DefaultValue("30") int optimize) {

    public RateLimitProperties {
        if (login < 0 || search < 0 || imports < 0 || alerts < 0 || optimize < 0) {
            throw new IllegalArgumentException("nexora.rate-limits values must not be negative");
        }
    }
}
