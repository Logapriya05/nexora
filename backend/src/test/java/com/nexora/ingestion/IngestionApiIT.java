package com.nexora.ingestion;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.nexora.support.PostgresIntegrationTest;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.test.context.TestSecurityContextHolder;
import org.springframework.security.test.context.support.WithUserDetails;
import org.springframework.test.web.servlet.MockMvc;

/**
 * CSV import end to end against PostgreSQL with the demo seed. Each test registers its own
 * source and deletes everything it created afterwards, so the seed-based catalog tests are unaffected.
 */
@PostgresIntegrationTest
@WithUserDetails("admin@nexora.local")
class IngestionApiIT {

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
        assertThat(countObservations()).isEqualTo(4);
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

    @Test
    void approvedMatchIsLinkedAuditedAndCannotBeDecidedTwice() throws Exception {
        importCsv();
        long listing = listingId("T-2");
        String approve = "{\"action\":\"APPROVE\",\"productId\":1,\"note\":\"checked\"}";
        mvc.perform(post("/api/v1/admin/match-reviews/" + listing + "/decision")
                        .contentType(MediaType.APPLICATION_JSON).content(approve))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.decision").value("APPROVED"));
        mvc.perform(get("/api/v1/listings/" + listing))
                .andExpect(jsonPath("$.matchStatus").value("MATCHED"))
                .andExpect(jsonPath("$.productId").value(1));
        mvc.perform(post("/api/v1/admin/match-reviews/" + listing + "/decision")
                        .contentType(MediaType.APPLICATION_JSON).content(approve))
                .andExpect(status().isConflict());
        assertThat(jdbc.queryForList("select decision from match_decisions where listing_id = ? order by id",
                String.class, listing)).containsExactly("NEEDS_REVIEW", "APPROVED");
    }

    /**
     * The match decision is the last write of a row's transaction. A trigger makes the database refuse it for T-3,
     * so everything written before it for that row must disappear, while the other rows stay committed.
     */
    @Test
    void failedRowRollsBackCompletelyAndARerunOnlyAddsWhatWasMissing() throws Exception {
        jdbc.execute("""
                create function it_refuse_t3() returns trigger language plpgsql as $$
                begin
                    if exists (select 1 from listings where id = new.listing_id and title like '%512GB%') then
                        raise exception 'refused by test' using errcode = 'check_violation';
                    end if;
                    return new;
                end $$""");
        try {
            jdbc.execute("create trigger it_refuse_t3 before insert on match_decisions"
                    + " for each row execute function it_refuse_t3()");
            JsonNode first = importCsv();
            assertThat(first.get("status").asText()).isEqualTo("PARTIALLY_FAILED");
            assertThat(first.get("recordsFailed").asInt()).isEqualTo(2);
            assertThat(first.get("listingsCreated").asInt()).isEqualTo(2);
            assertThat(jdbc.queryForList("select error_code from ingestion_errors where job_id = ? and retryable",
                    String.class, first.get("id").asLong())).containsExactly("DB_CONSTRAINT");
            assertThat(externalIds()).containsExactly("T-1", "T-2");
            assertThat(countObservations()).isEqualTo(3);
        } finally {
            jdbc.execute("drop function it_refuse_t3() cascade");
        }

        JsonNode retry = importCsv();
        assertThat(retry.get("listingsCreated").asInt()).isEqualTo(1);
        assertThat(retry.get("observationsCreated").asInt()).isEqualTo(1);
        assertThat(retry.get("recordsDuplicate").asInt()).isEqualTo(3);
        assertThat(externalIds()).containsExactly("T-1", "T-2", "T-3");
        assertThat(countObservations()).isEqualTo(4);
    }

    /** Unique keys, not luck, keep parallel imports of one file from duplicating anything. */
    @Test
    void concurrentImportsOfTheSameFileNeverDuplicate() throws Exception {
        int parallel = 3;
        SecurityContext admin = TestSecurityContextHolder.getContext();
        CountDownLatch go = new CountDownLatch(1);
        try (ExecutorService pool = Executors.newFixedThreadPool(parallel)) {
            List<Future<JsonNode>> jobs = new ArrayList<>();
            for (int i = 0; i < parallel; i++) {
                jobs.add(pool.submit(() -> {
                    TestSecurityContextHolder.setContext(admin); // thread-local, so set it in each worker
                    go.await();
                    return importCsv();
                }));
            }
            go.countDown();
            for (Future<JsonNode> job : jobs) {
                assertThat(job.get(30, TimeUnit.SECONDS).get("recordsSeen").asInt()).isEqualTo(5);
            }
        }
        // A row that lost the race is reported as retryable; the promised re-run must settle it.
        importCsv();
        assertThat(externalIds()).containsExactly("T-1", "T-2", "T-3");
        assertThat(countObservations()).isEqualTo(4);
        assertThat(jdbc.queryForObject("select count(*) from stores where source_id = ?", Integer.class, sourceId)).isEqualTo(1);
    }

    private List<String> externalIds() {
        return jdbc.queryForList("select sp.external_product_id from listings l join source_products sp"
                + " on sp.id = l.source_product_id where sp.source_id = ? order by 1", String.class, sourceId);
    }

    private int countObservations() {
        return jdbc.queryForObject("select count(*) from price_observations o join listings l on l.id = o.listing_id"
                + " join source_products sp on sp.id = l.source_product_id where sp.source_id = ?", Integer.class, sourceId);
    }
}
