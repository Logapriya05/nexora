package com.nexora.catalog.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.nexora.catalog.api.CatalogDtos.UnitPriceDto;
import java.math.BigDecimal;
import java.util.Map;
import org.junit.jupiter.api.Test;

class PackSizeTest {

    @Test
    void describesSizesAsPeopleWriteThem() {
        assertThat(PackSize.describe(Map.of("storage_gb", "256", "color", "black"))).isEqualTo("256 GB, black");
        assertThat(PackSize.describe(Map.of("storage_gb", "1024"))).isEqualTo("1 TB");
        assertThat(PackSize.describe(Map.of("net_weight_g", "500"))).isEqualTo("500 g");
        assertThat(PackSize.describe(Map.of("net_weight_g", "1500"))).isEqualTo("1.5 kg");
        assertThat(PackSize.describe(Map.of("volume_ml", "10000"))).isEqualTo("10 L");
        assertThat(PackSize.describe(Map.of("pack_count", "12"))).isEqualTo("12 pieces");
        assertThat(PackSize.describe(Map.of())).isEmpty();
    }

    @Test
    void unitPriceIsPerKiloLitreOrPiece() {
        assertThat(unitPrice("60", Map.of("net_weight_g", "250"))).isEqualTo(new UnitPriceDto(new BigDecimal("240.00"), "kg"));
        assertThat(unitPrice("140", Map.of("volume_ml", "2000"))).isEqualTo(new UnitPriceDto(new BigDecimal("70.00"), "litre"));
        assertThat(unitPrice("80", Map.of("pack_count", "12"))).isEqualTo(new UnitPriceDto(new BigDecimal("6.67"), "piece"));
    }

    @Test
    void noUnitPriceWhenItWouldMislead() {
        assertThat(unitPrice("100", Map.of("storage_gb", "128"))).isNull();
        // four packs of 500 g: whether the weight is per pack is not known
        assertThat(unitPrice("100", Map.of("pack_count", "4", "net_weight_g", "500"))).isNull();
    }

    private static UnitPriceDto unitPrice(String price, Map<String, String> attributes) {
        return PackSize.unitPrice(new BigDecimal(price), attributes);
    }
}
