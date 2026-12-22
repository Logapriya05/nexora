package com.nexora.matching.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class ScoreBandTest {

    @ParameterizedTest
    @CsvSource({", none", "0, 0.0-0.1", "0.8499, 0.8-0.9", "0.8500, 0.8-0.9", "0.9, 0.9-1.0", "1.0000, 0.9-1.0"})
    void scoresFallIntoTenths(BigDecimal score, String band) {
        assertThat(MatchingService.scoreBand(score)).isEqualTo(band);
    }
}
