package com.nexora.identity;

import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.nexora.support.PostgresIntegrationTest;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.MockMvc;

/** Prometheus reads the metrics with a token, and the token opens nothing else. */
@PostgresIntegrationTest
class MetricsAccessIT {

    private static final String TOKEN = "Bearer it-metrics-token";

    @Autowired
    MockMvc mvc;

    @Test
    void onlyTheTokenOpensTheMetricsForPrometheus() throws Exception {
        mvc.perform(get("/actuator/prometheus")).andExpect(status().isUnauthorized());
        mvc.perform(get("/actuator/prometheus").header("Authorization", "Bearer wrong")).andExpect(status().isUnauthorized());
        mvc.perform(get("/actuator/prometheus").header("Authorization", TOKEN)).andExpect(status().isOk())
                .andExpect(content().string(containsString("nexora_ingestion_queue")));
    }

    @Test
    void theTokenIsNoLogin() throws Exception {
        mvc.perform(get("/actuator/metrics").header("Authorization", TOKEN)).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/v1/admin/users").header("Authorization", TOKEN)).andExpect(status().isUnauthorized());
    }
}
