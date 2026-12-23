package com.nexora.common.csv;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class CsvWriterTest {

    @ParameterizedTest
    @ValueSource(strings = {"=HYPERLINK(\"http://evil.example\")", "+1+1", "-2+3", "@SUM(A1)", "\t=1", "\r=1", "  =1"})
    void textThatStartsLikeAFormulaBecomesText(String text) {
        assertThat(new CsvWriter().row(text).toString()).isEqualTo("\uFEFF\"'" + text.replace("\"", "\"\"") + "\"\r\n");
    }

    @Test
    void quotesCommasAndLineBreaksStayInTheirCell() {
        assertThat(new CsvWriter().row("a, \"b\"\nc", "Café = nice").toString()).isEqualTo("\uFEFF\"a, \"\"b\"\"\nc\",\"Café = nice\"\r\n");
    }

    @Test
    void numbersStayNumbersAndNothingStaysEmpty() {
        assertThat(new CsvWriter().row(new BigDecimal("-1E+3"), null, new BigDecimal("9.50")).row().toString())
                .isEqualTo("\uFEFF-1000,,9.50\r\n\r\n");
    }
}
