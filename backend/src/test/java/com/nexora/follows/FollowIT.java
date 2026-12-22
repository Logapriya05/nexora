package com.nexora.follows;

import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.is;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.nexora.support.PostgresIntegrationTest;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.test.context.support.WithUserDetails;
import org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors;
import org.springframework.test.web.servlet.MockMvc;

@PostgresIntegrationTest
@WithUserDetails("demo@nexora.local")
class FollowIT {

    private static final String PATH = "/api/v1/followed-products";

    @Autowired
    MockMvc mvc;

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    UserDetailsService users;

    @AfterEach
    void cleanUp() {
        jdbc.update("delete from product_follows");
        jdbc.update("delete from canonical_products where brand = 'Followtest'");
    }

    @Test
    void followingTwiceAndUnfollowingTwiceAreHarmless() throws Exception {
        for (int productId : List.of(1, 6, 1)) {
            mvc.perform(put(PATH + "/" + productId)).andExpect(status().isNoContent());
        }
        mvc.perform(get(PATH)).andExpect(jsonPath("$[*].productId", is(List.of(6, 1))))
                .andExpect(jsonPath("$[1].lowestPrice").value(22999.00))
                .andExpect(jsonPath("$[1].inStockOfferCount").value(2));
        for (int i = 0; i < 2; i++) {
            mvc.perform(delete(PATH + "/6")).andExpect(status().isNoContent());
        }
        mvc.perform(get(PATH)).andExpect(jsonPath("$[*].productId", is(List.of(1))));
        mvc.perform(put(PATH + "/999999")).andExpect(status().isNotFound());
    }

    @Test
    void followsArePrivate() throws Exception {
        var other = SecurityMockMvcRequestPostProcessors.user(users.loadUserByUsername("reviewer@nexora.local"));
        mvc.perform(put(PATH + "/1")).andExpect(status().isNoContent());
        mvc.perform(get(PATH).with(other)).andExpect(jsonPath("$", hasSize(0)));
        mvc.perform(delete(PATH + "/1").with(other)).andExpect(status().isNoContent());
        mvc.perform(get(PATH)).andExpect(jsonPath("$", hasSize(1)));
    }

    @Test
    void theLimitIsNotExceeded() throws Exception {
        jdbc.update("insert into canonical_products (category_id, brand, model, normalized_title)"
                + " select 5, 'Followtest', 'M' || n, 'followtest m' || n from generate_series(1, 100) n");
        jdbc.update("insert into product_follows select 1, id, now() from canonical_products where brand = 'Followtest'");
        mvc.perform(put(PATH + "/1")).andExpect(status().isConflict());
        mvc.perform(get(PATH)).andExpect(jsonPath("$", hasSize(100)));
        Long followed = jdbc.queryForObject("select min(canonical_product_id) from product_follows", Long.class);
        mvc.perform(put(PATH + "/" + followed)).andExpect(status().isNoContent());
    }
}
