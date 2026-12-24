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
        mvc.perform(get("/api/v1/products").param("category", "groceries").param("size", "50"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(10))
                .andExpect(jsonPath("$.content[*].categorySlug", hasItem("vegetables")));
    }

    @Test
    void sizesAreSeparateProducts() throws Exception {
        mvc.perform(get("/api/v1/products").param("query", "wheat atta"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content", hasSize(2)))
                .andExpect(jsonPath("$.content[0].title").value("annapoorna mills whole wheat atta 5kg"))
                .andExpect(jsonPath("$.content[1].title").value("annapoorna mills whole wheat atta 10kg"));
    }

    @Test
    void lowestPriceIgnoresOutOfStockOffers() throws Exception {
        // Product 9 has an out-of-stock offer at 259.00 and in-stock offers from 265.00.
        mvc.perform(get("/api/v1/products/9"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.lowestPrice").value(265.00))
                .andExpect(jsonPath("$.inStockOfferCount").value(2))
                .andExpect(jsonPath("$.attributes[?(@.key == 'net_weight_g')].value", hasItem("5000")));
    }

    @Test
    void listingsShowOnlyMatchedOffersAndAreLabelledSynthetic() throws Exception {
        // The seed also contains "Annapoorna Mills Whole Wheat Atta" with no size (NEEDS_REVIEW).
        // It must not appear under the 5 kg product.
        mvc.perform(get("/api/v1/products/9/listings"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(3)))
                .andExpect(jsonPath("$[*].title", not(hasItem("Annapoorna Mills Whole Wheat Atta"))))
                .andExpect(jsonPath("$[*].synthetic", everyItem(is(true))));
    }

    /** Product 9's DemoMart offer costs 265, its QuickCart offer 272; ValueBazaar is out of stock at 259. */
    @ParameterizedTest
    @CsvSource(delimiter = '|', textBlock = """
            attribute=net_weight_g:5000                                  | 9,6
            attribute=net_weight_g:5000&attribute=volume_ml:1000         |
            query=atta&storeId=3                                         |
            query=atta&storeId=3&availability=OUT_OF_STOCK               | 9
            query=atta&maxPrice=264                                      |
            query=atta&minPrice=265&maxPrice=265                         | 9
            query=atta&storeId=1&minPrice=270&maxPrice=280               |
            query=atta&storeId=2&minPrice=270&maxPrice=280               | 9
            category=staples&sort=PRICE_ASC                              | 7,8,9,10,6
            category=staples&sort=PRICE_DESC                             | 6,10,9,8,7
            category=staples&sort=PRICE_DESC&page=1&size=1               | 10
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
                        .andExpect(jsonPath("$.totalElements").value(6))
                        .andExpect(jsonPath("$.content[5].id").value(id));
            }
        } finally {
            jdbc.update("delete from canonical_products where id = ?", id);
        }
    }

    @Test
    void attributeValuesAreListedForTheFilter() throws Exception {
        mvc.perform(get("/api/v1/product-attributes")).andExpect(status().isOk())
                .andExpect(jsonPath("$[0].key").value("net_weight_g")).andExpect(jsonPath("$[0].value").value("1000"));
    }

    @Test
    void productPriceHistoryKeepsSellersApart() throws Exception {
        String window = "from=2026-11-30T00:00:00Z&to=2026-12-16T00:00:00Z";
        mvc.perform(get("/api/v1/products/9/price-history?" + window)).andExpect(status().isOk())
                .andExpect(jsonPath("$.sellers[*].listing.storeName", is(List.of("ValueBazaar Demo", "DemoMart", "QuickCart Demo"))))
                .andExpect(jsonPath("$.sellers[1].points[*].price", is(List.of(285.00, 265.00))))
                .andExpect(jsonPath("$.sellers[1].summary.priceDrops").value(1));
        mvc.perform(get("/api/v1/products/999/price-history")).andExpect(status().isNotFound());
    }

    @Test
    void productPriceHistoryCanBeDownloadedForASpreadsheet() throws Exception {
        mvc.perform(get("/api/v1/products/9/price-history.csv?from=2026-11-30T00:00:00Z&to=2026-12-16T00:00:00Z")).andExpect(status().isOk())
                .andExpect(header().string("Content-Type", "text/csv;charset=UTF-8"))
                .andExpect(header().string("Content-Disposition", "attachment; filename=\"nexora-prices-9.csv\""))
                .andExpect(content().string(startsWith("\uFEFF\"observed_at\",\"store\",\"listing_title\",\"price\",\"currency\",\"simulated\"\r\n")))
                .andExpect(content().string(containsString(",285.00,\"INR\",\"true\"\r\n")));
        mvc.perform(get("/api/v1/products/999/price-history.csv")).andExpect(status().isNotFound())
                .andExpect(content().contentType("application/problem+json"));
    }

    /** V106: electronics are kept for old lists and histories, but offered nowhere. */
    @Test
    void discontinuedProductsAreHiddenButStillThere() throws Exception {
        mvc.perform(get("/api/v1/products?category=electronics")).andExpect(jsonPath("$.totalElements").value(0));
        mvc.perform(get("/api/v1/products?query=novatek")).andExpect(jsonPath("$.totalElements").value(0));
        mvc.perform(get("/api/v1/listings?query=novatek")).andExpect(jsonPath("$.totalElements").value(0));
        mvc.perform(get("/api/v1/listings?query=novatek&availability=DISCONTINUED")).andExpect(jsonPath("$.totalElements").value(6));
        mvc.perform(get("/api/v1/product-attributes")).andExpect(jsonPath("$[*].key", not(hasItem("storage_gb"))));
        mvc.perform(get("/api/v1/categories"))
                .andExpect(jsonPath("$[*].slug", hasItem("groceries")))
                .andExpect(jsonPath("$[*].slug", not(hasItem("smartphones"))))
                .andExpect(jsonPath("$[*].slug", not(hasItem("electronics"))));
        mvc.perform(get("/api/v1/products/1")).andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("DISCONTINUED")).andExpect(jsonPath("$.inStockOfferCount").value(0));
        mvc.perform(get("/api/v1/products/1/price-history?from=2026-11-30T00:00:00Z&to=2026-12-16T00:00:00Z"))
                .andExpect(jsonPath("$.sellers[*].points[*]", hasSize(6)));
    }

    /** A category somebody has just created must be visible, or nobody could put a product into it. */
    @Test
    void aNewEmptyCategoryIsListed() throws Exception {
        jdbc.update("insert into categories (name, slug) values ('Empty IT', 'empty-it')");
        try {
            mvc.perform(get("/api/v1/categories")).andExpect(jsonPath("$[*].slug", hasItem("empty-it")));
        } finally {
            jdbc.update("delete from categories where slug = 'empty-it'");
        }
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
