package com.nexora.common.cache;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * nexora.cache.*
 *
 * @param redisUrl   for example redis://localhost:6379; empty = no Redis, every read goes to PostgreSQL
 * @param ttl        longest time a stored answer is used, whatever happens to the invalidation
 * @param retryAfter pause after a failure of Redis before it is asked again
 */
@ConfigurationProperties("nexora.cache")
public record CacheProperties(@DefaultValue("") String redisUrl, @DefaultValue("60s") Duration ttl,
                              @DefaultValue("10s") Duration retryAfter) {

    public CacheProperties {
        if (!ttl.isPositive()) {
            throw new IllegalArgumentException("nexora.cache.ttl must be positive");
        }
    }

    /** The address can contain a password. */
    @Override
    public String toString() {
        return "CacheProperties[redisUrl=" + (redisUrl.isBlank() ? "" : "***") + ", ttl=" + ttl + ", retryAfter=" + retryAfter + "]";
    }
}
