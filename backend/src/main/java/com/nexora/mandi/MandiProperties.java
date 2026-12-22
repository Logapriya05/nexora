package com.nexora.mandi;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.LocalTime;
import java.time.ZoneId;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * nexora.mandi.* (DECISIONS.md D34)
 *
 * @param apiKey     personal key of data.gov.in; empty: nothing is fetched
 * @param baseUrl    the dataset "Current Daily Price of Various Commodities from Various Markets (Mandi)"
 * @param pageSize   rows per request
 * @param timeout    for connecting and for each answer
 * @param retryDelay before a failed page is read again; doubled each time
 * @param retryAfter how long a failed fetch waits before the next attempt
 * @param updateAt   from when on a day's prices are read; most markets have reported by the evening
 * @param zone       the zone of updateAt
 * @param minPrice   rupees per quintal; anything lower is a typing error at the source
 * @param maxAgeDays rows with an older date are not today's news and are rejected
 * @param keepDays   how long the prices of single markets are kept
 */
@ConfigurationProperties("nexora.mandi")
public record MandiProperties(
        @DefaultValue("") String apiKey,
        String baseUrl,
        @DefaultValue("1000") int pageSize,
        @DefaultValue("30s") Duration timeout,
        @DefaultValue("2s") Duration retryDelay,
        @DefaultValue("30m") Duration retryAfter,
        @DefaultValue("21:00") LocalTime updateAt,
        @DefaultValue("Asia/Kolkata") ZoneId zone,
        @DefaultValue("100") BigDecimal minPrice,
        @DefaultValue("7") int maxAgeDays,
        @DefaultValue("30") int keepDays) {

    public boolean enabled() {
        return !apiKey.isBlank();
    }

    /** Without the key, so that it can never reach a log. */
    @Override
    public String toString() {
        return "MandiProperties[enabled=" + enabled() + ", baseUrl=" + baseUrl + "]";
    }
}
