package com.nexora.identity.api;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.authentication.session.SessionAuthenticationStrategy;
import org.springframework.security.web.context.SecurityContextRepository;
import org.springframework.stereotype.Component;

/** Turns a checked identity into a logged-in session, with a new session id and CSRF token. */
@Component
public class SessionLogin {

    private final SessionAuthenticationStrategy strategy;
    private final SecurityContextRepository contexts;

    SessionLogin(SessionAuthenticationStrategy strategy, SecurityContextRepository contexts) {
        this.strategy = strategy;
        this.contexts = contexts;
    }

    public void start(Authentication authentication, HttpServletRequest request, HttpServletResponse response) {
        strategy.onAuthentication(authentication, request, response);
        SecurityContext context = SecurityContextHolder.createEmptyContext();
        context.setAuthentication(authentication);
        SecurityContextHolder.setContext(context);
        contexts.saveContext(context, request, response);
    }
}
