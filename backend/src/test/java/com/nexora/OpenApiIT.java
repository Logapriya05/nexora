package com.nexora;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.nexora.support.PostgresIntegrationTest;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.MockMvc;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

/** The API documentation says about logging in what the application really does. */
@PostgresIntegrationTest
class OpenApiIT {

    @Autowired
    MockMvc mvc;

    @Autowired
    ObjectMapper json;

    @Test
    void documentedLoginRulesMatchTheApplication() throws Exception {
        JsonNode api = json.readTree(mvc.perform(get("/v3/api-docs")).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString());
        assertThat(api.at("/info/title").asString()).isEqualTo("NEXORA API");
        assertThat(api.at("/components/securitySchemes/session/in").asString()).isEqualTo("cookie");
        api.get("paths").properties().forEach(path -> {
            JsonNode read = path.getValue().get("get");
            if (read != null && !path.getKey().startsWith("/api/v1/auth/")) {
                boolean documentedAsClosed = read.has("security");
                assertThat(statusForGuest(path.getKey()) == 401).as(path.getKey()).isEqualTo(documentedAsClosed);
            }
        });
        assertThat(api.at("/paths/~1api~1v1~1admin~1sources/post/responses/403").isMissingNode()).isFalse();
    }

    private int statusForGuest(String path) {
        try {
            return mvc.perform(get(path.replaceAll("\\{[^}]+}", "1"))).andReturn().getResponse().getStatus();
        } catch (Exception e) {
            throw new IllegalStateException(path, e);
        }
    }
}
