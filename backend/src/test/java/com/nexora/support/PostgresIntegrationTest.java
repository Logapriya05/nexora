package com.nexora.support;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;

/**
 * Full application against a throwaway PostgreSQL container with all migrations and the demo seed.
 * Every class using this annotation has the same configuration, so Spring caches one context and
 * the whole run needs one container. Name such classes {@code *IT}: they run in {@code mvn verify}.
 */
@Target(ElementType.TYPE)
@Retention(RetentionPolicy.RUNTIME)
@SpringBootTest(properties = {"nexora.auth.demo-password=" + PostgresIntegrationTest.DEMO_PASSWORD,
        "nexora.auth.reviewer-password=" + PostgresIntegrationTest.REVIEWER_PASSWORD,
        "nexora.auth.partner-password=" + PostgresIntegrationTest.PARTNER_PASSWORD,
        "nexora.auth.admin-password=" + PostgresIntegrationTest.ADMIN_PASSWORD,
        "nexora.metrics.token=it-metrics-token", "management.prometheus.metrics.export.enabled=true",
        "nexora.ingestion.poll-interval=100ms", "nexora.ingestion.fetch-retry-delay=5ms",
        "nexora.mandi.api-key=it-key", "nexora.mandi.initial-delay=1d", "nexora.mandi.page-size=2",
        "nexora.mandi.retry-delay=5ms", "nexora.mock-seller.rate-limit-every=0", "nexora.rate-limits.login=1000", "nexora.rate-limits.search=300",
        "nexora.rate-limits.imports=1000", "nexora.rate-limits.alerts=1000", "nexora.rate-limits.optimize=1000"})
@AutoConfigureMockMvc
@Import(PostgresContainerConfig.class)
public @interface PostgresIntegrationTest {

    String DEMO_PASSWORD = "it-demo-password";
    String REVIEWER_PASSWORD = "it-reviewer-password";
    String PARTNER_PASSWORD = "it-partner-password";
    String ADMIN_PASSWORD = "it-admin-password";
}
