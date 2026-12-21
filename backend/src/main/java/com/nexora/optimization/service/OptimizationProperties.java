package com.nexora.optimization.service;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

/**
 * defaultMaxStores applies when the request does not set one. maxCombinations bounds the exhaustive
 * multi-store search; above it the plan is reported as SKIPPED instead of running for a long time.
 */
@Validated
@ConfigurationProperties(prefix = "nexora.optimization")
public record OptimizationProperties(@Min(1) @Max(5) int defaultMaxStores, @Min(1) long maxCombinations) {
}
