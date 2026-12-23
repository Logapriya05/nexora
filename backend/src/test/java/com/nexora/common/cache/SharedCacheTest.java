package com.nexora.common.cache;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.data.redis.RedisConnectionFailureException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

class SharedCacheTest {

    private static final Instant START = Instant.parse("2026-12-23T06:00:00Z");
    private static final TypeReference<List<String>> NAMES = new TypeReference<>() {
    };

    private final SimpleMeterRegistry meters = new SimpleMeterRegistry();
    private final Clock clock = mock(Clock.class);
    private final StringRedisTemplate redis = mock(StringRedisTemplate.class);
    @SuppressWarnings("unchecked")
    private final ValueOperations<String, String> values = mock(ValueOperations.class);
    private final SharedCache cache = cache(redis);

    @BeforeEach
    void setUp() {
        when(clock.instant()).thenReturn(START);
        when(redis.opsForValue()).thenReturn(values);
    }

    @Test
    void missIsLoadedAndStoredWithItsTimeToLive() {
        when(values.get(SharedCache.GENERATION)).thenReturn("7");
        assertThat(cache.get("names", "all", NAMES, () -> List.of("a"))).containsExactly("a");
        verify(values).set("nexora:v1:names:7:all", "[\"a\"]", Duration.ofSeconds(60));
        assertThat(count("miss")).isEqualTo(1);
    }

    @Test
    void hitDoesNotLoad() {
        when(values.get("nexora:v1:names:0:all")).thenReturn("[\"stored\"]");
        assertThat(cache.get("names", "all", NAMES, () -> List.of("new"))).containsExactly("stored");
        assertThat(count("hit")).isEqualTo(1);
    }

    @Test
    void unreadableEntryIsReplaced() {
        when(values.get("nexora:v1:names:0:all")).thenReturn("{broken");
        assertThat(cache.get("names", "all", NAMES, () -> List.of("a"))).containsExactly("a");
        verify(values).set(anyString(), any(), any(Duration.class));
    }

    @Test
    void afterAFailureRedisIsLeftAloneForAWhile() {
        when(values.get(anyString())).thenThrow(new RedisConnectionFailureException("down"));
        assertThat(cache.get("names", "all", NAMES, () -> List.of("a"))).containsExactly("a");
        assertThat(cache.get("names", "all", NAMES, () -> List.of("b"))).containsExactly("b");
        verify(values, times(1)).get(anyString());
        assertThat(cache.isAvailable()).isFalse();

        when(clock.instant()).thenReturn(START.plusSeconds(10));
        assertThat(cache.isAvailable()).isTrue();
    }

    @Test
    void failureWhileStoringStillAnswers() {
        doThrow(new RedisConnectionFailureException("down")).when(values).set(anyString(), any(), any(Duration.class));
        assertThat(cache.get("names", "all", NAMES, () -> List.of("a"))).containsExactly("a");
        assertThat(cache.isAvailable()).isFalse();
    }

    @Test
    void failureWhileClearingDoesNotReachTheImport() {
        when(values.increment(SharedCache.GENERATION)).thenThrow(new RedisConnectionFailureException("down"));
        cache.clearAfterCommit(new CatalogChanged());
        assertThat(cache.isAvailable()).isFalse();
    }

    @Test
    void sameMissingKeyAtTheSameTimeIsLoadedOnce() throws Exception {
        AtomicInteger loads = new AtomicInteger();
        List<Future<List<String>>> results = new ArrayList<>();
        try (ExecutorService pool = Executors.newFixedThreadPool(10)) {
            for (int i = 0; i < 10; i++) {
                results.add(pool.submit(() -> cache.get("names", "all", NAMES, () -> {
                    loads.incrementAndGet();
                    // Until all have asked Redis and found nothing, and a little longer for them to line up.
                    while (count("miss") < 10) {
                        Thread.onSpinWait();
                    }
                    sleep();
                    return List.of("a");
                })));
            }
            for (Future<List<String>> result : results) {
                assertThat(result.get()).containsExactly("a");
            }
        }
        assertThat(loads).hasValue(1);
    }

    @Test
    void failureOfTheLoaderIsPassedOnAndNotStored() {
        assertThatThrownBy(() -> cache.get("names", "all", NAMES, () -> {
            throw new IllegalArgumentException("no");
        })).isInstanceOf(IllegalArgumentException.class);
        verify(values, never()).set(anyString(), any(), any(Duration.class));
        assertThat(cache.get("names", "all", NAMES, () -> List.of("a"))).containsExactly("a");
    }

    @Test
    void withoutRedisEveryReadGoesToTheLoader() {
        SharedCache none = cache(null);
        assertThat(none.isAvailable()).isFalse();
        assertThat(none.get("names", "all", NAMES, () -> List.of("a"))).containsExactly("a");
        none.clearAfterCommit(new CatalogChanged());
        assertThat(meters.getMeters()).isEmpty();
    }

    @Test
    void settingsAreCheckedAndDoNotPrintThePassword() {
        assertThatThrownBy(() -> new CacheProperties("", Duration.ZERO, Duration.ZERO)).isInstanceOf(IllegalArgumentException.class);
        assertThat(new CacheProperties("redis://:secret@host", Duration.ofSeconds(1), Duration.ZERO).toString()).doesNotContain("secret");
    }

    private static void sleep() {
        try {
            Thread.sleep(100);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    private double count(String result) {
        return meters.counter("nexora.cache.requests", "cache", "names", "result", result).count();
    }

    @SuppressWarnings("unchecked")
    private SharedCache cache(StringRedisTemplate template) {
        ObjectProvider<StringRedisTemplate> provider = mock(ObjectProvider.class);
        when(provider.getIfAvailable()).thenReturn(template);
        return new SharedCache(provider, new CacheProperties("", Duration.ofSeconds(60), Duration.ofSeconds(10)),
                JsonMapper.builder().build(), meters, clock);
    }
}
