package com.nexora.support;

import org.springframework.boot.test.util.TestPropertyValues;
import org.springframework.context.ApplicationContextInitializer;
import org.springframework.context.ConfigurableApplicationContext;
import org.testcontainers.containers.GenericContainer;

/**
 * Starts Redis before the application context: its address decides which beans exist, and that is settled earlier than
 * the point where a container bean would report it. Testcontainers removes it at the end of the run.
 */
public class RedisContainer implements ApplicationContextInitializer<ConfigurableApplicationContext> {

    /** Same image as docker-compose.yml. */
    public static final GenericContainer<?> REDIS = new GenericContainer<>("redis:8-alpine").withExposedPorts(6379);

    @Override
    public void initialize(ConfigurableApplicationContext context) {
        REDIS.start();
        TestPropertyValues.of("nexora.cache.redis-url=redis://" + REDIS.getHost() + ":" + REDIS.getFirstMappedPort())
                .applyTo(context);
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
