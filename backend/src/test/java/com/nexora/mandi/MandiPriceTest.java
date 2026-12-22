package com.nexora.mandi;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class MandiPriceTest {

    private static final LocalDate TODAY = LocalDate.of(2026, 12, 22);
    private static final MandiProperties RULES = new MandiProperties("secret-key", "http://localhost", 1000, Duration.ofSeconds(1),
            Duration.ZERO, Duration.ofMinutes(30), LocalTime.of(21, 0), ZoneId.of("Asia/Kolkata"), new BigDecimal("100"), 7, 30);

    private static MandiClient.Row row(String market, String date, String min, String max, String modal) {
        return new MandiClient.Row("Tamil Nadu", "Vellore", market, "Tomato", "Deshi", "Local", date, min, max, modal);
    }

    @Test
    void acceptsANormalRowAndTidiesNames() {
        MandiPrice price = MandiPrice.from(row(" Polur(Uzhavar  Sandhai ) ", "22/12/2026", "2000", "2500", "2250.5"), TODAY, RULES).orElseThrow();
        assertThat(price.series().market()).isEqualTo("Polur(Uzhavar Sandhai )");
        assertThat(price.date()).isEqualTo(TODAY);
        assertThat(price.modal()).isEqualByComparingTo("2250.50");
    }

    @ParameterizedTest(name = "{0}")
    @CsvSource({
            "typing error at the source, 22/12/2026, 0.01, 0.01, 0.01",
            "just below one rupee per kg, 22/12/2026, 99.99, 200, 150",
            "usual price above the highest, 22/12/2026, 1000, 1200, 1300",
            "usual price below the lowest, 22/12/2026, 1000, 1200, 900",
            "not a number, 22/12/2026, NA, 1200, 1100",
            "missing price, 22/12/2026, 1000, 1200,",
            "too large for the column, 22/12/2026, 1000, 1e12, 1100",
            "tomorrow, 23/12/2026, 1000, 1200, 1100",
            "too old, 14/12/2026, 1000, 1200, 1100",
            "no such day, 31/11/2026, 1000, 1200, 1100",
            "other date format, 2026-12-22, 1000, 1200, 1100"})
    void rejects(String reason, String date, String min, String max, String modal) {
        assertThat(MandiPrice.from(row("Polur", date, min, max, modal), TODAY, RULES)).as(reason).isEmpty();
    }

    @Test
    void rejectsARowWithoutAMarket() {
        assertThat(MandiPrice.from(row(" ", "22/12/2026", "1000", "1200", "1100"), TODAY, RULES)).isEmpty();
    }

    @Test
    void keepsAnUnusualPrice() {
        assertThat(MandiPrice.from(row("Mumbai", "15/12/2026", "105000", "115000", "110500"), TODAY, RULES)).isPresent();
    }

    @Test
    void settingsNeverPrintTheKey() {
        assertThat(RULES.toString()).doesNotContain("secret-key");
    }
}
