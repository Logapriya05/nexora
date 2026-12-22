package com.nexora.common.ratelimit;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.LongSupplier;

/**
 * One token bucket per key: a full bucket allows a burst of {@code perMinute} requests, and it refills evenly over a minute.
 * Kept in memory, so each application instance counts on its own and a restart forgets everything.
 */
public final class TokenBuckets {

    private static final double NANOS_PER_MINUTE = 60e9;

    private record Bucket(double tokens, long updatedAt) {
    }

    private final Map<String, Bucket> buckets = new ConcurrentHashMap<>();
    private final int perMinute;
    private final int maxKeys;
    private final LongSupplier nanoTime;

    public TokenBuckets(int perMinute, int maxKeys, LongSupplier nanoTime) {
        this.perMinute = perMinute;
        this.maxKeys = maxKeys;
        this.nanoTime = nanoTime;
    }

    /** Takes one token. Returns 0 if that worked, otherwise the seconds until the next token (at least 1). */
    public long tryAcquire(String key) {
        long now = nanoTime.getAsLong();
        if (buckets.size() >= maxKeys && !buckets.containsKey(key)) {
            // A bucket that is full again says nothing, so it can go.
            buckets.values().removeIf(bucket -> refilled(bucket, now) >= perMinute);
            if (buckets.size() >= maxKeys) {
                buckets.clear(); // memory matters more than exact counting under that many callers
            }
        }
        long[] waitSeconds = {0};
        buckets.compute(key, (k, bucket) -> {
            double tokens = bucket == null ? perMinute : refilled(bucket, now);
            if (tokens >= 1) {
                return new Bucket(tokens - 1, now);
            }
            waitSeconds[0] = Math.max(1, (long) Math.ceil((1 - tokens) * 60 / perMinute));
            return new Bucket(tokens, now);
        });
        return waitSeconds[0];
    }

    private double refilled(Bucket bucket, long now) {
        return Math.min(perMinute, bucket.tokens() + (now - bucket.updatedAt()) * perMinute / NANOS_PER_MINUTE);
    }
}
