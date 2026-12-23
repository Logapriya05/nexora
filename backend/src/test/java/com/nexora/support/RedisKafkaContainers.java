package com.nexora.support;

import org.springframework.boot.test.util.TestPropertyValues;
import org.springframework.context.ApplicationContextInitializer;
import org.springframework.context.ConfigurableApplicationContext;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.kafka.KafkaContainer;
import org.testcontainers.lifecycle.Startables;

/**
 * Starts Redis and Kafka before the application context: their addresses decide which beans exist, and that is settled
 * earlier than the point where container beans would report them. Testcontainers removes both at the end of the run.
 */
public class RedisKafkaContainers implements ApplicationContextInitializer<ConfigurableApplicationContext> {

    /** Same images as docker-compose.yml. */
    public static final GenericContainer<?> REDIS = new GenericContainer<>("redis:8-alpine").withExposedPorts(6379);
    /** A second try, because the container sometimes runs its start script while it is still being written ("Text file busy"). */
    public static final KafkaContainer KAFKA = new KafkaContainer("apache/kafka-native:4.1.1").withStartupAttempts(3);

    @Override
    public void initialize(ConfigurableApplicationContext context) {
        Startables.deepStart(REDIS, KAFKA).join();
        TestPropertyValues.of("nexora.cache.redis-url=redis://" + REDIS.getHost() + ":" + REDIS.getFirstMappedPort(),
                "spring.kafka.bootstrap-servers=" + KAFKA.getBootstrapServers()).applyTo(context);
    }

    /** The container stops answering but its port stays open: the slowest kind of failure. */
    public static void whilePaused(GenericContainer<?> container, ThrowingRunnable action) throws Exception {
        container.getDockerClient().pauseContainerCmd(container.getContainerId()).exec();
        try {
            action.run();
        } finally {
            container.getDockerClient().unpauseContainerCmd(container.getContainerId()).exec();
        }
    }

    @FunctionalInterface
    public interface ThrowingRunnable {
        void run() throws Exception;
    }
}
