package com.nexora.showcase;

import java.time.Duration;
import java.time.LocalTime;
import java.time.ZoneId;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * nexora.showcase.* (DECISIONS.md D33)
 *
 * @param enabled       a full simulated catalog with daily prices, and "Try the demo" without signing up
 * @param historyDays   how many days of simulated prices exist before the first one
 * @param updateAt      when a new day's prices appear
 * @param zone          the zone of updateAt
 * @param guestLifetime how long the account of a demo visitor is kept
 */
@ConfigurationProperties("nexora.showcase")
public record ShowcaseProperties(
        @DefaultValue("false") boolean enabled,
        @DefaultValue("60") int historyDays,
        @DefaultValue("06:00") LocalTime updateAt,
        @DefaultValue("Asia/Kolkata") ZoneId zone,
        @DefaultValue("24h") Duration guestLifetime) {
}
