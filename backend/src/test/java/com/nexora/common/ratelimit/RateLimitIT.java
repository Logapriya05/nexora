package com.nexora.common.ratelimit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;

import com.nexora.support.PostgresIntegrationTest;
import io.micrometer.core.instrument.MeterRegistry;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.web.servlet.MockMvc;

/** The filter in the real chain. The tests run with 300 searches per minute (PostgresIntegrationTest). */
@PostgresIntegrationTest
class RateLimitIT {

    @Autowired
    MockMvc mvc;

    @Autowired
    MeterRegistry meters;

    private MockHttpServletResponse call(String address, String path) throws Exception {
        return mvc.perform(get(path).with(request -> {
            request.setRemoteAddr(address);
            return request;
        })).andReturn().getResponse();
    }

    @Test
    void tooManySearchesFromOneAddressGet429() throws Exception {
        MockHttpServletResponse response = call("203.0.113.7", "/api/v1/products?size=1");
        int allowed = 0;
        while (response.getStatus() == 200 && allowed < 2000) {
            allowed++;
            response = call("203.0.113.7", "/api/v1/products?size=1");
        }
        assertThat(allowed).isGreaterThanOrEqualTo(300);
        assertThat(response.getStatus()).isEqualTo(429);
        assertThat(response.getHeader("Retry-After")).isEqualTo("1");
        assertThat(response.getContentType()).startsWith("application/problem+json");
        assertThat(meters.counter("nexora.rate.limited", "limit", "search").count()).isPositive();

        assertThat(call("203.0.113.8", "/api/v1/products?size=1").getStatus()).as("another address").isEqualTo(200);
        assertThat(call("203.0.113.7", "/api/v1/products/1").getStatus()).as("not a search").isEqualTo(200);
    }
}
