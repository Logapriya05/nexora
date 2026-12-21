package com.nexora.lists.service;

import jakarta.validation.constraints.Min;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

/** Size limits that keep the optimizer's search bounded and lists reasonable for one user. */
@Validated
@ConfigurationProperties(prefix = "nexora.lists")
public record ListProperties(@Min(1) int maxListsPerUser, @Min(1) int maxItemsPerList) {
}
