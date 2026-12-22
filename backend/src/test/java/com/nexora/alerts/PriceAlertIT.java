package com.nexora.alerts;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.nexora.alerts.service.AlertEvaluator;
import com.nexora.alerts.service.AlertFailureService;
import com.nexora.support.PostgresIntegrationTest;
import java.nio.charset.StandardCharsets;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.test.context.TestSecurityContextHolder;
import org.springframework.security.test.context.support.WithUserDetails;
import org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/** Alerts fed by real CSV imports. Has its own product and prices dated today, because stale prices never notify. */
@PostgresIntegrationTest
@WithUserDetails("admin@nexora.local")
class PriceAlertIT {

    private final Instant start = Instant.now().truncatedTo(ChronoUnit.SECONDS).minus(10, ChronoUnit.HOURS);

    @Autowired
    MockMvc mvc;

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    ObjectMapper json;

    @Autowired
    UserDetailsService users;

    @Autowired
    AlertEvaluator evaluator;

    @Autowired
    AlertFailureService failures;

    @Autowired
    PlatformTransactionManager transactions;

    long productId;
    long sourceId;

    @BeforeEach
    void createProductAndSource() {
        productId = jdbc.queryForObject("insert into canonical_products (category_id, brand, model, normalized_title)"
                + " select category_id, 'Alertron', 'A1', 'alertron a1 128gb black' from canonical_products where id = 1"
                + " returning id", Long.class);
        jdbc.update("insert into product_attributes (canonical_product_id, attribute_key, normalized_value)"
                + " values (?, 'storage_gb', '128'), (?, 'color', 'black')", productId, productId);
        sourceId = jdbc.queryForObject("insert into sources (name, source_type) values ('Alert IT', 'CSV') returning id",
                Long.class);
    }

    @AfterEach
    void cleanUp() {
        String listings = "select l.id from listings l join source_products sp on sp.id = l.source_product_id where sp.source_id = ?";
        jdbc.update("delete from price_alerts where canonical_product_id = ?", productId);
        jdbc.update("delete from match_decisions where listing_id in (" + listings + ")", sourceId);
        jdbc.update("delete from price_observations where listing_id in (" + listings + ")", sourceId);
        jdbc.update("delete from listings where id in (" + listings + ")", sourceId);
        jdbc.update("delete from source_products where source_id = ?", sourceId);
        jdbc.update("delete from stores where source_id = ?", sourceId);
        jdbc.update("delete from ingestion_jobs where source_id = ?", sourceId);
        jdbc.update("delete from sources where id = ?", sourceId);
        jdbc.update("delete from canonical_products where id = ?", productId);
    }

    /** One offer of the product; hour orders the observations. */
    private String row(String externalId, String price, String availability, int hour) {
        return externalId + ",Alert Store,Alertron A1 128GB Black,Alertron,A1," + price + ",INR," + availability + ","
                + start.plus(hour, ChronoUnit.HOURS) + "\n";
    }

    private JsonNode importRows(String... rows) throws Exception {
        String csv = "external_id,store_name,title,brand,model,price,currency,availability,observed_at\n" + String.join("", rows);
        JsonNode job = json.readTree(mvc.perform(multipart("/api/v1/admin/ingestion-jobs")
                        .file(new MockMultipartFile("file", "a.csv", "text/csv", csv.getBytes(StandardCharsets.UTF_8)))
                        .param("sourceId", "" + sourceId))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString());
        assertThat(job.get("recordsFailed").asInt()).isZero();
        return job;
    }

    private long createAlert(String condition, String threshold) throws Exception {
        return json.readTree(mvc.perform(post("/api/v1/price-alerts").contentType(MediaType.APPLICATION_JSON)
                        .content(body(condition, threshold)))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString()).get("id").asLong();
    }

    private String body(String condition, String threshold) {
        return "{\"productId\":" + productId + ",\"conditionType\":\"" + condition + "\",\"threshold\":" + threshold + "}";
    }

    private List<String> deliveredPrices(long alertId) {
        return jdbc.queryForList("select o.price::text from alert_deliveries d join price_observations o"
                + " on o.id = d.observation_id where d.alert_id = ? order by d.id", String.class, alertId);
    }

