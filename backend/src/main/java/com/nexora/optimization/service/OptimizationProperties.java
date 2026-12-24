package com.nexora.optimization.service;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

/**
 * defaultMaxStores applies when the request does not set one. maxCombinations is the most steps
 * the multi-store search may take; it then stops and says that a cheaper split may exist.
 */
@Validated
@ConfigurationProperties(prefix = "nexora.optimization")
public record OptimizationProperties(@Min(1) @Max(5) int defaultMaxStores, @Min(1) long maxCombinations) {
}
