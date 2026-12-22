package com.nexora.ingestion.adapter;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.nexora.support.FakeSellerServer;
import com.nexora.support.FakeSellerServer.Answer;
import java.time.Duration;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class MockSellerFetcherTest {

    FakeSellerServer server;
    MockSellerFetcher fetcher;

    @BeforeEach
    void start() throws Exception {
        server = new FakeSellerServer();
        fetcher = new MockSellerFetcher(new MockSellerProperties(server.url(), Duration.ofMillis(500), 0));
    }

    @AfterEach
    void stop() {
        server.stop();
    }

    @Test
    void mapsTheSellersFieldsToOurs() throws Exception {
        server.answer(n -> Answer.json("""
                {"items":[{"sku":"S1","name":"Phone","brandName":"B","modelCode":"M","variant":{"capacity":"128GB","colour":"Black"},
                  "priceInr":"100.10","deliveryInr":"5.00","inStock":false,"asOf":"2026-12-01T00:00:00Z",
                  "seller":{"name":"Shop","city":"Pune"},"extra":1},{"sku":"S2"}],"nextPage":1}"""));
        SourceFetcher.Page page = fetcher.fetch(0);
        assertThat(page.last()).isFalse();
        assertThat(page.records().get(0).fields()).containsAllEntriesOf(Map.of("external_id", "S1", "store_name", "Shop",
                "store_region", "Pune", "storage", "128GB", "color", "Black", "price", "100.10", "availability", "OUT_OF_STOCK",
                "observed_at", "2026-12-01T00:00:00Z"));
        // An incomplete item is passed on, so that validation reports it as a failed record.
        assertThat(page.records().get(1).field("price")).isNull();
    }

    @ParameterizedTest
    @ValueSource(ints = {500, 502, 503, 429})
    void serverErrorsAndRateLimitsAreTemporary(int status) {
        server.answer(n -> new Answer(status, "", Map.of("Retry-After", "2")));
        assertThatThrownBy(() -> fetcher.fetch(0)).isInstanceOfSatisfying(SourceUnavailableException.class,
                e -> assertThat(e.retryAfterMillis()).isEqualTo(status == 429 ? 2000 : 0));
    }

    @Test
    void aSlowOrMissingServerIsTemporary() {
        server.answer(n -> {
            try {
                Thread.sleep(1500);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
            return Answer.json("{\"items\":[]}");
        });
        assertThatThrownBy(() -> fetcher.fetch(0)).isInstanceOf(SourceUnavailableException.class);
        server.stop();
        assertThatThrownBy(() -> fetcher.fetch(0)).isInstanceOf(SourceUnavailableException.class);
    }

    @Test
    void refusalsAndUnreadableAnswersArePermanent() {
        for (Answer answer : new Answer[] {Answer.status(403), Answer.json("<html>"), Answer.json("{}")}) {
            server.answer(n -> answer);
            assertThatThrownBy(() -> fetcher.fetch(0)).isInstanceOf(SourceFormatException.class);
        }
    }
}
