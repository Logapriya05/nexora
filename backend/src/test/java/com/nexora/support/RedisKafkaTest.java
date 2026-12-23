package com.nexora.support;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.test.context.TestPropertySource;

/**
 * {@link PostgresIntegrationTest} with Redis and Kafka as well. All other integration tests run without them, which
 * is how the free hosting runs.
 */
@Target(ElementType.TYPE)
@Retention(RetentionPolicy.RUNTIME)
@PostgresIntegrationTest
@ContextConfiguration(initializers = RedisKafkaContainers.class)
@TestPropertySource(properties = {"nexora.ingestion.kafka-grace=" + RedisKafkaTest.KAFKA_GRACE_SECONDS + "s",
        "nexora.cache.retry-after=500ms"})
public @interface RedisKafkaTest {

    int KAFKA_GRACE_SECONDS = 4;
}