    @Test
    void notifiesOncePerDropAndNotForAReimport() throws Exception {
        importRows(row("A", "1000.00", "IN_STOCK", 0));
        long alert = createAlert("PRICE_BELOW", "900.00");
        assertThat(deliveredPrices(alert)).isEmpty();

        importRows(row("A", "900.00", "IN_STOCK", 1));
        importRows(row("A", "900.00", "IN_STOCK", 1));
        importRows(row("A", "850.00", "IN_STOCK", 2));
        assertThat(deliveredPrices(alert)).containsExactly("900.00");

        importRows(row("A", "950.00", "IN_STOCK", 3), row("A", "880.00", "IN_STOCK", 4));
        assertThat(deliveredPrices(alert)).containsExactly("900.00", "880.00");

        // A late row for an earlier hour changes history, not the current price.
        importRows(row("A", "100.00", "IN_STOCK", 0).replace(start.toString(), start.minusSeconds(60).toString()));
        assertThat(deliveredPrices(alert)).hasSize(2);
    }

    /** The database refuses every delivery here, as a real fault in the alert tables would. */
    @Test
    void aFailingAlertDoesNotLoseThePrice() throws Exception {
        importRows(row("A", "1000.00", "IN_STOCK", 0));
        long alert = createAlert("PRICE_BELOW", "900.00");
        jdbc.execute("create function refuse_delivery() returns trigger language plpgsql as"
                + " $$ begin raise exception 'alerts are broken'; end $$");
        jdbc.execute("create trigger refuse_delivery before insert on alert_deliveries execute function refuse_delivery()");
        try {
            assertThat(importRows(row("A", "850.00", "IN_STOCK", 1)).get("observationsCreated").asInt()).isEqualTo(1);
        } finally {
            jdbc.execute("drop function refuse_delivery() cascade");
        }
        assertThat(jdbc.queryForObject("select l.current_price::text from listings l join source_products sp"
                + " on sp.id = l.source_product_id where sp.source_id = ?", String.class, sourceId)).isEqualTo("850.00");
        assertThat(deliveredPrices(alert)).isEmpty();
        mvc.perform(get("/api/v1/admin/alert-failures"))
                .andExpect(jsonPath("$[0].productId").value(productId))
                .andExpect(jsonPath("$[0].status").value("PENDING"))
                .andExpect(jsonPath("$[0].reason").isNotEmpty());

        failures.retryLastTriedBefore(Instant.now()); // what the schedule does a minute later
        assertThat(deliveredPrices(alert)).containsExactly("850.00");
        assertThat(failureStatus()).isEqualTo("RESOLVED");
        assertThat(failures.retryLastTriedBefore(Instant.now())).isZero();
    }

    @Test
    void aCheckThatKeepsFailingIsGivenUp() throws Exception {
        importRows(row("A", "850.00", "IN_STOCK", 1));
        createAlert("PRICE_BELOW", "900.00");
        jdbc.update("delete from alert_deliveries where alert_id in (select id from price_alerts where canonical_product_id = ?)", productId);
        jdbc.update("update price_alerts set triggered = false where canonical_product_id = ?", productId);
        jdbc.update("insert into alert_failures (canonical_product_id, reason, attempts, failed_at, last_attempt_at)"
                + " values (?, 'test', 4, now(), now())", productId);
        jdbc.execute("create function refuse_state() returns trigger language plpgsql as"
                + " $$ begin raise exception 'alerts are broken'; end $$");
        jdbc.execute("create trigger refuse_state before insert on alert_deliveries execute function refuse_state()");
        try {
            assertThat(failures.retryLastTriedBefore(Instant.now().plusSeconds(1))).isZero();
        } finally {
            jdbc.execute("drop function refuse_state() cascade");
        }
        assertThat(failureStatus()).isEqualTo("GAVE_UP");
    }

    private String failureStatus() {
        return jdbc.queryForObject("select status from alert_failures where canonical_product_id = ?", String.class, productId);
    }

    @Test
    void onlyUsableOffersCount() throws Exception {
        long alert = createAlert("PRICE_BELOW", "900.00");
        importRows(row("A", "500.00", "OUT_OF_STOCK", 1));
        importRows("B,Alert Store,Alertron A1 128GB Black,Alertron,A1,500.00,INR,IN_STOCK," + start.minus(30, ChronoUnit.DAYS) + "\n");
        importRows("C,Alert Store,Alertron A1 256GB Black,Alertron,A1,500.00,INR,IN_STOCK," + start + "\n");
        assertThat(deliveredPrices(alert)).isEmpty();
        importRows(row("A", "500.00", "IN_STOCK", 2));
        assertThat(deliveredPrices(alert)).containsExactly("500.00");
    }

