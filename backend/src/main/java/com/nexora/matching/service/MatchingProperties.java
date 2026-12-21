package com.nexora.matching.service;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/** Thresholds for automatic matching (nexora.matching.*). */
@ConfigurationProperties("nexora.matching")
public record MatchingProperties(
        @DefaultValue("0.85") double autoThreshold,
        @DefaultValue("0.50") double reviewThreshold) {
}
