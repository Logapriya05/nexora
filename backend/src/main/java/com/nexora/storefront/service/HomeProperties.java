package com.nexora.storefront.service;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * nexora.home.*
 *
 * @param refreshAfter how long all visitors share one start page before it is read again; 0 = read for every visitor
 */
@ConfigurationProperties("nexora.home")
public record HomeProperties(@DefaultValue("60s") Duration refreshAfter) {

    public HomeProperties {
        if (refreshAfter.isNegative()) {
            throw new IllegalArgumentException("nexora.home.refresh-after must not be negative");
        }
    }
}