    @Test
    void approvingAMatchCanTriggerAnAlert() throws Exception {
        long alert = createAlert("PRICE_BELOW", "900.00");
        importRows("R,Alert Store,Alertron A1 Black,Alertron,A1,700.00,INR,IN_STOCK," + start + "\n");
        assertThat(deliveredPrices(alert)).isEmpty();
        Long listing = jdbc.queryForObject("select l.id from listings l join source_products sp on sp.id = l.source_product_id"
                + " where sp.source_id = ?", Long.class, sourceId);
        mvc.perform(post("/api/v1/admin/match-reviews/" + listing + "/decision").contentType(MediaType.APPLICATION_JSON)
                .content("{\"action\":\"APPROVE\",\"productId\":" + productId + "}")).andExpect(status().isOk());
        assertThat(deliveredPrices(alert)).containsExactly("700.00");
    }

    @Test
    void percentDropNeedsAPriceToStartFromAndNotifiesAtOnceWhenAlreadyMet() throws Exception {
        mvc.perform(post("/api/v1/price-alerts").contentType(MediaType.APPLICATION_JSON).content(body("PERCENT_DROP", "10")))
                .andExpect(status().isConflict());
        importRows(row("A", "1000.00", "IN_STOCK", 0));
        long percent = createAlert("PERCENT_DROP", "10");
        long already = createAlert("PRICE_BELOW", "1200.00");
        assertThat(deliveredPrices(already)).containsExactly("1000.00");
        importRows(row("A", "900.01", "IN_STOCK", 1));
        assertThat(deliveredPrices(percent)).isEmpty();
        importRows(row("A", "900.00", "IN_STOCK", 2));
        assertThat(deliveredPrices(percent)).containsExactly("900.00");
    }

    @Test
    void pausingAndResumingDoesNotRepeatTheSameObservation() throws Exception {
        importRows(row("A", "800.00", "IN_STOCK", 0));
        long alert = createAlert("PRICE_BELOW", "900.00");
        for (String active : List.of("false", "true")) {
            mvc.perform(patch("/api/v1/price-alerts/" + alert).contentType(MediaType.APPLICATION_JSON)
                    .content("{\"active\":" + active + "}")).andExpect(status().isOk());
        }
        assertThat(deliveredPrices(alert)).containsExactly("800.00");
    }

    /** Different listings of one product, imported at the same time: one drop, one notification. */
    @Test
    void parallelImportsNotifyOnce() throws Exception {
        importRows(row("A", "1000.00", "IN_STOCK", 0), row("B", "1000.00", "IN_STOCK", 0), row("C", "1000.00", "IN_STOCK", 0));
        long alert = createAlert("PRICE_BELOW", "900.00");
        SecurityContext admin = TestSecurityContextHolder.getContext();
        CountDownLatch go = new CountDownLatch(1);
        try (ExecutorService pool = Executors.newFixedThreadPool(3)) {
            List<Future<JsonNode>> jobs = new ArrayList<>();
            for (String listing : List.of("A", "B", "C")) {
                jobs.add(pool.submit(() -> {
                    TestSecurityContextHolder.setContext(admin);
                    go.await();
                    return importRows(row(listing, "850.00", "IN_STOCK", 1));
                }));
            }
            go.countDown();
            for (Future<JsonNode> job : jobs) {
                job.get(30, TimeUnit.SECONDS);
            }
        }
        assertThat(deliveredPrices(alert)).containsExactly("850.00");
    }

    /** The import has saved the lower price but not committed yet; the alert must wait for it, not miss it. */
    @Test
    void alertCreatedOrResumedDuringAnImportSeesItsPrice() throws Exception {
        importRows(row("A", "1000.00", "IN_STOCK", 0));
        assertThat(deliveredPrices(whileUncommitted("850.00", 1, () -> createAlert("PRICE_BELOW", "900.00"))))
                .containsExactly("850.00");

        importRows(row("A", "1000.00", "IN_STOCK", 2));
        long alert = jdbc.queryForObject("update price_alerts set active = false where canonical_product_id = ? returning id",
                Long.class, productId);
        whileUncommitted("840.00", 3, () -> {
            mvc.perform(patch("/api/v1/price-alerts/" + alert).contentType(MediaType.APPLICATION_JSON)
                    .content("{\"active\":true}")).andExpect(status().isOk());
            return alert;
        });
        assertThat(deliveredPrices(alert)).containsExactly("850.00", "840.00");
    }

