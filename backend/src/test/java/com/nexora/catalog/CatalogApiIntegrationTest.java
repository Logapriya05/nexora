package com.nexora.catalog;

import static org.hamcrest.Matchers.everyItem;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.is;
import static org.hamcrest.Matchers.not;
import static org.hamcrest.Matchers.hasItem;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.web.servlet.MockMvc;

/**
 * Full stack against a real PostgreSQL with Flyway migrations and the demo seed applied.
 * Runs only when NEXORA_IT_DB=true (start the database with `docker compose up -d db` first).
 * Testcontainers replaces this opt-in switch in Phase 2.
 */
@SpringBootTest
@AutoConfigureMockMvc
@EnabledIfEnvironmentVariable(named = "NEXORA_IT_DB", matches = "true")
class CatalogApiIntegrationTest {

    @Autowired
    MockMvc mvc;

    @Test
    void healthIsUp() throws Exception {
        mvc.perform(get("/actuator/health"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("UP"));
    }

    @Test
    void parentCategoryIncludesChildCategories() throws Exception {
        mvc.perform(get("/api/v1/products").param("category", "electronics").param("size", "50"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(5))
                .andExpect(jsonPath("$.content[*].categorySlug", everyItem(not(is("staples")))));
    }

    @Test
    void storageVariantsAreSeparateProducts() throws Exception {
        mvc.perform(get("/api/v1/products").param("query", "novatek x2"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content", hasSize(2)))
                .andExpect(jsonPath("$.content[0].title").value("novatek x2 128gb black"))
                .andExpect(jsonPath("$.content[1].title").value("novatek x2 256gb black"));
    }

    @Test
    void lowestPriceIgnoresOutOfStockOffers() throws Exception {
        // Product 1 has an out-of-stock offer at 22799.00 and in-stock offers from 22999.00.
        mvc.perform(get("/api/v1/products/1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.lowestPrice").value(22999.00))
                .andExpect(jsonPath("$.inStockOfferCount").value(2))
                .andExpect(jsonPath("$.attributes[?(@.key == 'storage_gb')].value", hasItem("128")));
    }

    @Test
    void listingsShowOnlyMatchedOffersAndAreLabelledSynthetic() throws Exception {
        // The seed also contains "Novatek X2 Smartphone Black" with no storage size (NEEDS_REVIEW).
        // It must not appear under the 128 GB product.
        mvc.perform(get("/api/v1/products/1/listings"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(3)))
                .andExpect(jsonPath("$[*].title", not(hasItem("Novatek X2 Smartphone Black"))))
                .andExpect(jsonPath("$[*].synthetic", everyItem(is(true))));
    }

    @Test
    void unknownCategoryReturnsEmptyPage() throws Exception {
        mvc.perform(get("/api/v1/products").param("category", "no-such-category"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(0));
    }

    @Test
    void listingsForMissingProductIs404() throws Exception {
        mvc.perform(get("/api/v1/products/999/listings"))
                .andExpect(status().isNotFound());
    }
}
