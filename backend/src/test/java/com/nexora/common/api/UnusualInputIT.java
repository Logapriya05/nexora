package com.nexora.common.api;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.nexora.support.PostgresIntegrationTest;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.test.context.support.WithUserDetails;
import org.springframework.test.web.servlet.MockMvc;

/** Input no page sends. It is the caller's mistake, so the answer is 400 and never 500. */
@PostgresIntegrationTest
@WithUserDetails("demo@nexora.local")
class UnusualInputIT {

    @Autowired
    MockMvc mvc;

    @Autowired
    JdbcTemplate jdbc;

    @ParameterizedTest
    @CsvSource({"/api/v1/products,page,2000000000", "/api/v1/listings,page,2000000000", "/api/v1/products,minPrice,1e999999",
            "/api/v1/listings,maxPrice,1e999999", "/api/v1/products,maxPrice,1e-999999"})
    void numbersBeyondAnySense(String path, String parameter, String value) throws Exception {
        mvc.perform(get(path).param(parameter, value))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.title").value("Invalid request"));
    }

    @Test
    void theLastPageAllowedIsEmptyAndNotAnError() throws Exception {
        mvc.perform(get("/api/v1/products").param("page", "1000000").param("size", "50"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.content").isEmpty());
    }

    @Test
    void invisibleCharactersThatCannotBeStored() throws Exception {
        mvc.perform(get("/api/v1/mandi-prices/markets").param("commodity", "Onion\0")).andExpect(status().isBadRequest());
        mvc.perform(post("/api/v1/shopping-lists").contentType(MediaType.APPLICATION_JSON).content("{\"name\":\"a\\u0000b\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail").value("The text contains a character that cannot be stored"));
    }

    @Test
    void halfAPackIsRefusedAndNotRoundedDown() throws Exception {
        Long list = jdbc.queryForObject("insert into shopping_lists (user_id, name, created_at, updated_at)"
                + " select id, 'Half a pack', now(), now() from users where email = 'demo@nexora.local' returning id", Long.class);
        try {
            mvc.perform(post("/api/v1/shopping-lists/{id}/items", list).contentType(MediaType.APPLICATION_JSON)
                    .content("{\"productId\":6,\"quantity\":1.5}")).andExpect(status().isBadRequest());
        } finally {
            jdbc.update("delete from shopping_lists where id = ?", list);
        }
    }
}
