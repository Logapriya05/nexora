package com.nexora.ingestion.adapter;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;
import org.junit.jupiter.api.Test;

class CsvSourceAdapterTest {

    private static final String HEADER = "external_id,store_name,title,brand,price,currency,availability,observed_at\n";

    private static List<SourceRecord> read(String csv, int maxRows) throws Exception {
        return new CsvSourceAdapter(maxRows).read(new ByteArrayInputStream(csv.getBytes(StandardCharsets.UTF_8)));
    }

    @Test
    void readsQuotedFieldsWithCommasQuotesAndLineBreaks() throws Exception {
        List<SourceRecord> records = read(HEADER
                + "A1,Shop,\"Phone (Black, 128 GB)\",Brand,10.00,INR,IN_STOCK,2026-12-20T00:00:00Z\r\n"
                + "A2,Shop,\"Say \"\"hi\"\"\nsecond line\",Brand,10.00,INR,IN_STOCK,2026-12-20T00:00:00Z\n", 10);
        assertThat(records).hasSize(2);
        assertThat(records.get(0).field("title")).isEqualTo("Phone (Black, 128 GB)");
        assertThat(records.get(1).field("title")).isEqualTo("Say \"hi\"\nsecond line");
        assertThat(records.get(0).rowNumber()).isEqualTo(2);
        assertThat(records.get(1).rowNumber()).isEqualTo(3);
        assertThat(records.get(1).recordKey()).isEqualTo("A2");
    }

    @Test
    void headerIsCaseInsensitiveAndBomIsIgnored() throws Exception {
        List<SourceRecord> records = read("\uFEFF" + HEADER.toUpperCase()
                + "A1,Shop,T,B,1,INR,IN_STOCK,2026-12-20T00:00:00Z\n", 10);
        assertThat(records.get(0).field("external_id")).isEqualTo("A1");
    }

    @Test
    void blankCellsBecomeNullAndBlankLinesAreSkipped() throws Exception {
        List<SourceRecord> records = read(HEADER + "\nA1,  Shop ,T,B,1,INR,,2026-12-20T00:00:00Z\n\n", 10);
        assertThat(records).hasSize(1);
        assertThat(records.get(0).field("store_name")).isEqualTo("Shop");
        assertThat(records.get(0).field("availability")).isNull();
    }

    @Test
    void wrongFieldCountIsARowErrorNotAFileError() throws Exception {
        List<SourceRecord> records = read(HEADER + "A1,Shop,T\nA2,Shop,T,B,1,INR,IN_STOCK,2026-12-20T00:00:00Z\n", 10);
        assertThat(records.get(0).parseError()).contains("expected 8 fields but found 3");
        assertThat(records.get(0).recordKey()).isEqualTo("A1");
        assertThat(records.get(1).parseError()).isNull();
    }

    @Test
    void anotherEncodingFailsTheFileInsteadOfDamagingTheText() {
        byte[] latin1 = (HEADER + "A1,Café,T,B,1,INR,IN_STOCK,2026-12-20T00:00:00Z\n").getBytes(StandardCharsets.ISO_8859_1);
        assertThatThrownBy(() -> new CsvSourceAdapter(10).read(new ByteArrayInputStream(latin1)))
                .isInstanceOf(SourceFormatException.class).hasMessageContaining("not UTF-8");
    }

    @Test
    void missingRequiredColumnsFailTheFile() {
        assertThatThrownBy(() -> read("external_id,title\nA1,T\n", 10))
                .isInstanceOf(SourceFormatException.class)
                .hasMessageContaining("brand").hasMessageContaining("price");
    }

    @Test
    void unterminatedQuoteFailsTheFile() {
        assertThatThrownBy(() -> read(HEADER + "A1,Shop,\"broken,B,1,INR,IN_STOCK,x\n", 10))
                .isInstanceOf(SourceFormatException.class)
                .hasMessageContaining("line 2");
    }

    @Test
    void rowLimitIsEnforced() {
        String row = "A1,Shop,T,B,1,INR,IN_STOCK,2026-12-20T00:00:00Z\n";
        assertThatThrownBy(() -> read(HEADER + row + row + row, 2))
                .isInstanceOf(SourceFormatException.class)
                .hasMessageContaining("limit is 2");
    }

    @Test
    void emptyFileFails() {
        assertThatThrownBy(() -> read("", 10)).isInstanceOf(SourceFormatException.class);
    }
}
