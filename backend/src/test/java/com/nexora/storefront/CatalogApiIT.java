package com.nexora.storefront;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.everyItem;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.is;
import static org.hamcrest.Matchers.not;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.startsWith;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import com.nexora.support.PostgresIntegrationTest;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;

/**
 * Full stack against a real PostgreSQL with Flyway migrations and the demo seed applied.
 */
@PostgresIntegrationTest
class CatalogApiIT {

    @Autowired
    MockMvc mvc;

    @Autowired
    JdbcTemplate jdbc;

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

    /** Product 1's DemoMart offer costs 22999, its QuickCart offer 23499; ValueBazaar is out of stock at 22799. */
    @ParameterizedTest
    @CsvSource(delimiter = '|', textBlock = """
            attribute=storage_gb:128                                     | 1,3
            attribute=storage_gb:128&attribute=color:Black               | 1
            query=x2&storeId=3                                           |
            query=x2&storeId=3&availability=OUT_OF_STOCK                 | 1
            query=x2&maxPrice=22800                                      |
            query=x2&minPrice=22999&maxPrice=22999                       | 1
            query=x2&storeId=1&minPrice=23000&maxPrice=24000             |
            query=x2&storeId=2&minPrice=23000&maxPrice=24000             | 1
            category=staples&sort=PRICE_ASC                              | 7,8,6
            category=staples&sort=PRICE_DESC                             | 6,8,7
            category=staples&sort=PRICE_DESC&page=1&size=1               | 8
            """)
    void filtersAndSorting(String query, String expectedIds) throws Exception {
        String body = mvc.perform(get("/api/v1/products?" + query)).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        List<Integer> ids = JsonPath.read(body, "$.content[*].id");
        assertThat(ids).extracting(String::valueOf)
                .containsExactly(expectedIds == null ? new String[0] : expectedIds.split(","));
    }

    @Test
    void freshnessFilterLooksAtTheOfferAge() throws Exception {
        List<Object> before = jdbc.queryForList("select last_observed_at from listings where id = 15", Object.class);
        jdbc.update("update listings set last_observed_at = now() - interval '2 days' where id = 15");
        try {
            mvc.perform(get("/api/v1/products?category=staples&freshness=AGING&storeId=1").param("query", "1kg"))
                    .andExpect(jsonPath("$.content[*].id", is(List.of(7))));
            mvc.perform(get("/api/v1/products?freshness=FRESH&query=1kg")).andExpect(jsonPath("$.content", hasSize(0)));
        } finally {
            jdbc.update("update listings set last_observed_at = ? where id = 15", before.get(0));
        }
    }

    /** A product nobody sells has no price; it must not lead the "most expensive first" order. */
    @Test
    void productsWithoutAPriceSortLast() throws Exception {
        Long id = jdbc.queryForObject("insert into canonical_products (category_id, brand, model, normalized_title)"
                + " values (5, 'Aaa', 'Unsold', 'aaa unsold') returning id", Long.class);
        try {
            for (String sort : List.of("PRICE_ASC", "PRICE_DESC")) {
                mvc.perform(get("/api/v1/products?category=staples&sort=" + sort)).andExpect(status().isOk())
                        .andExpect(jsonPath("$.totalElements").value(4))
                        .andExpect(jsonPath("$.content[3].id").value(id));
            }
        } finally {
            jdbc.update("delete from canonical_products where id = ?", id);
        }
    }

    @Test
    void attributeValuesAreListedForTheFilter() throws Exception {
        mvc.perform(get("/api/v1/product-attributes")).andExpect(status().isOk())
                .andExpect(jsonPath("$[0].key").value("color")).andExpect(jsonPath("$[0].value").value("black"));
    }

    @Test
    void productPriceHistoryKeepsSellersApart() throws Exception {
        String window = "from=2026-11-30T00:00:00Z&to=2026-12-16T00:00:00Z";
        mvc.perform(get("/api/v1/products/1/price-history?" + window)).andExpect(status().isOk())
                .andExpect(jsonPath("$.sellers[*].listing.storeName", is(List.of("ValueBazaar Demo", "DemoMart", "QuickCart Demo"))))
                .andExpect(jsonPath("$.sellers[1].points[*].price", is(List.of(24999.00, 22999.00))))
                .andExpect(jsonPath("$.sellers[1].summary.priceDrops").value(1));
        mvc.perform(get("/api/v1/products/999/price-history")).andExpect(status().isNotFound());
    }

    @Test
    void productPriceHistoryCanBeDownloadedForASpreadsheet() throws Exception {
        mvc.perform(get("/api/v1/products/1/price-history.csv?from=2026-11-30T00:00:00Z&to=2026-12-16T00:00:00Z")).andExpect(status().isOk())
                .andExpect(header().string("Content-Type", "text/csv;charset=UTF-8"))
                .andExpect(header().string("Content-Disposition", "attachment; filename=\"nexora-prices-1.csv\""))
                .andExpect(content().string(startsWith("\uFEFF\"observed_at\",\"store\",\"listing_title\",\"price\",\"currency\",\"simulated\"\r\n")))
                .andExpect(content().string(containsString(",24999.00,\"INR\",\"true\"\r\n")));
        mvc.perform(get("/api/v1/products/999/price-history.csv")).andExpect(status().isNotFound())
                .andExpect(content().contentType("application/problem+json"));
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
