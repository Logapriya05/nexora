package com.nexora.normalization;

import static org.assertj.core.api.Assertions.assertThat;

import com.nexora.normalization.Barcode.Parsed;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class BarcodeTest {

    @Test
    void everyLengthOfANumberIsStoredTheSame() {
        assertThat(Barcode.parse("036000291452")).isEqualTo(new Parsed(true, "00036000291452"));
        assertThat(Barcode.parse("0036000291452")).isEqualTo(new Parsed(true, "00036000291452"));
        assertThat(Barcode.parse(" 0-36000-29145-2 ")).isEqualTo(new Parsed(true, "00036000291452"));
        assertThat(Barcode.parse("96385074").gtin()).isEqualTo("00000096385074");
    }

    @ParameterizedTest
    @ValueSource(strings = {"036000291453", "063000291452", "8.90E+12", "36000291452", "abc", "", "00000000"})
    void aMistypedNumberIsNotValid(String raw) {
        assertThat(Barcode.parse(raw)).isEqualTo(new Parsed(false, null));
    }

    @ParameterizedTest
    @ValueSource(strings = {"2001234000000", "20000004"})
    void aNumberAShopGaveItselfSaysNothingAboutTheProduct(String raw) {
        assertThat(Barcode.parse(raw)).isEqualTo(new Parsed(true, null));
    }
}
