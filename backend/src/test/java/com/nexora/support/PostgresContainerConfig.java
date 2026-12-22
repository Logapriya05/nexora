package com.nexora.support;

import jakarta.servlet.http.Cookie;
import java.io.IOException;
import org.springframework.boot.test.autoconfigure.web.servlet.MockMvcBuilderCustomizer;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Bean;
import org.springframework.test.context.DynamicPropertyRegistrar;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;
import org.testcontainers.containers.PostgreSQLContainer;

@TestConfiguration(proxyBeanMethods = false)
public class PostgresContainerConfig {

    /** Same image as docker-compose.yml. */
    public static final String IMAGE = "postgres:16-alpine";

    /** {@code @ServiceConnection} replaces spring.datasource.* with the container's random port. */
    @Bean
    @ServiceConnection
    PostgreSQLContainer<?> postgres() {
        return new PostgreSQLContainer<>(IMAGE);
    }

    /** The mock seller's address for the import worker; these tests run no web server of their own. */
    @Bean(destroyMethod = "stop")
    FakeSellerServer fakeSellerServer() throws IOException {
        return new FakeSellerServer();
    }

    @Bean
    DynamicPropertyRegistrar fakeSellerUrl(FakeSellerServer server) {
        return registry -> {
            registry.add("nexora.mock-seller.base-url", server::url);
            registry.add("nexora.mandi.base-url", server::url);
        };
    }

    /**
     * Feature tests send a matching CSRF cookie and header on every request, as the React app does. Spring's csrf()
     * helper is avoided: it swaps the token repository inside the shared filter chain and would break AuthIT.
     */
    @Bean
    MockMvcBuilderCustomizer csrfByDefault() {
        return builder -> builder.defaultRequest(
                MockMvcRequestBuilders.get("/")
                .cookie(new Cookie("XSRF-TOKEN", "test-token")).header("X-XSRF-TOKEN", "test-token"));
    }
}
