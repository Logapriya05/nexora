package com.nexora.common.api;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.nexora.support.PostgresIntegrationTest;
import com.zaxxer.hikari.HikariDataSource;
import java.sql.Connection;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.RequestBuilder;

/** Takes every connection away, which looks to a request like a database that does not answer. */
@PostgresIntegrationTest
class DatabaseOutageIT {

    @Autowired
    MockMvc mvc;

    @Autowired
    HikariDataSource database;

    @Test
    void withoutADatabaseTheAnswerIsTryAgainAndNotAnError() throws Exception {
        MockHttpSession session = (MockHttpSession) mvc.perform(post("/api/v1/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"demo@nexora.local\",\"password\":\"" + PostgresIntegrationTest.DEMO_PASSWORD + "\"}"))
                .andExpect(status().isOk()).andReturn().getRequest().getSession(false);
        long timeout = database.getConnectionTimeout();
        List<Connection> all = new ArrayList<>();
        try {
            for (int i = 0; i < database.getMaximumPoolSize(); i++) {
                all.add(database.getConnection());
            }
            database.getHikariConfigMXBean().setConnectionTimeout(300);
            expectUnavailable(get("/api/v1/products"));
            expectUnavailable(get("/api/v1/shopping-lists").session(session));
            // The password was never checked, so it must not be called wrong.
            expectUnavailable(post("/api/v1/auth/login").contentType(MediaType.APPLICATION_JSON)
                    .content("{\"email\":\"demo@nexora.local\",\"password\":\"whatever\"}"));
        } finally {
            database.getHikariConfigMXBean().setConnectionTimeout(timeout);
            for (Connection connection : all) {
                connection.close();
            }
        }
        mvc.perform(get("/api/v1/shopping-lists").session(session)).andExpect(status().isOk()); // still logged in
    }

    private void expectUnavailable(RequestBuilder request) throws Exception {
        mvc.perform(request)
                .andExpect(status().isServiceUnavailable())
                .andExpect(header().string(HttpHeaders.RETRY_AFTER, "5"))
                .andExpect(jsonPath("$.title").value("Temporarily unavailable"));
    }
}
