package com.nexora.identity.api;

import com.nexora.common.ratelimit.RateLimitFilter;
import com.nexora.common.ratelimit.RateLimitProperties;
import com.nexora.identity.service.AccountService;
import io.micrometer.core.instrument.MeterRegistry;
import jakarta.servlet.DispatcherType;
import java.util.List;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.config.annotation.authentication.configuration.AuthenticationConfiguration;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.AnonymousAuthenticationFilter;
import org.springframework.security.web.authentication.logout.HttpStatusReturningLogoutSuccessHandler;
import org.springframework.security.web.authentication.session.ChangeSessionIdAuthenticationStrategy;
import org.springframework.security.web.authentication.session.CompositeSessionAuthenticationStrategy;
import org.springframework.security.web.authentication.session.SessionAuthenticationStrategy;
import org.springframework.security.web.context.HttpSessionSecurityContextRepository;
import org.springframework.security.web.context.SecurityContextRepository;
import org.springframework.security.web.csrf.CookieCsrfTokenRepository;
import org.springframework.security.web.csrf.CsrfAuthenticationStrategy;
import org.springframework.security.web.csrf.CsrfTokenRepository;
import org.springframework.security.web.csrf.CsrfTokenRequestAttributeHandler;
import org.springframework.security.web.header.writers.ReferrerPolicyHeaderWriter.ReferrerPolicy;
import org.springframework.web.servlet.HandlerExceptionResolver;

/**
 * Session-cookie security (DECISIONS.md D20). Guests can read the catalog; lists need a login; /admin needs a role.
 * Anything not named here needs a login, so a forgotten endpoint is closed rather than open.
 */
@Configuration
public class SecurityConfig {

    /** GET requests that need no login. The API documentation is derived from this list too. */
    static final String[] GUEST_READS = {"/api/v1/home", "/api/v1/categories", "/api/v1/product-attributes",
            "/api/v1/products/**", "/api/v1/listings/**", "/api/v1/sources", "/api/v1/stores", "/api/v1/mandi-prices/**"};

    private static final String[] PAGE_FILES = {"/", "/index.html", "/favicon.svg", "/assets/**"};

    /** The page and Swagger UI load everything from this address, so a script from anywhere else is an attack. */
    private static final String CONTENT_SECURITY_POLICY = "default-src 'self'; img-src 'self' data:; object-src 'none'; "
            + "base-uri 'self'; form-action 'self'; frame-ancestors 'none'";

    @Bean
    SecurityFilterChain securityFilterChain(HttpSecurity http, AccountService accounts, CsrfTokenRepository csrfTokens,
                                            SecurityContextRepository contexts, RateLimitProperties rateLimits,
                                            MeterRegistry meters,
                                            @Qualifier("handlerExceptionResolver") HandlerExceptionResolver errors)
            throws Exception {
        return http
                .authorizeHttpRequests(auth -> auth
                        .dispatcherTypeMatchers(DispatcherType.ERROR).permitAll()
                        .requestMatchers("/api/v1/auth/**").permitAll()
                        .requestMatchers("/api/v1/admin/match-reviews/**").hasAnyRole("REVIEWER", "ADMIN")
                        .requestMatchers("/api/v1/partner/**").hasRole("PARTNER")
                        .requestMatchers("/api/v1/admin/**").hasRole("ADMIN")
                        .requestMatchers(HttpMethod.GET, GUEST_READS).permitAll()
                        // Synthetic products of the demo seller, which the ingestion worker reads over HTTP.
                        .requestMatchers(HttpMethod.GET, "/mock-seller/v1/products").permitAll()
                        .requestMatchers("/actuator/health/**", "/actuator/info").permitAll()
                        .requestMatchers("/actuator/**").hasRole("ADMIN")
                        // The React build, when it is packaged into the application (see Dockerfile). It holds no data.
                        .requestMatchers(HttpMethod.GET, PAGE_FILES).permitAll()
                        // Link previews and uptime checks ask with HEAD first.
                        .requestMatchers(HttpMethod.HEAD, PAGE_FILES).permitAll()
                        .requestMatchers("/v3/api-docs/**", "/swagger-ui.html", "/swagger-ui/**").permitAll()
                        .anyRequest().authenticated())
                .headers(headers -> headers
                        .contentSecurityPolicy(policy -> policy.policyDirectives(CONTENT_SECURITY_POLICY))
                        .referrerPolicy(policy -> policy.policy(ReferrerPolicy.STRICT_ORIGIN_WHEN_CROSS_ORIGIN)))
                .securityContext(context -> context.securityContextRepository(contexts))
                .csrf(csrf -> csrf.csrfTokenRepository(csrfTokens).csrfTokenRequestHandler(eagerCsrfHandler()))
                .addFilterBefore(new AccountRefreshFilter(accounts, errors), AnonymousAuthenticationFilter.class)
                .addFilterAfter(new RateLimitFilter(rateLimits, errors, meters), AnonymousAuthenticationFilter.class)
                .logout(logout -> logout.logoutUrl("/api/v1/auth/logout")
                        .deleteCookies("JSESSIONID")
                        .logoutSuccessHandler(new HttpStatusReturningLogoutSuccessHandler(HttpStatus.NO_CONTENT)))
                // 401 and 403 go through GlobalExceptionHandler, so they are Problem Details like every other error.
                .exceptionHandling(handling -> handling
                        .authenticationEntryPoint((request, response, e) -> errors.resolveException(request, response, null, e))
                        .accessDeniedHandler((request, response, e) -> errors.resolveException(request, response, null, e)))
                .requestCache(cache -> cache.disable())
                .build();
    }

    @Bean
    PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder();
    }

    /** Checks passwords with AccountService and the encoder above; unknown emails take as long as wrong passwords. */
    @Bean
    AuthenticationManager authenticationManager(AuthenticationConfiguration configuration) throws Exception {
        return configuration.getAuthenticationManager();
    }

    @Bean
    SecurityContextRepository securityContextRepository() {
        return new HttpSessionSecurityContextRepository();
    }

    /** Readable by JavaScript on purpose: the page must copy it into the X-XSRF-TOKEN header. */
    @Bean
    CsrfTokenRepository csrfTokenRepository(@Value("${server.servlet.session.cookie.secure:false}") boolean secure) {
        CookieCsrfTokenRepository repository = CookieCsrfTokenRepository.withHttpOnlyFalse();
        repository.setCookieCustomizer(cookie -> cookie.path("/").secure(secure).sameSite("Lax"));
        return repository;
    }

    /** Applied at login: a new session id (session fixation) and a new CSRF token. */
    @Bean
    SessionAuthenticationStrategy sessionAuthenticationStrategy(CsrfTokenRepository csrfTokens) {
        CsrfAuthenticationStrategy newCsrfToken = new CsrfAuthenticationStrategy(csrfTokens);
        newCsrfToken.setRequestHandler(eagerCsrfHandler());
        return new CompositeSessionAuthenticationStrategy(
                List.of(new ChangeSessionIdAuthenticationStrategy(), newCsrfToken));
    }

    /**
     * No deferred loading: a missing token is created and sent as a cookie right away, so the React app always has one.
     * The token is never written into a response body, so the default BREACH masking is not needed.
     */
    private static CsrfTokenRequestAttributeHandler eagerCsrfHandler() {
        CsrfTokenRequestAttributeHandler handler = new CsrfTokenRequestAttributeHandler();
        handler.setCsrfRequestAttributeName(null);
        return handler;
    }
}
