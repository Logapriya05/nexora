package com.nexora;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.nexora.support.PostgresIntegrationTest;
import jakarta.persistence.EntityManagerFactory;
import org.hibernate.SessionFactory;
import org.hibernate.stat.Statistics;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.test.context.support.WithUserDetails;
import org.springframework.test.web.servlet.MockMvc;

/** A page with more rows must not need more queries (the N+1 problem). */
@PostgresIntegrationTest
@WithUserDetails("admin@nexora.local")
class QueryCountIT {

    @Autowired
    MockMvc mvc;

    @Autowired
    ObjectMapper json;

    @Autowired
    EntityManagerFactory entityManagers;

    @ParameterizedTest
    @ValueSource(strings = {"/api/v1/products?", "/api/v1/listings?", "/api/v1/admin/match-reviews?status=MATCHED&"})
    void queriesDoNotGrowWithThePage(String path) throws Exception {
        assertThat(fewestQueries(path, 8)).isEqualTo(fewestQueries(path, 2)).isPositive();
    }

    /** The import worker looks for jobs all the time and is counted too, so the lowest of several counts is the page's own. */
    private long fewestQueries(String path, int size) throws Exception {
        long fewest = Long.MAX_VALUE;
        for (int i = 0; i < 6; i++) {
            fewest = Math.min(fewest, queries(path, size));
        }
        return fewest;
    }

    private long queries(String path, int size) throws Exception {
        Statistics statistics = entityManagers.unwrap(SessionFactory.class).getStatistics();
        statistics.setStatisticsEnabled(true);
        try {
            statistics.clear();
            JsonNode page = json.readTree(mvc.perform(get(path + "size=" + size)).andExpect(status().isOk())
                    .andReturn().getResponse().getContentAsString());
            assertThat(page.get("content")).hasSize(size);
            return statistics.getPrepareStatementCount();
        } finally {
            statistics.setStatisticsEnabled(false);
        }
    }
}
