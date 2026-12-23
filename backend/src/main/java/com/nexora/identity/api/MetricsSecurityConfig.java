package com.nexora.identity.api;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpHeaders;
import org.springframework.security.authorization.AuthorizationDecision;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.web.servlet.HandlerExceptionResolver;

/**
 * Prometheus is a program and has no session, so it shows a token instead (DECISIONS.md D47). The token opens only this one
 * address. Without NEXORA_METRICS_TOKEN nobody can read it.
 */
@Configuration
class MetricsSecurityConfig {

    @Bean
    @Order(1)
    SecurityFilterChain metricsFilterChain(HttpSecurity http, @Value("${nexora.metrics.token:}") String token,
                                           @Qualifier("handlerExceptionResolver") HandlerExceptionResolver errors) throws Exception {
        byte[] expected = ("Bearer " + token).getBytes(StandardCharsets.UTF_8);
        return http
                .securityMatcher("/actuator/prometheus")
                .authorizeHttpRequests(auth -> auth.anyRequest().access((user, context) -> {
                    String given = context.getRequest().getHeader(HttpHeaders.AUTHORIZATION);
                    // isEqual takes the same time wherever the first difference is.
                    return new AuthorizationDecision(!token.isBlank() && given != null
                            && MessageDigest.isEqual(expected, given.getBytes(StandardCharsets.UTF_8)));
                }))
                .csrf(csrf -> csrf.disable())
                .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .exceptionHandling(handling -> handling
                        .authenticationEntryPoint((request, response, e) -> errors.resolveException(request, response, null, e))
                        .accessDeniedHandler((request, response, e) -> errors.resolveException(request, response, null, e)))
                .build();
    }
}