    /** Runs the action in a second thread while this one holds an open transaction with a new price for listing A. */
    private long whileUncommitted(String price, int hour, Callable<Long> action) throws Exception {
        SecurityContext admin = TestSecurityContextHolder.getContext();
        Timestamp observedAt = Timestamp.from(start.plus(hour, ChronoUnit.HOURS));
        try (ExecutorService pool = Executors.newSingleThreadExecutor()) {
            Future<Long> result = new TransactionTemplate(transactions).execute(tx -> {
                Long listing = jdbc.queryForObject("update listings set current_price = ?::numeric, last_observed_at = ?"
                        + " where canonical_product_id = ? returning id", Long.class, price, observedAt, productId);
                jdbc.update("insert into price_observations (listing_id, ingestion_job_id, price, currency, observed_at)"
                        + " select listing_id, ingestion_job_id, ?::numeric, currency, ? from price_observations"
                        + " where listing_id = ? limit 1", price, observedAt, listing);
                evaluator.offersChanged(List.of(productId));
                Future<Long> waiting = pool.submit(() -> {
                    TestSecurityContextHolder.setContext(admin);
                    return action.call();
                });
                assertThatThrownBy(() -> waiting.get(1, TimeUnit.SECONDS)).isInstanceOf(TimeoutException.class);
                return waiting;
            });
            return result.get(30, TimeUnit.SECONDS);
        }
    }

    @Test
    void notificationsAndAlertsArePrivateToTheirOwner() throws Exception {
        importRows(row("A", "800.00", "IN_STOCK", 0));
        long alert = createAlert("PRICE_BELOW", "900.00");
        mvc.perform(post("/api/v1/price-alerts").contentType(MediaType.APPLICATION_JSON).content(body("PRICE_BELOW", "700")))
                .andExpect(status().isConflict());
        mvc.perform(post("/api/v1/price-alerts").contentType(MediaType.APPLICATION_JSON).content(body("PERCENT_DROP", "100")))
                .andExpect(status().isBadRequest());

        var other = SecurityMockMvcRequestPostProcessors.user(users.loadUserByUsername("demo@nexora.local"));
        mvc.perform(get("/api/v1/price-alerts").with(other)).andExpect(jsonPath("$").isEmpty());
        mvc.perform(get("/api/v1/price-alerts/deliveries").with(other)).andExpect(jsonPath("$.totalElements").value(0));
        mvc.perform(patch("/api/v1/price-alerts/" + alert).with(other).contentType(MediaType.APPLICATION_JSON)
                .content("{\"active\":false}")).andExpect(status().isNotFound());
        mvc.perform(delete("/api/v1/price-alerts/" + alert).with(other)).andExpect(status().isNotFound());

        long delivery = json.readTree(mvc.perform(get("/api/v1/price-alerts/deliveries"))
                .andExpect(jsonPath("$.content[0].price").value(800.00))
                .andExpect(jsonPath("$.content[0].storeName").value("Alert Store"))
                .andExpect(jsonPath("$.content[0].read").value(false))
                .andReturn().getResponse().getContentAsString()).get("content").get(0).get("id").asLong();
        String upTo = "{\"upToId\":" + delivery + "}";
        mvc.perform(post("/api/v1/price-alerts/deliveries/read").with(other).contentType(MediaType.APPLICATION_JSON).content(upTo));
        mvc.perform(get("/api/v1/price-alerts/deliveries/unread")).andExpect(jsonPath("$.unread").value(1));
        mvc.perform(post("/api/v1/price-alerts/deliveries/read").contentType(MediaType.APPLICATION_JSON).content(upTo));
        mvc.perform(get("/api/v1/price-alerts/deliveries/unread")).andExpect(jsonPath("$.unread").value(0));

        mvc.perform(delete("/api/v1/price-alerts/" + alert)).andExpect(status().isNoContent());
        mvc.perform(get("/api/v1/price-alerts/deliveries")).andExpect(jsonPath("$.totalElements").value(0));
    }
}
