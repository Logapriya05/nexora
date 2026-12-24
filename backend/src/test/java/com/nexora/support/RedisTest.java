package com.nexora.support;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.test.context.TestPropertySource;

/**
 * {@link PostgresIntegrationTest} with Redis as well. All other integration tests run without it, which is
 * how the free hosting runs.
 */
@Target(ElementType.TYPE)
@Retention(RetentionPolicy.RUNTIME)
@PostgresIntegrationTest
@ContextConfiguration(initializers = RedisContainer.class)
@TestPropertySource(properties = "nexora.cache.retry-after=500ms")
public @interface RedisTest {
}
