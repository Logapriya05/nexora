package com.nexora.common.cache;

import io.lettuce.core.ClientOptions;
import io.lettuce.core.RedisURI;
import io.lettuce.core.SocketOptions;
import java.time.Duration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnExpression;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.data.redis.connection.lettuce.LettuceClientConfiguration;
import org.springframework.data.redis.connection.lettuce.LettuceConnectionFactory;
import org.springframework.data.redis.core.StringRedisTemplate;

/**
 * Exists only when an address is set. Spring Boot's own Redis configuration is excluded in application.yml, because it
 * always creates a client. The connection is opened by the first command, so a missing Redis does not stop the start.
 */
@Configuration
@ConditionalOnExpression("!environment.getProperty('nexora.cache.redis-url', '').isBlank()")
class RedisConfig {

    /** A slow Redis is worse than none: PostgreSQL answers most pages in less than this. */
    private static final Duration COMMAND_TIMEOUT = Duration.ofMillis(200);
    private static final Duration CONNECT_TIMEOUT = Duration.ofMillis(500);

    @Bean
    LettuceConnectionFactory redisConnectionFactory(CacheProperties properties) {
        RedisURI uri = RedisURI.create(properties.redisUrl());
        LettuceClientConfiguration.LettuceClientConfigurationBuilder client = LettuceClientConfiguration.builder()
                .commandTimeout(COMMAND_TIMEOUT)
                .clientOptions(ClientOptions.builder()
                        // Without a connection a command fails at once instead of waiting in a queue.
                        .disconnectedBehavior(ClientOptions.DisconnectedBehavior.REJECT_COMMANDS)
                        .socketOptions(SocketOptions.builder().connectTimeout(CONNECT_TIMEOUT).build())
                        .build());
        if (uri.isSsl()) {
            client.useSsl();
        }
        return new LettuceConnectionFactory(LettuceConnectionFactory.createRedisConfiguration(uri), client.build());
    }

    @Bean
    StringRedisTemplate redisTemplate(LettuceConnectionFactory connections) {
        return new StringRedisTemplate(connections);
    }
}
