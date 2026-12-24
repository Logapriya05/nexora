package com.nexora.optimization;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.nexora.support.DatabaseLocks;
import com.nexora.support.PostgresIntegrationTest;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.test.context.TestSecurityContextHolder;
import org.springframework.security.test.context.support.WithUserDetails;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

/**
 * Lists and optimization end to end against PostgreSQL with the demo seed (V100 listings, V102 store rules).
 * Lists created here are deleted afterwards (runs cascade).
 */
@PostgresIntegrationTest
@WithUserDetails("demo@nexora.local")
class ShoppingListOptimizationIT {

    @Autowired
    MockMvc mvc;

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    TransactionTemplate transaction;

    @Autowired
    ObjectMapper json;

    private final List<Long> createdLists = new ArrayList<>();

    @AfterEach
    void cleanUp() {
        createdLists.forEach(id -> jdbc.update("delete from shopping_lists where id = ?", id));
    }

    @Test
    void seededListRecommendsTheMultiStorePlanThatGreedyMisses() throws Exception {
        long listId = createList("Monthly order");
        for (long productId : new long[] {10, 11, 6, 8}) {
            addItem(listId, productId, 1).andExpect(status().isCreated());
        }

        JsonNode run = json.readTree(mvc.perform(post("/api/v1/shopping-lists/{id}/optimization-runs", listId))
                .andExpect(status().isCreated())
                .andExpect(header().exists("Location"))
                .andReturn().getResponse().getContentAsString());

        // Greedy: atta at DemoMart pays 99 delivery (498 is below 999), almonds at ValueBazaar 79, rice and oil at QuickCart the fee of 15.
        assertThat(run.get("baseline").get("total").decimalValue()).isEqualByComparingTo("2018.00");
        // QuickCart is the only store with all four items: 1,872 + 15 fee - 75 (QC75, capped).
        assertThat(run.get("singleStore").get("total").decimalValue()).isEqualByComparingTo("1812.00");
        // DemoMart atta + almonds (1,017, DEMO60 applies) and QuickCart rice + oil (818, free delivery, fee 15).
        assertThat(run.get("multiStore").get("total").decimalValue()).isEqualByComparingTo("1790.00");
        assertThat(run.get("recommendedPlan").asString()).isEqualTo("MULTI_STORE");
        assertThat(run.get("status").asString()).isEqualTo("COMPLETED");
        assertThat(run.get("summary").toString()).contains("saves \u20b922 compared").contains("which is \u20b9228 more");
        assertThat(run.get("warnings").toString()).contains("sample prices");
        assertThat(run.get("stats").get("outOfStockExcluded").asInt()).isZero();

        long runId = run.get("runId").asLong();
        JsonNode replay = json.readTree(mvc.perform(get("/api/v1/optimization-runs/{id}", runId))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString());
        assertThat(replay).isEqualTo(run);
        assertThat(jdbc.queryForObject("select count(*) from optimization_results where run_id = ?", Long.class, runId))
                .isEqualTo(4L);
    }

    @Test
    void theStartPageExplainsTheSameListWithoutStoringIt() throws Exception {
        long runs = jdbc.queryForObject("select count(*) from optimization_runs", Long.class);
        mvc.perform(get("/api/v1/home")).andExpect(status().isOk())
                .andExpect(jsonPath("$.example.items.length()").value(4))
                .andExpect(jsonPath("$.example.items[0].variant").value("10 kg"))
                .andExpect(jsonPath("$.example.comparison.recommendedTotal").value(1790.00))
                .andExpect(jsonPath("$.example.comparison.singleStore.total").value(1812.00))
                .andExpect(jsonPath("$.example.comparison.runId").isEmpty());
        assertThat(jdbc.queryForObject("select count(*) from optimization_runs", Long.class)).isEqualTo(runs);
    }

