package com.nexora.ingestion.service;

import static com.nexora.ingestion.service.ObservationPolicy.Action.CREATE_LISTING;
import static com.nexora.ingestion.service.ObservationPolicy.Action.HISTORY_ONLY;
import static com.nexora.ingestion.service.ObservationPolicy.Action.REJECT_CONFLICT;
import static com.nexora.ingestion.service.ObservationPolicy.Action.SKIP_DUPLICATE;
import static com.nexora.ingestion.service.ObservationPolicy.Action.UPDATE_CURRENT;
import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.time.Instant;
import org.junit.jupiter.api.Test;

/** The idempotency rule behind "re-importing a file creates no duplicates". */
class ObservationPolicyTest {

    private static final Instant T1 = Instant.parse("2026-12-20T06:00:00Z");
    private static final Instant T2 = Instant.parse("2026-12-21T06:00:00Z");
    private static final BigDecimal P = new BigDecimal("100.00");

    @Test
    void firstSightingCreatesTheListing() {
        assertThat(ObservationPolicy.decide(null, null, P, T1)).isEqualTo(CREATE_LISTING);
    }

    @Test
    void replayingTheSameObservationIsANoOp() {
        assertThat(ObservationPolicy.decide(T1, P, new BigDecimal("100.0"), T1)).isEqualTo(SKIP_DUPLICATE);
    }

    @Test
    void sameInstantDifferentPriceIsAConflict() {
        assertThat(ObservationPolicy.decide(T1, P, new BigDecimal("99.00"), T1)).isEqualTo(REJECT_CONFLICT);
    }

    @Test
    void newerObservationMovesTheCurrentPrice() {
        assertThat(ObservationPolicy.decide(T1, null, P, T2)).isEqualTo(UPDATE_CURRENT);
    }

    @Test
    void lateRowOnlyFillsHistory() {
        assertThat(ObservationPolicy.decide(T2, null, P, T1)).isEqualTo(HISTORY_ONLY);
    }
}
