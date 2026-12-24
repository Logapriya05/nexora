package com.nexora.ingestion;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.nexora.support.DatabaseLocks;
import com.nexora.support.PostgresIntegrationTest;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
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
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.ApplicationRunner;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.test.context.TestSecurityContextHolder;
import org.springframework.security.test.context.support.WithUserDetails;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

/**
 * CSV import end to end against PostgreSQL with the demo seed. Each test registers its own
 * source and deletes everything it created afterwards, so the seed-based catalog tests are unaffected.
 */
@PostgresIntegrationTest
@WithUserDetails("admin@nexora.local")
class IngestionApiIT {

    private static final String CSV = """
            external_id,store_name,title,brand,model,price,currency,availability,observed_at
            T-1,IT Store,"Annapoorna Mills Whole Wheat Atta (10 kg)",Annapoorna Mills,Whole Wheat Atta,27000.00,INR,IN_STOCK,2026-12-10T06:00:00Z
            T-1,IT Store,"Annapoorna Mills Whole Wheat Atta (10 kg)",Annapoorna Mills,Whole Wheat Atta,26500.00,INR,IN_STOCK,2026-12-12T06:00:00Z
            T-2,IT Store,Annapoorna Mills Whole Wheat Atta,Annapoorna Mills,Whole Wheat Atta,20000.00,INR,IN_STOCK,2026-12-12T06:00:00Z
            T-3,IT Store,Annapoorna Mills Whole Wheat Atta 25 kg,Annapoorna Mills,Whole Wheat Atta,30000.00,INR,IN_STOCK,2026-12-12T06:00:00Z
            T-4,IT Store,Broken row,Annapoorna Mills,Whole Wheat Atta,abc,INR,IN_STOCK,2026-12-12T06:00:00Z
            """;

    @Autowired
    MockMvc mvc;

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    MeterRegistry meters;

    @Autowired
    ObjectMapper json;

    @Autowired
    @Qualifier("interruptedJobRecovery")
    ApplicationRunner startupRecovery;

