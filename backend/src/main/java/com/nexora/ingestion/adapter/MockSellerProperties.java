package com.nexora.ingestion.adapter;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * nexora.mock-seller.*
 *
 * @param baseUrl        where the seller's API is; by default this application serves it itself
 * @param timeout        for connecting and for each answer
 * @param rateLimitEvery every n-th request to the mock is answered with 429, to show the retry; 0 turns that off
 */
@ConfigurationProperties("nexora.mock-seller")
public record MockSellerProperties(
        String baseUrl,
        @DefaultValue("5s") Duration timeout,
        @DefaultValue("3") int rateLimitEvery) {
}
