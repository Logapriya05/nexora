package com.nexora.ingestion.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.nexora.mockseller.MockSellerController;
import com.nexora.support.FakeSellerServer;
import com.nexora.support.FakeSellerServer.Answer;
import com.nexora.support.PostgresIntegrationTest;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.test.context.support.WithUserDetails;
import org.springframework.test.web.servlet.MockMvc;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

/** The queue, the worker and network retries, with the real mock-seller data behind a real HTTP server. */
@PostgresIntegrationTest
@WithUserDetails("admin@nexora.local")
class SourceFetchIT {

    private static final String JOBS = "/api/v1/admin/ingestion-jobs";

    @Autowired
    MockMvc mvc;

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    ObjectMapper json;

    @Autowired
    FakeSellerServer seller;

    @Autowired
    MockSellerController mockSeller;

    @Autowired
    IngestionJobRecorder recorder;

    long sourceId;

    @BeforeEach
    void useTheMockSellersData() {
        sourceId = jdbc.queryForObject("select id from sources where fetcher = 'mock-seller'", Long.class);
        seller.answer(n -> page(n - 1));
    }

    /** What the mock seller answers for a page. */
    private Answer page(int page) {
        try {
            return Answer.json(json.writeValueAsString(mockSeller.products(page).getBody()));
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    @AfterEach
    void cleanUp() {
        jdbc.update("update sources set status = 'ACTIVE' where id = ?", sourceId);
        await().pollInSameThread().until(() -> jdbc.queryForObject("select count(*) from ingestion_jobs where source_id = ?"
                + " and status in ('PENDING', 'RUNNING')", Integer.class, sourceId) == 0);
        String listings = "select l.id from listings l join source_products sp on sp.id = l.source_product_id where sp.source_id = ?";
        jdbc.update("delete from match_decisions where listing_id in (" + listings + ")", sourceId);
        jdbc.update("delete from price_observations where listing_id in (" + listings + ")", sourceId);
        jdbc.update("delete from listings where id in (" + listings + ")", sourceId);
        jdbc.update("delete from source_products where source_id = ?", sourceId);
        jdbc.update("delete from stores where source_id = ?", sourceId);
        jdbc.update("update ingestion_jobs set retry_of_job_id = null where source_id = ?", sourceId);
        jdbc.update("delete from ingestion_jobs where source_id = ?", sourceId);
    }

    private JsonNode fetch(int expectedStatus) throws Exception {
        return json.readTree(mvc.perform(post(JOBS).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"sourceId\":" + sourceId + "}"))
                .andExpect(status().is(expectedStatus)).andReturn().getResponse().getContentAsString());
    }

    private JsonNode finished(JsonNode job) throws Exception {
        assertThat(job.get("status").asString()).isEqualTo("PENDING");
        String path = JOBS + "/" + job.get("id").asLong();
        await().pollInSameThread().atMost(Duration.ofSeconds(20)).until(() -> !List.of("PENDING", "RUNNING").contains(read(path).get("status").asString()));
        return read(path);
    }

    private JsonNode read(String path) throws Exception {
        return json.readTree(mvc.perform(get(path)).andExpect(status().isOk()).andReturn().getResponse().getContentAsString());
    }

    @Test
    void readsAllPagesThroughTheSamePipelineAsFiles() throws Exception {
        JsonNode job = finished(fetch(202));
        assertThat(job.get("status").asString()).isEqualTo("COMPLETED");
        assertThat(job.get("kind").asString()).isEqualTo("FETCH");
        assertThat(job.get("listingsCreated").asInt()).isEqualTo(9);
        assertThat(jdbc.queryForList("select sp.external_product_id || ' ' || l.match_status || coalesce(' ' || l.canonical_product_id, '')"
                + " from listings l join source_products sp on sp.id = l.source_product_id where sp.source_id = ? order by 1",
                String.class, sourceId)).containsExactly("MS-201 MATCHED 9", "MS-202 MATCHED 10", "MS-203 MATCHED 11",
                "MS-204 MATCHED 12", "MS-205 MATCHED 15", "MS-206 MATCHED 6", "MS-207 MATCHED 8", "MS-208 NEEDS_REVIEW",
                "MS-209 PENDING");

        seller.answer(n -> page(n - 1));
        assertThat(finished(fetch(202)).get("listingsCreated").asInt()).isZero();
    }

    @Test
    void temporaryFailuresAreRetriedWithinTheJob() throws Exception {
        seller.answer(n -> switch (n) {
            case 1 -> Answer.status(503);
            case 3 -> new Answer(429, "", Map.of("Retry-After", "0"));
            case 2 -> page(0);
            default -> page(n - 3);
        });
        JsonNode job = finished(fetch(202));
        assertThat(job.get("status").asString()).isEqualTo("COMPLETED");
        assertThat(job.get("listingsCreated").asInt()).isEqualTo(9);
        assertThat(seller.requests()).isEqualTo(5);
    }

    @Test
    void aSourceThatStaysDownFailsTheJobSavesNothingAndCanBeRetriedLater() throws Exception {
        seller.answer(n -> n == 1 ? page(0) : Answer.status(503));
        JsonNode job = finished(fetch(202));
        assertThat(job.get("status").asString()).isEqualTo("FAILED");
        assertThat(job.get("retryable").asBoolean()).isTrue();
        assertThat(seller.requests()).isEqualTo(5); // page 0 once, page 1 four times
        JsonNode error = read(JOBS + "/" + job.get("id").asLong() + "/errors").get("content").get(0);
        assertThat(error.get("errorCode").asString()).isEqualTo("SOURCE_UNAVAILABLE");
        assertThat(error.get("attemptCount").asInt()).isEqualTo(4);
        assertThat(jdbc.queryForObject("select count(*) from source_products where source_id = ?", Integer.class, sourceId)).isZero();

        seller.answer(n -> page(n - 1));
        JsonNode retry = json.readTree(mvc.perform(post(JOBS + "/" + job.get("id").asLong() + "/retry"))
                .andExpect(status().isAccepted()).andReturn().getResponse().getContentAsString());
        assertThat(finished(retry).get("listingsCreated").asInt()).isEqualTo(9);
    }

    @Test
    void aRefusalIsNotRetried() throws Exception {
        seller.answer(n -> Answer.status(403));
        JsonNode job = finished(fetch(202));
        assertThat(job.get("retryable").asBoolean()).isFalse();
        assertThat(seller.requests()).isEqualTo(1);
    }

    @Test
    void queuedJobsWaitWhileTheirSourceIsPausedAndOnlyOneFetchIsQueued() throws Exception {
        jdbc.update("update sources set status = 'PAUSED' where id = ?", sourceId);
        fetch(409);
        long job = jdbc.queryForObject("insert into ingestion_jobs (source_id, status, kind) values (?, 'PENDING', 'FETCH')"
                + " returning id", Long.class, sourceId);
        await().pollInSameThread().during(Duration.ofMillis(500)).atMost(Duration.ofSeconds(2))
                .until(() -> read(JOBS + "/" + job).get("status").asString().equals("PENDING"));
        assertThat(recorder.queueDueFetches(Duration.ofHours(1))).isZero();
        jdbc.update("update sources set status = 'ACTIVE' where id = ?", sourceId);
        await().pollInSameThread().until(() -> read(JOBS + "/" + job).get("status").asString().equals("COMPLETED"));
    }

    @Test
    void scheduledFetchesAreQueuedOnlyWhenDue() {
        assertThat(recorder.queueDueFetches(Duration.ofHours(1))).isEqualTo(1);
        assertThat(recorder.queueDueFetches(Duration.ofHours(1))).isZero();
    }

    @Test
    void aSourceWithoutAnApiCannotBeFetched() throws Exception {
        mvc.perform(post(JOBS).contentType(MediaType.APPLICATION_JSON).content("{\"sourceId\":1}")).andExpect(status().isConflict());
    }

    @Test
    void uploadsCanBeQueuedToo() throws Exception {
        String csv = "external_id,store_name,title,brand,price,currency,availability,observed_at\n"
                + "Q-1,Queue Store,Queue item,Queuebrand,10.00,INR,IN_STOCK,2026-12-10T06:00:00Z\n";
        JsonNode job = json.readTree(mvc.perform(multipart(JOBS).file(new MockMultipartFile("file", "q.csv", "text/csv", csv.getBytes()))
                        .param("sourceId", "" + sourceId).param("async", "true"))
                .andExpect(status().isAccepted()).andReturn().getResponse().getContentAsString());
        JsonNode done = finished(job);
        assertThat(done.get("status").asString()).isEqualTo("COMPLETED");
        assertThat(done.get("listingsCreated").asInt()).isEqualTo(1);
        assertThat(jdbc.queryForObject("select count(*) from ingestion_payloads where job_id = ?", Integer.class,
                job.get("id").asLong())).isZero();
    }
}
