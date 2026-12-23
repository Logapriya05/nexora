package com.nexora.common.cache;

import io.micrometer.core.instrument.MeterRegistry;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Supplier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionalEventListener;
import tools.jackson.core.JacksonException;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

/**
 * Cache-aside in Redis for answers that are the same for everybody (DECISIONS.md D43). PostgreSQL stays the truth: without
 * Redis, or when it fails, the caller's loader is used.
 *
 * <p>Key: {@code nexora:v1:<cache>:<generation>:<key>}, value: JSON. v1 is the format; raise it when a cached record changes.
 * The generation is a counter that every change of the catalog raises, so all older answers are out of use at once and
 * expire by themselves. A reader that started before the change stores its answer under the old generation.
 */
@Component
public class SharedCache {

    static final String PREFIX = "nexora:v1:";
    static final String GENERATION = PREFIX + "generation";

    private static final Logger log = LoggerFactory.getLogger(SharedCache.class);

    private final StringRedisTemplate redis;
    private final CacheProperties properties;
    private final JsonMapper json;
    private final MeterRegistry meters;
    private final Clock clock;
    private final ConcurrentHashMap<String, CompletableFuture<Object>> loading = new ConcurrentHashMap<>();
    private volatile Instant pausedUntil = Instant.MIN;

    public SharedCache(ObjectProvider<StringRedisTemplate> redis, CacheProperties properties, JsonMapper json,
                       MeterRegistry meters, Clock clock) {
        this.redis = redis.getIfAvailable();
        this.properties = properties;
        this.json = json;
        this.meters = meters;
        this.clock = clock;
    }

    /** False without Redis and for a moment after it failed. */
    public boolean isAvailable() {
        return redis != null && !clock.instant().isBefore(pausedUntil);
    }

    public <T> T get(String cache, String key, TypeReference<T> type, Supplier<T> loader) {
        return get(cache, key, type, properties.ttl(), loader);
    }

    /** @param ttl longest time the answer is used; shorter than the general limit if the caller promises that */
    public <T> T get(String cache, String key, TypeReference<T> type, Duration ttl, Supplier<T> loader) {
        if (!isAvailable()) {
            count(cache, "bypass");
            return loader.get();
        }
        String fullKey;
        String stored;
        try {
            String generation = redis.opsForValue().get(GENERATION);
            fullKey = PREFIX + cache + ":" + (generation == null ? "0" : generation) + ":" + key;
            stored = redis.opsForValue().get(fullKey);
        } catch (RuntimeException e) {
            pause(e);
            count(cache, "bypass");
            return loader.get();
        }
        T hit = stored == null ? null : read(stored, type, fullKey);
        if (hit != null) {
            count(cache, "hit");
            return hit;
        }
        count(cache, "miss");
        return loadOnce(fullKey, ttl, loader);
    }

    /** Requests for the same missing key at the same time wait for the first one instead of all reading PostgreSQL. */
    @SuppressWarnings("unchecked")
    private <T> T loadOnce(String fullKey, Duration ttl, Supplier<T> loader) {
        CompletableFuture<Object> mine = new CompletableFuture<>();
        CompletableFuture<Object> first = loading.putIfAbsent(fullKey, mine);
        if (first != null) {
            try {
                return (T) first.join();
            } catch (CompletionException e) {
                throw e.getCause() instanceof RuntimeException cause ? cause : e;
            }
        }
        try {
            T value = loader.get();
            store(fullKey, value, ttl);
            mine.complete(value);
            return value;
        } catch (RuntimeException | Error e) {
            mine.completeExceptionally(e);
            throw e;
        } finally {
            loading.remove(fullKey, mine);
        }
    }

    private void store(String fullKey, Object value, Duration ttl) {
        try {
            redis.opsForValue().set(fullKey, json.writeValueAsString(value), ttl);
        } catch (RuntimeException e) {
            pause(e);
        }
    }

    private <T> T read(String stored, TypeReference<T> type, String fullKey) {
        try {
            return json.readValue(stored, type);
        } catch (JacksonException e) {
            log.warn("Unreadable cache entry {} is read again from PostgreSQL", fullKey, e);
            return null;
        }
    }

    /** If Redis cannot be reached now, older answers can live on, but never longer than their time to live. */
    @TransactionalEventListener(fallbackExecution = true)
    public void clearAfterCommit(CatalogChanged event) {
        if (isAvailable()) {
            try {
                redis.opsForValue().increment(GENERATION);
                meters.counter("nexora.cache.invalidations").increment();
            } catch (RuntimeException e) {
                pause(e);
            }
        }
    }

    private void pause(RuntimeException e) {
        pausedUntil = clock.instant().plus(properties.retryAfter());
        meters.counter("nexora.cache.failures").increment();
        log.warn("Redis failed ({}); reading from PostgreSQL for {}", e.toString(), properties.retryAfter());
    }

    /** nexora.cache.requests: hit ratio = hit / (hit + miss). bypass = Redis is off or failing. */
    private void count(String cache, String result) {
        if (redis != null) {
            meters.counter("nexora.cache.requests", "cache", cache, "result", result).increment();
        }
    }
}
