package com.nexora.ingestion;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.nio.charset.StandardCharsets;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.MockMvc;

/**
 * CSV import end to end against PostgreSQL with the demo seed. Each test registers its own
 * source and deletes everything it created afterwards, so the seed-based catalog tests are unaffected.
 * Runs only when NEXORA_IT_DB=true.
 */
@SpringBootTest
@AutoConfigureMockMvc
@EnabledIfEnvironmentVariable(named = "NEXORA_IT_DB", matches = "true")
class IngestionApiIntegrationTest {

    private static final String CSV = """
            external_id,store_name,title,brand,model,price,currency,availability,observed_at
            T-1,IT Store,"Novatek X2 (Black, 256 GB)",Novatek,X2,27000.00,INR,IN_STOCK,2026-12-10T06:00:00Z
            T-1,IT Store,"Novatek X2 (Black, 256 GB)",Novatek,X2,26500.00,INR,IN_STOCK,2026-12-12T06:00:00Z
            T-2,IT Store,Novatek X2 Black,Novatek,X2,20000.00,INR,IN_STOCK,2026-12-12T06:00:00Z
            T-3,IT Store,Novatek X2 512GB Black,Novatek,X2,30000.00,INR,IN_STOCK,2026-12-12T06:00:00Z
            T-4,IT Store,Broken row,Novatek,X2,abc,INR,IN_STOCK,2026-12-12T06:00:00Z
            """;

    @Autowired
    MockMvc mvc;

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    ObjectMapper json;

    long sourceId;

    @BeforeEach
    void createSource() throws Exception {
        String body = "{\"name\":\"IT source " + UUID.randomUUID() + "\",\"sourceType\":\"CSV\"}";
        String response = mvc.perform(post("/api/v1/admin/sources").contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        sourceId = json.readTree(response).get("id").asLong();
    }

    @AfterEach
    void deleteEverythingThisTestCreated() {
        String listingIds = "select l.id from listings l join source_products sp on sp.id = l.source_product_id where sp.source_id = ?";
        jdbc.update("delete from match_decisions where listing_id in (" + listingIds + ")", sourceId);
        jdbc.update("delete from price_observations where listing_id in (" + listingIds + ")", sourceId);
        jdbc.update("delete from listings where id in (" + listingIds + ")", sourceId);
        jdbc.update("delete from source_products where source_id = ?", sourceId);
        jdbc.update("delete from stores where source_id = ?", sourceId);
        jdbc.update("delete from ingestion_jobs where source_id = ?", sourceId);
        jdbc.update("delete from sources where id = ?", sourceId);
    }

    private JsonNode importCsv() throws Exception {
        MockMultipartFile file = new MockMultipartFile("file", "it.csv", "text/csv", CSV.getBytes(StandardCharsets.UTF_8));
        String response = mvc.perform(multipart("/api/v1/admin/ingestion-jobs").file(file).param("sourceId", String.valueOf(sourceId)))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        return json.readTree(response);
    }

    private Long listingId(String externalId) {
        return jdbc.queryForObject("select l.id from listings l join source_products sp on sp.id = l.source_product_id"
                + " where sp.source_id = ? and sp.external_product_id = ?", Long.class, sourceId, externalId);
    }

    @Test
    void importIsPartialOnBadRowsAndIdempotentOnRerun() throws Exception {
        JsonNode first = importCsv();
        assertThat(first.get("status").asText()).isEqualTo("PARTIALLY_FAILED");
        assertThat(first.get("recordsSeen").asInt()).isEqualTo(5);
        assertThat(first.get("recordsFailed").asInt()).isEqualTo(1);
        assertThat(first.get("listingsCreated").asInt()).isEqualTo(3);
        assertThat(first.get("observationsCreated").asInt()).isEqualTo(4);

        mvc.perform(get("/api/v1/admin/ingestion-jobs/" + first.get("id").asLong() + "/errors"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[0].errorCode").value("INVALID_AMOUNT"))
                .andExpect(jsonPath("$.content[0].sourceRecordKey").value("T-4"))
                .andExpect(jsonPath("$.content[0].rowNumber").value(6));

        JsonNode second = importCsv();
        assertThat(second.get("listingsCreated").asInt()).isZero();
        assertThat(second.get("observationsCreated").asInt()).isZero();
        assertThat(second.get("recordsDuplicate").asInt()).isEqualTo(4);
        Integer observations = jdbc.queryForObject("select count(*) from price_observations o join listings l on l.id = o.listing_id"
                + " join source_products sp on sp.id = l.source_product_id where sp.source_id = ?", Integer.class, sourceId);
        assertThat(observations).isEqualTo(4);
    }

    @Test
    void variantsAreMatchedConservatively() throws Exception {
        importCsv();
        // 256 GB row: linked to the 256 GB product (id 2), never the 128 GB one.
        mvc.perform(get("/api/v1/listings/" + listingId("T-1")))
                .andExpect(jsonPath("$.matchStatus").value("MATCHED"))
                .andExpect(jsonPath("$.productId").value(2))
                .andExpect(jsonPath("$.price").value(26500.00));
        // No storage stated: held for review. 512 GB: no compatible product, stays unmatched.
        mvc.perform(get("/api/v1/listings/" + listingId("T-2"))).andExpect(jsonPath("$.matchStatus").value("NEEDS_REVIEW"));
        mvc.perform(get("/api/v1/listings/" + listingId("T-3"))).andExpect(jsonPath("$.matchStatus").value("PENDING"));

        // A reviewer cannot force a contradiction (512 GB onto the 128 GB product).
        mvc.perform(post("/api/v1/admin/match-reviews/" + listingId("T-3") + "/decision")
                        .contentType(MediaType.APPLICATION_JSON).content("{\"action\":\"APPROVE\",\"productId\":1}"))
                .andExpect(status().isConflict());
        mvc.perform(post("/api/v1/admin/match-reviews/" + listingId("T-2") + "/decision")
                        .contentType(MediaType.APPLICATION_JSON).content("{\"action\":\"REJECT\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.decision").value("REJECTED"));
    }

    @Test
    void priceHistoryReportsChangeWithDecimals() throws Exception {
        importCsv();
        mvc.perform(get("/api/v1/listings/" + listingId("T-1") + "/price-history")
                        .param("from", "2026-12-01T00:00:00Z").param("to", "2026-12-20T00:00:00Z"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.points.length()").value(2))
                .andExpect(jsonPath("$.summary.change.amount").value(-500.00))
                .andExpect(jsonPath("$.summary.change.percent").value(-1.85))
                .andExpect(jsonPath("$.summary.priceDrops").value(1));
    }

    @Test
    void historyWindowIsBounded() throws Exception {
        importCsv();
        mvc.perform(get("/api/v1/listings/" + listingId("T-1") + "/price-history")
                        .param("from", "2024-01-01T00:00:00Z").param("to", "2026-12-20T00:00:00Z"))
                .andExpect(status().isBadRequest());
    }
}
