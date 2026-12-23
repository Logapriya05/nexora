package com.nexora.catalog;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import com.nexora.catalog.domain.Category;
import com.nexora.catalog.domain.CategoryRepository;
import com.nexora.support.PostgresIntegrationTest;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.test.context.TestSecurityContextHolder;
import org.springframework.security.test.context.support.WithUserDetails;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.transaction.support.TransactionTemplate;

/** Categories, and products created from listings the matcher found nothing for. */
@PostgresIntegrationTest
class CatalogAdminIT {

    @Autowired
    MockMvc mvc;

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    CategoryRepository categories;

    @Autowired
    TransactionTemplate transaction;

    @AfterEach
    void deleteWhatWasCreated() {
        String ours = "(select id from listings where brand = 'K&K Test')";
        jdbc.update("delete from match_decisions where listing_id in " + ours);
        jdbc.update("delete from listings where brand = 'K&K Test'");
        jdbc.update("delete from source_products where external_product_id like 'NEWPROD-%'");
        jdbc.update("delete from canonical_products where brand = 'K&K Test'");
        jdbc.update("delete from categories where slug like 'it-%'");
    }

    private long listing(String externalId, String title, String model, String attributes) {
        Long sourceProduct = jdbc.queryForObject("insert into source_products (source_id, external_product_id, last_seen_at)"
                + " values (1, ?, now()) returning id", Long.class, "NEWPROD-" + externalId);
        return jdbc.queryForObject("insert into listings (source_product_id, store_id, match_status, title, brand, model,"
                + " identity_attributes, availability, currency, current_price, shipping_cost, last_observed_at)"
                + " values (?, 1, 'PENDING', ?, 'K&K Test', ?, ?::jsonb, 'IN_STOCK', 'INR', 100, 0, now()) returning id",
                Long.class, sourceProduct, title, model, attributes);
    }

    private static MockHttpServletRequestBuilder json(MockHttpServletRequestBuilder request, String body) {
        return request.contentType(MediaType.APPLICATION_JSON).content(body);
    }

    private ResultActions create(long listing, String model) throws Exception {
        return mvc.perform(json(post("/api/v1/admin/match-reviews/" + listing + "/product"),
                "{\"categoryId\":2,\"brand\":\"K&K Test\",\"model\":\"" + model + "\",\"title\":\"K&K Test M1, 128 GB\"}"));
    }

    private String statusOf(long listing) {
        return jdbc.queryForObject("select match_status from listings where id = ?", String.class, listing);
    }

    @Test
    @WithUserDetails("reviewer@nexora.local")
    void newProductTakesTheListingAndTheSameVariantFromOtherStores() throws Exception {
        long first = listing("A", "K&K Test M1 128GB", "M1", "{\"storage_gb\":\"128\"}");
        long same = listing("B", "K&K Test M1 (128 GB)", "M1", "{\"storage_gb\":\"128\"}");
        long otherVariant = listing("C", "K&K Test M1 256GB", "M1", "{\"storage_gb\":\"256\"}");

        String body = create(first, "M1").andExpect(status().isCreated()).andExpect(jsonPath("$.listingsMatched").value(2))
                .andReturn().getResponse().getContentAsString();
        int product = JsonPath.read(body, "$.productId");

        assertThat(statusOf(first)).isEqualTo("MATCHED");
        assertThat(statusOf(same)).isEqualTo("MATCHED");
        assertThat(statusOf(otherVariant)).isEqualTo("PENDING");
        mvc.perform(get("/api/v1/products/" + product)).andExpect(status().isOk())
                .andExpect(jsonPath("$.brand").value("K&K Test"))
                .andExpect(jsonPath("$.attributes[0].value").value("128"))
                .andExpect(jsonPath("$.inStockOfferCount").value(2));
        assertThat(jdbc.queryForObject("select count(*) from audit_events where action = 'PRODUCT_CREATED' and entity_id = ?",
                Integer.class, product)).isEqualTo(1);

        create(first, "M1").andExpect(status().isConflict()); // decided already
    }

    @Test
    @WithUserDetails("reviewer@nexora.local")
    void refusesUnknownCategoryAndEmptyModel() throws Exception {
        long listing = listing("A", "K&K Test M1", "M1", "{}");
        mvc.perform(json(post("/api/v1/admin/match-reviews/" + listing + "/product"),
                "{\"categoryId\":999999,\"brand\":\"K&K Test\",\"model\":\"M1\",\"title\":\"x\"}")).andExpect(status().isNotFound());
        create(listing, "--").andExpect(status().isBadRequest());
        assertThat(statusOf(listing)).isEqualTo("PENDING");
    }

