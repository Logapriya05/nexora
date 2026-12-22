package com.nexora.follows.service;

import jakarta.validation.constraints.Min;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

@Validated
@ConfigurationProperties(prefix = "nexora.follows")
public record FollowProperties(@Min(1) int maxPerUser) {
}
