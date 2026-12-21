package com.nexora.alerts;

import static org.assertj.core.api.Assertions.assertThat;

import com.nexora.alerts.domain.AlertCondition;
import com.nexora.alerts.domain.PriceAlert;
import java.math.BigDecimal;
import java.time.Instant;
import org.junit.jupiter.api.Test;

class PriceAlertTest {

    private static PriceAlert alert(AlertCondition condition, String threshold, String baseline) {
        return new PriceAlert(1, null, condition, new BigDecimal(threshold),
                baseline == null ? null : new BigDecimal(baseline), "INR", Instant.EPOCH);
    }

    private static BigDecimal price(String value) {
        return new BigDecimal(value);
    }

    @Test
    void firesOncePerDropAndAgainAfterThePriceRecovered() {
        PriceAlert alert = alert(AlertCondition.PRICE_BELOW, "100.00", null);
        assertThat(alert.update(price("100.01"))).isFalse();
        assertThat(alert.update(price("100.00"))).isTrue();
        assertThat(alert.update(price("90.00"))).isFalse();
        assertThat(alert.update(price("101.00"))).isFalse();
        assertThat(alert.update(price("99.00"))).isTrue();
    }

    @Test
    void losingTheLastOfferRearmsTheAlert() {
        PriceAlert alert = alert(AlertCondition.PRICE_BELOW, "100.00", null);
        assertThat(alert.update(price("80.00"))).isTrue();
        assertThat(alert.update(null)).isFalse();
        assertThat(alert.update(price("80.00"))).isTrue();
    }

    @Test
    void percentDropIsMeasuredFromTheBaselineAndRoundedOnce() {
        PriceAlert alert = alert(AlertCondition.PERCENT_DROP, "12.50", "999.99");
        assertThat(alert.targetPrice()).isEqualByComparingTo("874.99"); // 874.99125
        assertThat(alert.update(price("875.00"))).isFalse();
        assertThat(alert.update(price("874.99"))).isTrue();
    }

    @Test
    void changingTheThresholdOrResumingLetsItFireAgain() {
        PriceAlert alert = alert(AlertCondition.PRICE_BELOW, "100.00", null);
        alert.update(price("80.00"));
        alert.changeThreshold(price("100.0"));
        assertThat(alert.update(price("80.00"))).isFalse(); // same amount, nothing changed
        alert.changeThreshold(price("90.00"));
        assertThat(alert.update(price("80.00"))).isTrue();
        alert.setActive(false);
        alert.setActive(true);
        assertThat(alert.update(price("80.00"))).isTrue();
    }
}