    @Autowired
    TransactionTemplate transaction;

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
        return importCsv(CSV);
    }

    private JsonNode importCsv(String content) throws Exception {
        MockMultipartFile file = new MockMultipartFile("file", "it.csv", "text/csv", content.getBytes(StandardCharsets.UTF_8));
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
        assertThat(first.get("status").asString()).isEqualTo("PARTIALLY_FAILED");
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
        // 10 kg row: linked to the 10 kg product (id 10), never the 5 kg one.
        mvc.perform(get("/api/v1/listings/" + listingId("T-1")))
                .andExpect(jsonPath("$.matchStatus").value("MATCHED"))
                .andExpect(jsonPath("$.productId").value(10))
                .andExpect(jsonPath("$.price").value(26500.00));
        // No size stated: held for review. 25 kg: no compatible product, stays unmatched.
        mvc.perform(get("/api/v1/listings/" + listingId("T-2"))).andExpect(jsonPath("$.matchStatus").value("NEEDS_REVIEW"));
        mvc.perform(get("/api/v1/listings/" + listingId("T-3"))).andExpect(jsonPath("$.matchStatus").value("PENDING"));

        // A reviewer cannot force a contradiction (25 kg onto the 5 kg product).
        mvc.perform(post("/api/v1/admin/match-reviews/" + listingId("T-3") + "/decision")
                        .contentType(MediaType.APPLICATION_JSON).content("{\"action\":\"APPROVE\",\"productId\":9}"))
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
        String approve = "{\"action\":\"APPROVE\",\"productId\":9,\"note\":\"checked\"}";
        mvc.perform(post("/api/v1/admin/match-reviews/" + listing + "/decision")
                        .contentType(MediaType.APPLICATION_JSON).content(approve))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.decision").value("APPROVED"));
        mvc.perform(get("/api/v1/listings/" + listing))
                .andExpect(jsonPath("$.matchStatus").value("MATCHED"))
                .andExpect(jsonPath("$.productId").value(9));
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
                    if exists (select 1 from listings where id = new.listing_id and title like '%25 kg%') then
                        raise exception 'refused by test' using errcode = 'check_violation';
                    end if;
                    return new;
                end $$""");
        JsonNode first;
        try {
            jdbc.execute("create trigger it_refuse_t3 before insert on match_decisions"
                    + " for each row execute function it_refuse_t3()");
            first = importCsv();
            assertThat(first.get("status").asString()).isEqualTo("PARTIALLY_FAILED");
            assertThat(first.get("recordsFailed").asInt()).isEqualTo(2);
            assertThat(first.get("listingsCreated").asInt()).isEqualTo(2);
            assertThat(jdbc.queryForList("select error_code from ingestion_errors where job_id = ? and retryable",
                    String.class, first.get("id").asLong())).containsExactly("DB_CONSTRAINT");
            assertThat(externalIds()).containsExactly("T-1", "T-2");
            assertThat(countObservations()).isEqualTo(3);
        } finally {
            jdbc.execute("drop function it_refuse_t3() cascade");
        }

        long firstId = first.get("id").asLong();
        assertThat(first.get("retryable").asBoolean()).isTrue();
        JsonNode retry = retry(firstId, 201);
        assertThat(retry.get("retryOfJobId").asLong()).isEqualTo(firstId);
        assertThat(retry.get("attempt").asInt()).isEqualTo(2);
        // What is left is a broken row that only a corrected file can fix, so the stored file is gone.
        assertThat(retry.get("retryable").asBoolean()).isFalse();
        assertThat(storedFiles()).isZero();
        retry(firstId, 409);
        retry(retry.get("id").asLong(), 409);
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
                JsonNode result = job.get(30, TimeUnit.SECONDS);
                assertThat(result.get("recordsSeen").asInt()).isEqualTo(5);
                // Only the broken row fails: a row that lost a race was retried inside the job.
                assertThat(result.get("recordsFailed").asInt()).isEqualTo(1);
            }
        }
        assertThat(externalIds()).containsExactly("T-1", "T-2", "T-3");
        assertThat(countObservations()).isEqualTo(4);
        assertThat(jdbc.queryForObject("select count(*) from stores where source_id = ?", Integer.class, sourceId)).isEqualTo(1);
    }

    /** Another transaction is storing a newer price at the moment an older one is imported. The newer one must stay. */
    @Test
    void anOlderPriceNeverReplacesANewerOneSavedAtTheSameTime() throws Exception {
        importCsv();
        long listing = listingId("T-2");
        String older = CSV.lines().findFirst().orElseThrow()
                + "\nT-2,IT Store,Annapoorna Mills Whole Wheat Atta,Annapoorna Mills,Whole Wheat Atta,222.00,INR,IN_STOCK,2026-12-14T06:00:00Z\n";
        SecurityContext admin = TestSecurityContextHolder.getContext();
        try (ExecutorService pool = Executors.newSingleThreadExecutor()) {
            Future<JsonNode> job = transaction.execute(tx -> {
                jdbc.update("update listings set current_price = 111, last_observed_at = '2026-12-15T06:00:00Z' where id = ?", listing);
                Future<JsonNode> started = pool.submit(() -> {
                    TestSecurityContextHolder.setContext(admin);
                    return importCsv(older);
                });
                DatabaseLocks.awaitWaiting(jdbc, 1);
                return started;
            });
            assertThat(job.get(30, TimeUnit.SECONDS).get("observationsCreated").asInt()).isEqualTo(1); // kept as history
        }
        assertThat(jdbc.queryForObject("select current_price from listings where id = ?", BigDecimal.class, listing))
                .isEqualByComparingTo("111");
    }

    /** One transaction around insert and cancel, so that the worker cannot take the job in between. */
    @Test
    void aWaitingJobCanBeCancelledOnceAndNeverRuns() throws Exception {
        Long job = transaction.execute(tx -> {
            Long id = jdbc.queryForObject("insert into ingestion_jobs (source_id, status, file_name) values (?, 'PENDING', 'it.csv')"
                    + " returning id", Long.class, sourceId);
            jdbc.update("insert into ingestion_payloads (job_id, content) values (?, ?)", id, CSV.getBytes(StandardCharsets.UTF_8));
            try {
                mvc.perform(post("/api/v1/admin/ingestion-jobs/" + id + "/cancel"))
                        .andExpect(status().isOk())
                        .andExpect(jsonPath("$.status").value("CANCELLED"))
                        .andExpect(jsonPath("$.retryable").value(false));
            } catch (Exception e) {
                throw new IllegalStateException(e);
            }
            return id;
        });
        mvc.perform(post("/api/v1/admin/ingestion-jobs/" + job + "/cancel")).andExpect(status().isConflict());
        assertThat(storedFiles()).isZero();
        assertThat(externalIds()).isEmpty();
        assertThat(jdbc.queryForList("select action from audit_events where entity_type = 'INGESTION_JOB' and entity_id = ?",
                String.class, job)).containsExactly("IMPORT_CANCELLED");

        long finished = importCsv().get("id").asLong();
        mvc.perform(post("/api/v1/admin/ingestion-jobs/" + finished + "/cancel")).andExpect(status().isConflict());
        mvc.perform(post("/api/v1/admin/ingestion-jobs/999999999/cancel")).andExpect(status().isNotFound());
    }

    @Test
    void aWrongMatchCanBeMovedToAnotherProduct() throws Exception {
        importCsv();
        long listing = listingId("T-2"); // no size stated, so it fits both sizes
        decide(listing, "REASSIGN", 9, 409); // not decided yet
        decide(listing, "APPROVE", 9, 200);
        decide(listing, "REASSIGN", 9, 409); // already there
        decide(listing, "REASSIGN", 10, 200);
        mvc.perform(get("/api/v1/listings/" + listing))
                .andExpect(jsonPath("$.matchStatus").value("MATCHED"))
                .andExpect(jsonPath("$.productId").value(10));
        decide(listingId("T-1"), "REASSIGN", 9, 409); // 10 kg is not 5 kg
        assertThat(jdbc.queryForList("select decision from match_decisions where listing_id = ? order by id",
                String.class, listing)).containsExactly("NEEDS_REVIEW", "APPROVED", "REASSIGNED");
        assertThat(jdbc.queryForObject("select metadata ->> 'fromProductId' from audit_events where action = 'MATCH_REASSIGNED'"
                + " and entity_id = ?", String.class, listing)).isEqualTo("9");

        long unmatched = listingId("T-3");
        decide(unmatched, "REJECT", null, 200);
        mvc.perform(get("/api/v1/admin/match-reviews").param("status", "REJECTED").param("size", "50"))
                .andExpect(jsonPath("$.content[?(@.listingId == " + unmatched + ")]").exists());
        importCsv(); // importing again never undoes a person's decision
        mvc.perform(get("/api/v1/listings/" + listing)).andExpect(jsonPath("$.productId").value(10));
        mvc.perform(get("/api/v1/listings/" + unmatched)).andExpect(jsonPath("$.matchStatus").value("REJECTED"));
    }

    private void decide(long listing, String action, Integer productId, int expectedStatus) throws Exception {
        mvc.perform(post("/api/v1/admin/match-reviews/" + listing + "/decision").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"action\":\"" + action + "\",\"productId\":" + productId + "}"))
                .andExpect(status().is(expectedStatus));
    }

    @Test
    void interruptedJobIsFailedAtStartupAndCanBeRetried() throws Exception {
        Long job = jdbc.queryForObject("insert into ingestion_jobs (source_id, status, file_name, started_at)"
                + " values (?, 'RUNNING', 'it.csv', now() - interval '1 day')"
                + " returning id", Long.class, sourceId);
        jdbc.update("insert into ingestion_payloads (job_id, content) values (?, ?)", job, CSV.getBytes(StandardCharsets.UTF_8));

        Long current = jdbc.queryForObject("insert into ingestion_jobs (source_id, status) values (?, 'RUNNING') returning id",
                Long.class, sourceId);

        startupRecovery.run(null);

        mvc.perform(get("/api/v1/admin/ingestion-jobs/" + current)).andExpect(jsonPath("$.status").value("RUNNING"));

        mvc.perform(get("/api/v1/admin/ingestion-jobs/" + job))
                .andExpect(jsonPath("$.status").value("FAILED"))
                .andExpect(jsonPath("$.retryable").value(true));
        assertThat(retry(job, 201).get("listingsCreated").asInt()).isEqualTo(3);
    }

    /** What a database outage does to an import: it breaks off, and even that cannot be saved at first. */
    @Test
    void aJobWhoseEndCannotBeSavedIsFailedLaterWithoutARestart() throws Exception {
        jdbc.execute("""
                create function it_no_job_updates() returns trigger language plpgsql as $$
                begin raise exception 'jobs cannot be saved'; end $$""");
        long job;
        try {
            jdbc.execute("create trigger it_no_job_updates before update on ingestion_jobs for each row"
                    + " when (old.source_id = " + sourceId + ") execute function it_no_job_updates()");
            mvc.perform(multipart("/api/v1/admin/ingestion-jobs").file(new MockMultipartFile("file", "it.csv", "text/csv",
                    CSV.getBytes(StandardCharsets.UTF_8))).param("sourceId", String.valueOf(sourceId)))
                    .andExpect(status().isInternalServerError());
            job = jdbc.queryForObject("select id from ingestion_jobs where source_id = ?", Long.class, sourceId);
            assertThat(jobStatus(job)).isEqualTo("RUNNING");
        } finally {
            jdbc.execute("drop function it_no_job_updates() cascade");
        }
        await().atMost(Duration.ofSeconds(20)).until(() -> jobStatus(job).equals("FAILED"));
        assertThat(externalIds()).containsExactly("T-1", "T-2", "T-3"); // saved before the end, and kept
        assertThat(retry(job, 201).get("recordsDuplicate").asInt()).isEqualTo(4);
    }

    private String jobStatus(long job) {
        return jdbc.queryForObject("select status from ingestion_jobs where id = ?", String.class, job);
    }

    @Test
    void pausedSourceRefusesImportsAndRetriesUntilResumed() throws Exception {
        Long job = jdbc.queryForObject("insert into ingestion_jobs (source_id, status, retryable) values (?, 'FAILED', true)"
                + " returning id", Long.class, sourceId);
        jdbc.update("insert into ingestion_payloads (job_id, content) values (?, ?)", job, CSV.getBytes(StandardCharsets.UTF_8));
        setStatus("PAUSED");
        retry(job, 409);
        MockMultipartFile file = new MockMultipartFile("file", "it.csv", "text/csv", CSV.getBytes(StandardCharsets.UTF_8));
        mvc.perform(multipart("/api/v1/admin/ingestion-jobs").file(file).param("sourceId", "" + sourceId))
                .andExpect(status().isConflict());
        setStatus("ACTIVE");
        setStatus("ACTIVE");
        retry(job, 201);
        assertThat(jdbc.queryForList("select action from audit_events where entity_type = 'SOURCE' and entity_id = ? order by id",
                String.class, sourceId)).containsExactly("SOURCE_CREATED", "SOURCE_PAUSED", "SOURCE_RESUMED");
    }

    @Test
    void sourceHealthCountsListingsByFreshness() throws Exception {
        importCsv();
        jdbc.update("update listings set last_observed_at = now() where id = ?", listingId("T-1"));
        jdbc.update("update listings set last_observed_at = now() - interval '3 days' where id = ?", listingId("T-2"));
        jdbc.update("update listings set last_observed_at = now() - interval '30 days' where id = ?", listingId("T-3"));
        String mine = "$[?(@.id == " + sourceId + ")]";
        mvc.perform(get("/api/v1/admin/sources/health"))
                .andExpect(status().isOk())
                .andExpect(jsonPath(mine + ".listings").value(3))
                .andExpect(jsonPath(mine + ".fresh").value(1))
                .andExpect(jsonPath(mine + ".aging").value(1))
                .andExpect(jsonPath(mine + ".stale").value(1))
                .andExpect(jsonPath(mine + ".freshness").value("FRESH"))
                .andExpect(jsonPath(mine + ".lastJobStatus").value("PARTIALLY_FAILED"));
        mvc.perform(get("/actuator/metrics/nexora.listings.stale"))
                .andExpect(jsonPath("$.measurements[0].value").value(org.hamcrest.Matchers.greaterThanOrEqualTo(1.0)));
    }

    @Test
    void importCountsMatcherDecisionsAndNewPrices() throws Exception {
        double decisions = total("nexora.matching.decisions");
        double prices = total("nexora.ingestion.observations");
        importCsv();
        importCsv(); // all duplicates: no new decision and no new price
        assertThat(total("nexora.matching.decisions") - decisions).isEqualTo(jdbc.queryForObject("select count(*) from"
                + " match_decisions d join listings l on l.id = d.listing_id join source_products p on p.id = l.source_product_id"
                + " where p.source_id = ?", Double.class, sourceId)).isPositive();
        assertThat(total("nexora.ingestion.observations") - prices).isEqualTo(countObservations());
        assertThat(meters.get("nexora.ingestion.queue").gauge().value()).isNotNegative();
    }

    private double total(String counter) {
        return meters.find(counter).counters().stream().mapToDouble(Counter::count).sum();
    }

    private JsonNode retry(long jobId, int expectedStatus) throws Exception {
        return json.readTree(mvc.perform(post("/api/v1/admin/ingestion-jobs/" + jobId + "/retry"))
                .andExpect(status().is(expectedStatus)).andReturn().getResponse().getContentAsString());
    }

    private void setStatus(String value) throws Exception {
        mvc.perform(patch("/api/v1/admin/sources/" + sourceId).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"" + value + "\"}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.status").value(value));
    }

    private int storedFiles() {
        return jdbc.queryForObject("select count(*) from ingestion_payloads p join ingestion_jobs j on j.id = p.job_id"
                + " where j.source_id = ?", Integer.class, sourceId);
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
