package com.nexora.storefront.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.nexora.common.cache.SharedCache;
import com.nexora.storefront.service.HomeService.HomeDto;
import com.nexora.storefront.service.HomeService.StatsDto;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class HomePageTest {

    private static final Instant START = Instant.parse("2026-12-23T06:00:00Z");

    private final HomeService service = mock(HomeService.class);
    private final Clock clock = mock(Clock.class);
    /** Not available, as without Redis. */
    private final SharedCache cache = mock(SharedCache.class);
    private final HomePage page = new HomePage(service, new HomeProperties(Duration.ofSeconds(60)), cache, clock);

    @BeforeEach
    void startTheClock() {
        when(clock.instant()).thenReturn(START);
    }

    @Test
    void visitorsShareOneResultUntilItExpires() {
        when(service.home()).thenReturn(home(1), home(2));
        assertThat(page.get()).isEqualTo(home(1));
        when(clock.instant()).thenReturn(START.plusSeconds(59));
        assertThat(page.get()).isEqualTo(home(1));
        verify(service, times(1)).home();

        when(clock.instant()).thenReturn(START.plusSeconds(60));
        assertThat(page.get()).isEqualTo(home(2));
        verify(service, times(2)).home();
    }

    @Test
    void visitorsAtTheSameTimeReadOnlyOnce() throws Exception {
        int visitors = 10;
        CountDownLatch allHere = new CountDownLatch(visitors);
        when(service.home()).thenAnswer(call -> {
            Thread.sleep(100); // long enough for the others to arrive
            return home(1);
        });
        List<Future<HomeDto>> results = new ArrayList<>();
        try (ExecutorService pool = Executors.newFixedThreadPool(visitors)) {
            for (int i = 0; i < visitors; i++) {
                results.add(pool.submit(() -> {
                    allHere.countDown();
                    allHere.await();
                    return page.get();
                }));
            }
        }
        for (Future<HomeDto> result : results) {
            assertThat(result.get()).isEqualTo(home(1));
        }
        verify(service, times(1)).home();
    }

    @Test
    void failureIsNotKept() {
        when(service.home()).thenThrow(new IllegalStateException("database is away")).thenReturn(home(1));
        assertThatThrownBy(page::get).isInstanceOf(IllegalStateException.class);
        assertThat(page.get()).isEqualTo(home(1));
    }

    @Test
    void zeroReadsForEveryVisitor() {
        when(service.home()).thenReturn(home(1), home(2));
        HomePage unshared = new HomePage(service, new HomeProperties(Duration.ZERO), cache, clock);
        assertThat(unshared.get()).isEqualTo(home(1));
        assertThat(unshared.get()).isEqualTo(home(2));
    }

    @Test
    void negativeDurationIsRejected() {
        assertThatThrownBy(() -> new HomeProperties(Duration.ofSeconds(-1))).isInstanceOf(IllegalArgumentException.class);
    }

    private static HomeDto home(long products) {
        return new HomeDto(new StatsDto(products, 1, 1, START), List.of(), List.of(), null);
    }
}
