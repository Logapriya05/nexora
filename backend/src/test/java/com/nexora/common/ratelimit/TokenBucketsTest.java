package com.nexora.common.ratelimit;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;

class TokenBucketsTest {

    private long now = 5;

    private TokenBuckets buckets(int perMinute, int maxKeys) {
        return new TokenBuckets(perMinute, maxKeys, () -> now);
    }

    @Test
    void allowsABurstThenOneRequestPerRefill() {
        TokenBuckets buckets = buckets(6, 100); // one token every 10 s
        for (int i = 0; i < 6; i++) {
            assertThat(buckets.tryAcquire("a")).isZero();
        }
        assertThat(buckets.tryAcquire("a")).isEqualTo(10);
        assertThat(buckets.tryAcquire("b")).as("another caller").isZero();

        now += TimeUnit.SECONDS.toNanos(4);
        assertThat(buckets.tryAcquire("a")).as("refused requests cost nothing").isEqualTo(6);
        now += TimeUnit.SECONDS.toNanos(7);
        assertThat(buckets.tryAcquire("a")).isZero();
        assertThat(buckets.tryAcquire("a")).isPositive();
    }

    @Test
    void aLongPauseDoesNotSaveUpMoreThanOneBurst() {
        TokenBuckets buckets = buckets(2, 100);
        buckets.tryAcquire("a");
        now += TimeUnit.HOURS.toNanos(1);
        assertThat(buckets.tryAcquire("a")).isZero();
        assertThat(buckets.tryAcquire("a")).isZero();
        assertThat(buckets.tryAcquire("a")).isPositive();
    }

    @Test
    void fullBucketsAreDroppedBeforeActiveOnes() {
        TokenBuckets buckets = buckets(1, 2);
        buckets.tryAcquire("old");
        now += TimeUnit.MINUTES.toNanos(2);
        buckets.tryAcquire("busy");
        buckets.tryAcquire("new"); // needs room: "old" is full again
        assertThat(buckets.tryAcquire("busy")).isPositive();
    }
}