    @Test
    void aCouponForCertainProductsIsUsedOnlyForThem() throws Exception {
        long listId = createList("Limited coupon");
        addItem(listId, 6, 1).andExpect(status().isCreated());
        double before = total(listId);
        jdbc.update("insert into store_coupons (store_id, code, discount_type, discount_value, min_subtotal, currency, valid_from, valid_to)"
                + " select store_id, 'ONLY', 'FLAT', 5, 0, 'INR', now() - interval '1 day', now() + interval '1 day'"
                + " from store_cost_rules on conflict do nothing");
        try {
            jdbc.update("insert into store_coupon_products select id, 4 from store_coupons where code = 'ONLY'");
            assertThat(total(listId)).isEqualTo(before);
            jdbc.update("update store_coupon_products set canonical_product_id = 6"
                    + " where coupon_id in (select id from store_coupons where code = 'ONLY')");
            assertThat(total(listId)).isEqualTo(before - 5);
        } finally {
            jdbc.update("delete from store_coupons where code = 'ONLY'");
        }
    }

    private double total(long listId) throws Exception {
        return json.readTree(mvc.perform(post("/api/v1/shopping-lists/{id}/optimization-runs", listId))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString()).get("recommendedTotal").asDouble();
    }

    @Test
    void storeLimitOfOneFallsBackToTheSingleStorePlan() throws Exception {
        long listId = createList("One delivery");
        for (long productId : new long[] {10, 11, 6, 8}) {
            addItem(listId, productId, 1);
        }
        mvc.perform(post("/api/v1/shopping-lists/{id}/optimization-runs", listId)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"maxStores\":1}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.recommendedPlan").value("SINGLE_STORE"))
                .andExpect(jsonPath("$.recommendedTotal").value(1812.00))
                .andExpect(jsonPath("$.baseline.status").value("INFEASIBLE"));
    }

    @Test
    void savedPreferencesApplyUnlessTheRequestSaysOtherwise() throws Exception {
        long listId = createList("Preferences");
        addItem(listId, 9, 1).andExpect(status().isCreated());
        long userId = jdbc.queryForObject("select user_id from shopping_lists where id = ?", Long.class, listId);
        jdbc.update("insert into user_preferences (user_id, max_stores, exclude_stale) values (?, 1, false)", userId);
        try {
            mvc.perform(post("/api/v1/shopping-lists/{id}/optimization-runs", listId))
                    .andExpect(jsonPath("$.constraints.maxStores").value(1));
            mvc.perform(post("/api/v1/shopping-lists/{id}/optimization-runs", listId)
                            .contentType(MediaType.APPLICATION_JSON).content("{\"maxStores\":2}"))
                    .andExpect(jsonPath("$.constraints.maxStores").value(2));
        } finally {
            jdbc.update("delete from user_preferences where user_id = ?", userId);
        }
    }

    @Test
    void productWithoutAnyOfferIsStoredAsAnInfeasibleRunThatNamesIt() throws Exception {
        Long productId = jdbc.queryForObject("insert into canonical_products (category_id, brand, model, normalized_title)"
                + " select category_id, 'Annapoorna Mills', 'NoOffer', 'annapoorna mills nooffer' from canonical_products where id = 9"
                + " returning id", Long.class);
        try {
            long listId = createList("Unavailable");
            addItem(listId, 9, 1).andExpect(status().isCreated());
            addItem(listId, productId, 1).andExpect(status().isCreated());
            mvc.perform(post("/api/v1/shopping-lists/{id}/optimization-runs", listId))
                    .andExpect(status().isCreated())
                    .andExpect(jsonPath("$.status").value("INFEASIBLE"))
                    .andExpect(jsonPath("$.multiStore.status").value("INFEASIBLE"));
            assertThat(jdbc.queryForObject("select status || ' ' || result_json::text from optimization_runs where list_id = ?",
                    String.class, listId)).startsWith("INFEASIBLE").contains("Annapoorna Mills NoOffer");
        } finally {
            cleanUp(); // the list references the product
            jdbc.update("delete from canonical_products where id = ?", productId);
        }
    }

    @Test
    void theSameProductAddedAtTheSameMomentIsAddedOnce() throws Exception {
        long listId = createList("Double click");
        assertThat(addAtTheSameMoment(listId, 6, 6, 6, 6)).containsExactlyInAnyOrder(201, 409, 409, 409);
    }

    @Test
    void requestsAtTheSameMomentCannotPassTheItemLimit() throws Exception {
        long listId = createList("Almost full");
        jdbc.update("""
                insert into canonical_products (category_id, brand, model, normalized_title)
                select (select min(id) from categories), 'IT filler', 'Item ' || n, 'it filler item ' || n from generate_series(1, 24) n""");
        try {
            jdbc.update("""
                    insert into shopping_list_items (list_id, canonical_product_id, quantity)
                    select ?, id, 1 from canonical_products where brand = 'IT filler'""", listId);
            assertThat(addAtTheSameMoment(listId, 6, 8, 9, 10)).containsExactlyInAnyOrder(201, 409, 409, 409);
        } finally {
            jdbc.update("delete from shopping_lists where id = ?", listId);
            jdbc.update("delete from canonical_products where brand = 'IT filler'");
        }
    }

    private List<Integer> addAtTheSameMoment(long listId, long... productIds) throws Exception {
        SecurityContext user = TestSecurityContextHolder.getContext();
        List<Integer> statuses = new ArrayList<>();
        try (ExecutorService pool = Executors.newFixedThreadPool(productIds.length)) {
            List<Future<Integer>> requests = transaction.execute(tx -> {
                jdbc.queryForList("select id from shopping_lists where id = ? for update", listId);
                List<Future<Integer>> started = new ArrayList<>();
                for (long productId : productIds) {
                    started.add(pool.submit(() -> {
                        TestSecurityContextHolder.setContext(user);
                        return addItem(listId, productId, 1).andReturn().getResponse().getStatus();
                    }));
                }
                DatabaseLocks.awaitWaiting(jdbc, productIds.length);
                return started;
            });
            for (Future<Integer> request : requests) {
                statuses.add(request.get(30, TimeUnit.SECONDS));
            }
        }
        return statuses;
    }

    @Test
    void itemCrudAndErrorContract() throws Exception {
        long listId = createList("CRUD");
        JsonNode list = json.readTree(addItem(listId, 6, 2).andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString());
        long itemId = list.get("items").get(0).get("id").asLong();
        assertThat(list.get("items").get(0).get("lowestPrice").decimalValue()).isEqualByComparingTo("629.00");

        addItem(listId, 6, 1).andExpect(status().isConflict());
        addItem(listId, 999_999, 1).andExpect(status().isNotFound());
        mvc.perform(post("/api/v1/shopping-lists/{id}/items", listId).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"quantity\":0}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0]").value("productId: must not be null"))
                .andExpect(jsonPath("$.errors[1]").value("quantity: must be greater than or equal to 1"));

        mvc.perform(patch("/api/v1/shopping-lists/{l}/items/{i}", listId, itemId)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"quantity\":5}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items[0].quantity").value(5));
        mvc.perform(delete("/api/v1/shopping-lists/{l}/items/{i}", listId, itemId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items").isEmpty());

        mvc.perform(post("/api/v1/shopping-lists/{id}/optimization-runs", listId))
                .andExpect(status().isConflict());
        mvc.perform(post("/api/v1/shopping-lists").contentType(MediaType.APPLICATION_JSON).content("{\"name\":\"  \"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0]").value("name: must not be blank"));
        mvc.perform(get("/api/v1/shopping-lists/{id}", 999_999)).andExpect(status().isNotFound());
        mvc.perform(get("/api/v1/optimization-runs/{id}", 999_999)).andExpect(status().isNotFound());

        mvc.perform(delete("/api/v1/shopping-lists/{id}", listId)).andExpect(status().isNoContent());
        mvc.perform(get("/api/v1/shopping-lists/{id}", listId)).andExpect(status().isNotFound());
    }

    private long createList(String name) throws Exception {
        String body = mvc.perform(post("/api/v1/shopping-lists").contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(java.util.Map.of("name", name))))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        long id = json.readTree(body).get("id").asLong();
        createdLists.add(id);
        return id;
    }

    private ResultActions addItem(long listId, long productId, int quantity) throws Exception {
        return mvc.perform(post("/api/v1/shopping-lists/{id}/items", listId).contentType(MediaType.APPLICATION_JSON)
                .content("{\"productId\":" + productId + ",\"quantity\":" + quantity + "}"));
    }
}
