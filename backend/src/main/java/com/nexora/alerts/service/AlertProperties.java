package com.nexora.alerts.service;

import jakarta.validation.constraints.Min;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

@Validated
@ConfigurationProperties(prefix = "nexora.alerts")
public record AlertProperties(@Min(1) int maxAlertsPerUser) {
}
