package com.nexora.audit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.nexora.support.PostgresIntegrationTest;
import java.util.ArrayList;
import java.util.List;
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
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.test.context.TestSecurityContextHolder;
import org.springframework.security.test.context.support.WithUserDetails;
import org.springframework.test.web.servlet.MockMvc;

/** Review decisions and the audit trail they leave. Uses its own listing, copied from the seeded offer without a size (V106). */
@PostgresIntegrationTest
@WithUserDetails("admin@nexora.local")
class ReviewAuditIT {

    @Autowired
    MockMvc mvc;

    @Autowired
    JdbcTemplate jdbc;

    long listing;

    @BeforeEach
    void copyListingUnderReview() {
        Long sourceProduct = jdbc.queryForObject("insert into source_products (source_id, external_product_id, last_seen_at)"
                + " values (1, 'AUDIT-IT', now()) returning id", Long.class);
        listing = jdbc.queryForObject("insert into listings (source_product_id, store_id, match_status, title, availability,"
                + " currency, current_price, shipping_cost, last_observed_at) select ?, store_id, match_status, title,"
                + " availability, currency, current_price, shipping_cost, last_observed_at from listings where title = 'Annapoorna Mills Whole Wheat Atta'"
                + " and match_status = 'NEEDS_REVIEW' and store_id = 3 limit 1"
                + " returning id", Long.class, sourceProduct);
    }

    @AfterEach
    void deleteListing() {
        jdbc.update("delete from match_decisions where listing_id = ?", listing);
        jdbc.update("delete from listings where id = ?", listing);
        jdbc.update("delete from source_products where external_product_id = 'AUDIT-IT'");
    }

    private int decide(String body) throws Exception {
        return mvc.perform(post("/api/v1/admin/match-reviews/" + listing + "/decision")
                .contentType(MediaType.APPLICATION_JSON).content(body)).andReturn().getResponse().getStatus();
    }

    private int auditRows() {
        return jdbc.queryForObject("select count(*) from audit_events where entity_type = 'LISTING' and entity_id = ?",
                Integer.class, listing);
    }

    @Test
    void decisionIsAuditedWithActorAndDetails() throws Exception {
        assertThat(decide("{\"action\":\"APPROVE\",\"productId\":9,\"note\":\"seller confirmed\"}")).isEqualTo(200);
        mvc.perform(get("/api/v1/admin/audit-events").param("entityType", "LISTING").param("entityId", "" + listing))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.content[0].action").value("MATCH_APPROVED"))
                .andExpect(jsonPath("$.content[0].actorEmail").value("admin@nexora.local"))
                .andExpect(jsonPath("$.content[0].metadata.productId").value(9))
                .andExpect(jsonPath("$.content[0].metadata.reason").value("manual review: seller confirmed"));
        mvc.perform(get("/api/v1/admin/audit-events").param("entityId", "" + listing).param("action", "MATCH_REJECTED"))
                .andExpect(jsonPath("$.totalElements").value(0));
    }

    @Test
    void refusedDecisionLeavesNoAuditRow() throws Exception {
        assertThat(decide("{\"action\":\"APPROVE\"}")).isEqualTo(400);
        assertThat(decide("{\"action\":\"APPROVE\",\"productId\":999999}")).isEqualTo(404);
        assertThat(auditRows()).isZero();
    }

    /** Without the row lock both reviewers would read NEEDS_REVIEW and both decisions would be stored. */
    @Test
    void onlyOneOfTwoSimultaneousDecisionsWins() throws Exception {
        SecurityContext admin = TestSecurityContextHolder.getContext();
        CountDownLatch go = new CountDownLatch(1);
        List<Integer> statuses = new ArrayList<>();
        try (ExecutorService pool = Executors.newFixedThreadPool(2)) {
            List<Future<Integer>> decisions = new ArrayList<>();
            for (String body : List.of("{\"action\":\"APPROVE\",\"productId\":9}", "{\"action\":\"REJECT\"}")) {
                decisions.add(pool.submit(() -> {
                    TestSecurityContextHolder.setContext(admin);
                    go.await();
                    return decide(body);
                }));
            }
            go.countDown();
            for (Future<Integer> decision : decisions) {
                statuses.add(decision.get(20, TimeUnit.SECONDS));
            }
        }
        assertThat(statuses).containsExactlyInAnyOrder(200, 409);
        assertThat(auditRows()).isEqualTo(1);
        assertThat(jdbc.queryForObject("select count(*) from match_decisions where listing_id = ?", Integer.class, listing))
                .isEqualTo(1);
    }

    @Test
    void creatingASourceIsAudited() throws Exception {
        mvc.perform(post("/api/v1/admin/sources").contentType(MediaType.APPLICATION_JSON)
                .content("{\"name\":\"Audit IT source\",\"sourceType\":\"CSV\"}")).andExpect(status().isCreated());
        Long source = jdbc.queryForObject("select id from sources where name = 'Audit IT source'", Long.class);
        jdbc.update("delete from sources where id = ?", source);
        assertThat(jdbc.queryForObject("select metadata ->> 'name' from audit_events where action = 'SOURCE_CREATED'"
                + " and entity_id = ?", String.class, source)).isEqualTo("Audit IT source");
    }
}
