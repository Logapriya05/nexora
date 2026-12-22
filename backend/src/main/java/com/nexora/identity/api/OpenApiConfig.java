package com.nexora.identity.api;

import io.swagger.v3.oas.models.Components;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.Operation;
import io.swagger.v3.oas.models.PathItem.HttpMethod;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.responses.ApiResponse;
import io.swagger.v3.oas.models.security.SecurityRequirement;
import io.swagger.v3.oas.models.security.SecurityScheme;
import java.util.Arrays;
import org.springdoc.core.customizers.OpenApiCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.util.AntPathMatcher;

/** Title and login rules of the API documentation at /swagger-ui.html. The rules themselves are in SecurityConfig. */
@Configuration
class OpenApiConfig {

    private static final String SESSION = "session";
    private static final AntPathMatcher PATHS = new AntPathMatcher();

    @Bean
    OpenAPI nexoraApi() {
        return new OpenAPI()
                .info(new Info().title("NEXORA API").version("v1").description("""
                        Price comparison, price history, alerts and basket optimization.

                        Log in with POST /api/v1/auth/login; the session is an HttpOnly cookie. Requests that change something \
                        also need the value of the XSRF-TOKEN cookie in the X-XSRF-TOKEN header. \
                        Errors are RFC 9457 problem details."""))
                .components(new Components().addSecuritySchemes(SESSION, new SecurityScheme()
                        .type(SecurityScheme.Type.APIKEY).in(SecurityScheme.In.COOKIE).name("JSESSIONID")));
    }

    @Bean
    OpenApiCustomizer loginRules() {
        return api -> api.getPaths().forEach((path, item) ->
                item.readOperationsMap().forEach((method, operation) -> describe(path, method, operation)));
    }

    private static void describe(String path, HttpMethod method, Operation operation) {
        if (isOpen(path, method)) {
            return;
        }
        operation.addSecurityItem(new SecurityRequirement().addList(SESSION));
        operation.getResponses().addApiResponse("401", new ApiResponse().description("Not logged in"));
        String role = roleFor(path);
        if (role != null) {
            operation.getResponses().addApiResponse("403", new ApiResponse().description("Needs the role " + role));
        }
    }

    private static boolean isOpen(String path, HttpMethod method) {
        return PATHS.match("/api/v1/auth/**", path) || PATHS.match("/mock-seller/**", path)
                || method == HttpMethod.GET && Arrays.stream(SecurityConfig.GUEST_READS).anyMatch(p -> PATHS.match(p, path));
    }

    private static String roleFor(String path) {
        if (PATHS.match("/api/v1/admin/match-reviews/**", path)) {
            return "REVIEWER or ADMIN";
        }
        if (PATHS.match("/api/v1/admin/**", path)) {
            return "ADMIN";
        }
        return PATHS.match("/api/v1/partner/**", path) ? "PARTNER" : null;
    }
}
