package com.nexora.common.ratelimit;

import io.micrometer.core.instrument.MeterRegistry;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.List;
import org.springframework.http.HttpMethod;
import org.springframework.lang.NonNull;
import org.springframework.security.authentication.AnonymousAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.servlet.util.matcher.PathPatternRequestMatcher;
import org.springframework.security.web.util.matcher.RequestMatcher;
import org.springframework.web.filter.OncePerRequestFilter;
import org.springframework.web.servlet.HandlerExceptionResolver;

/**
 * Limits the expensive endpoints (DECISIONS.md D30). Not a @Component: it runs inside the security chain, after the
 * session is read, so that logged-in users behind one address do not share a limit.
 */
public class RateLimitFilter extends OncePerRequestFilter {

    private static final int MAX_KEYS = 10_000;

    private record Limit(String name, boolean perAddress, TokenBuckets buckets, List<RequestMatcher> requests) {
    }

    private final List<Limit> limits;
    private final HandlerExceptionResolver errors;
    private final MeterRegistry meters;

    public RateLimitFilter(RateLimitProperties perMinute, HandlerExceptionResolver errors, MeterRegistry meters) {
        this.errors = errors;
        this.meters = meters;
        this.limits = List.of(
                limit("login", true, perMinute.login(), post("/api/v1/auth/login"), post("/api/v1/auth/register"),
                        post("/api/v1/auth/demo"),
                        post("/api/v1/me/password")),
                limit("search", false, perMinute.search(), request(HttpMethod.GET, "/api/v1/products"),
                        request(HttpMethod.GET, "/api/v1/listings"),
                        request(HttpMethod.GET, "/api/v1/home"),
                        request(HttpMethod.GET, "/api/v1/mandi-prices/**")),
                limit("import", false, perMinute.imports(), post("/api/v1/admin/ingestion-jobs/**"),
                        post("/api/v1/partner/feeds")),
                limit("alert", false, perMinute.alerts(), post("/api/v1/price-alerts"),
                        request(HttpMethod.PATCH, "/api/v1/price-alerts/*")),
                limit("optimize", false, perMinute.optimize(), post("/api/v1/shopping-lists/*/optimization-runs")));
    }

    private static Limit limit(String name, boolean perAddress, int perMinute, RequestMatcher... requests) {
        return new Limit(name, perAddress, perMinute == 0 ? null : new TokenBuckets(perMinute, MAX_KEYS, System::nanoTime),
                List.of(requests));
    }

    private static RequestMatcher post(String pattern) {
        return request(HttpMethod.POST, pattern);
    }

    private static RequestMatcher request(HttpMethod method, String pattern) {
        return PathPatternRequestMatcher.withDefaults().matcher(method, pattern);
    }

    @Override
    protected void doFilterInternal(@NonNull HttpServletRequest request, @NonNull HttpServletResponse response,
                                    @NonNull FilterChain chain) throws ServletException, IOException {
        for (Limit limit : limits) {
            if (limit.buckets() != null && limit.requests().stream().anyMatch(matcher -> matcher.matches(request))) {
                long wait = limit.buckets().tryAcquire(callerOf(request, limit.perAddress()));
                if (wait > 0) {
                    meters.counter("nexora.rate.limited", "limit", limit.name()).increment();
                    errors.resolveException(request, response, null, new TooManyRequestsException(wait));
                    return;
                }
                break;
            }
        }
        chain.doFilter(request, response);
    }

    private static String callerOf(HttpServletRequest request, boolean perAddress) {
        Authentication user = SecurityContextHolder.getContext().getAuthentication();
        return perAddress || user == null || user instanceof AnonymousAuthenticationToken
                ? "address:" + request.getRemoteAddr() : "user:" + user.getName();
    }
}