    /** NEEDS_REVIEW listings are not matched again, so without the brand lock both reviewers would create the product. */
    @Test
    @WithUserDetails("reviewer@nexora.local")
    void twoReviewersCannotCreateTheSameProduct() throws Exception {
        long[] listings = {listing("A", "K&K Test M1 128GB", "M1", "{\"storage_gb\":\"128\"}"),
                listing("B", "K&K Test M1 128GB", "M1", "{\"storage_gb\":\"128\"}")};
        jdbc.update("update listings set match_status = 'NEEDS_REVIEW' where brand = 'K&K Test'");
        SecurityContext reviewer = TestSecurityContextHolder.getContext();
        CountDownLatch go = new CountDownLatch(1);
        List<Integer> statuses = new ArrayList<>();
        try (ExecutorService pool = Executors.newFixedThreadPool(2)) {
            List<Future<Integer>> results = new ArrayList<>();
            for (long listing : listings) {
                results.add(pool.submit(() -> {
                    TestSecurityContextHolder.setContext(reviewer);
                    go.await();
                    return create(listing, "m-1").andReturn().getResponse().getStatus();
                }));
            }
            go.countDown();
            for (Future<Integer> result : results) {
                statuses.add(result.get(20, TimeUnit.SECONDS));
            }
        }
        assertThat(statuses).containsExactlyInAnyOrder(201, 409);
        assertThat(jdbc.queryForObject("select count(*) from canonical_products where brand = 'K&K Test'", Integer.class))
                .isEqualTo(1);
    }

    @Test
    @WithUserDetails("admin@nexora.local")
    void categoriesCanBeAddedAndRenamed() throws Exception {
        String body = mvc.perform(json(post("/api/v1/admin/categories"), "{\"name\":\"IT Café & Snacks\",\"parentId\":4}"))
                .andExpect(status().isCreated()).andExpect(jsonPath("$.slug").value("it-cafe-snacks"))
                .andExpect(jsonPath("$.parentId").value(4)).andReturn().getResponse().getContentAsString();
        int id = JsonPath.read(body, "$.id");
        mvc.perform(json(post("/api/v1/admin/categories"), "{\"name\":\"it cafe snacks\"}")).andExpect(status().isConflict());
        mvc.perform(json(post("/api/v1/admin/categories"), "{\"name\":\"&&\"}")).andExpect(status().isBadRequest());
        mvc.perform(json(post("/api/v1/admin/categories"), "{\"name\":\"IT x\",\"parentId\":999999}")).andExpect(status().isNotFound());
        mvc.perform(json(patch("/api/v1/admin/categories/" + id), "{\"name\":\"IT Snacks\",\"version\":0}")).andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("IT Snacks")).andExpect(jsonPath("$.slug").value("it-cafe-snacks"))
                .andExpect(jsonPath("$.version").value(1));
        mvc.perform(json(patch("/api/v1/admin/categories/" + id), "{\"name\":\"IT Late\",\"version\":0}")).andExpect(status().isConflict())
                .andExpect(jsonPath("$.detail").value(containsString("IT Snacks")));
        mvc.perform(json(patch("/api/v1/admin/categories/" + id), "{\"name\":\"IT Late\"}")).andExpect(status().isBadRequest());
        assertThat(jdbc.queryForObject("select count(*) from audit_events where entity_type = 'CATEGORY' and entity_id = ?",
                Integer.class, id)).isEqualTo(2);
    }

    /** Both read version 0 before either saves, so only the condition in the UPDATE can tell them apart. */
    @Test
    void ofTwoRenamesAtTheSameMomentTheSecondIsRefused() {
        jdbc.update("insert into categories (name, slug) values ('IT race', 'it-race')");
        Long id = jdbc.queryForObject("select id from categories where slug = 'it-race'", Long.class);
        assertThatThrownBy(() -> transaction.executeWithoutResult(first -> {
            Category mine = categories.findById(id).orElseThrow();
            CompletableFuture.runAsync(() -> transaction.executeWithoutResult(
                    second -> categories.findById(id).orElseThrow().rename("IT other"))).join();
            mine.rename("IT mine");
        })).isInstanceOf(OptimisticLockingFailureException.class);
        assertThat(jdbc.queryForObject("select name from categories where id = ?", String.class, id)).isEqualTo("IT other");
    }

    @Test
    @WithUserDetails("reviewer@nexora.local")
    void reviewersCannotChangeCategories() throws Exception {
        mvc.perform(json(post("/api/v1/admin/categories"), "{\"name\":\"IT no\"}")).andExpect(status().isForbidden());
    }
}
