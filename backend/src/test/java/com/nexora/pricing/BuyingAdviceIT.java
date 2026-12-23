package com.nexora.pricing;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.nexora.support.PostgresIntegrationTest;
import java.util.Arrays;
import java.util.Collections;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.annotation.Transactional;

/** Each test makes its own product, so the times can be relative to now. Rolled back afterwards. */
@PostgresIntegrationTest
@Transactional
class BuyingAdviceIT {

    @Autowired
    MockMvc mvc;

    @Autowired
    JdbcTemplate jdbc;

    private long product() {
        return jdbc.queryForObject("""
                insert into canonical_products (category_id, brand, model, normalized_title)
                values ((select min(id) from categories), 'Advice', 'Test', 'advice test') returning id
                """, Long.class);
    }

    /** @param dailyPrices from yesterday backwards; null = not seen that day */
    private void offer(long productId, String availability, String price, String lastSeen, String... dailyPrices) {
        long sourceProductId = jdbc.queryForObject("""
                insert into source_products (source_id, external_product_id, last_seen_at)
                values ((select source_id from stores where id = 1), gen_random_uuid()::text, now()) returning id
                """, Long.class);
        long listingId = jdbc.queryForObject("""
                insert into listings (source_product_id, store_id, canonical_product_id, match_status, title,
                                      current_price, currency, availability, last_observed_at)
                values (?, 1, ?, 'MATCHED', 'Advice Test', ?::numeric, 'INR', ?, now() - ?::interval) returning id
                """, Long.class, sourceProductId, productId, price, availability, lastSeen);
        for (int i = 0; i < dailyPrices.length; i++) {
            if (dailyPrices[i] != null) {
                jdbc.update("""
                        insert into price_observations (listing_id, price, currency, observed_at)
                        values (?, ?::numeric, 'INR', (date_trunc('day', now() at time zone 'Asia/Kolkata')
                                - ? * interval '1 day' + interval '12 hours') at time zone 'Asia/Kolkata')
                        """, listingId, dailyPrices[i], i + 1);
            }
        }
    }

    private static String[] every(int days, String price) {
        return Collections.nCopies(days, price).toArray(String[]::new);
    }

    private ResultActions advice(long productId) throws Exception {
        return mvc.perform(get("/api/v1/products/" + productId + "/buying-advice")).andExpect(status().isOk());
    }

    @Test
    void aPriceBelowTheUsualOneIsWorthBuying() throws Exception {
        long id = product();
        offer(id, "IN_STOCK", "90.00", "1 minute", every(20, "100.00"));
        offer(id, "IN_STOCK", "120.00", "1 minute", every(20, "120.00"));
        advice(id).andExpect(jsonPath("$.verdict").value("BUY_NOW")).andExpect(jsonPath("$.price").value(90.00))
                .andExpect(jsonPath("$.usualPrice").value(100.00)).andExpect(jsonPath("$.percentFromUsual").value(-10.00))
                .andExpect(jsonPath("$.daysCompared").value(20)).andExpect(jsonPath("$.cheaperDays").value(0));
    }

    @Test
    void aSoldOutCheapStoreDoesNotMakeTodayLookDear() throws Exception {
        long id = product();
        offer(id, "IN_STOCK", "100.00", "1 minute", every(20, "100.00"));
        offer(id, "OUT_OF_STOCK", "70.00", "1 minute", every(20, "70.00"));
        advice(id).andExpect(jsonPath("$.verdict").value("USUAL_PRICE")).andExpect(jsonPath("$.lowest").value(100.00));
    }

    @Test
    void onlyTheLastSixtyDaysCount() throws Exception {
        long id = product();
        String[] prices = every(90, "50.00");
        Arrays.fill(prices, 0, 60, "100.00");
        offer(id, "IN_STOCK", "110.00", "1 minute", prices);
        advice(id).andExpect(jsonPath("$.verdict").value("WAIT")).andExpect(jsonPath("$.daysCompared").value(60))
                .andExpect(jsonPath("$.lowest").value(100.00));
    }

    @Test
    void anOldPriceGivesNoAdvice() throws Exception {
        long id = product();
        offer(id, "IN_STOCK", "90.00", "8 days", every(20, "100.00"));
        advice(id).andExpect(jsonPath("$.verdict").value("NO_CURRENT_PRICE")).andExpect(jsonPath("$.price").isEmpty());
    }

    @Test
    void aFewPricesAreNotEnough() throws Exception {
        long id = product();
        offer(id, "IN_STOCK", "90.00", "1 minute", "100.00", null, null, null, null, null, "100.00");
        advice(id).andExpect(jsonPath("$.verdict").value("NOT_ENOUGH_HISTORY")).andExpect(jsonPath("$.daysCompared").value(2));
    }

    @Test
    void unknownProductIsNotFound() throws Exception {
        mvc.perform(get("/api/v1/products/999999/buying-advice")).andExpect(status().isNotFound());
        mvc.perform(get("/api/v1/products/0/buying-advice")).andExpect(status().isBadRequest());
    }
}
