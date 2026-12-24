package com.nexora.identity.api;

import com.nexora.identity.service.AccountPrincipal;
import com.nexora.identity.service.AccountService;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import java.io.IOException;
import java.util.Optional;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.filter.OncePerRequestFilter;
import org.springframework.web.servlet.HandlerExceptionResolver;

/**
 * Re-reads the account on every logged-in request, so removing a role, disabling an account or changing the password
 * works on sessions that are already open. Costs one primary-key query. Not a @Component: it must run only inside the security chain.
 */
class AccountRefreshFilter extends OncePerRequestFilter {

    private final AccountService accounts;
    private final HandlerExceptionResolver errors;

    AccountRefreshFilter(AccountService accounts, HandlerExceptionResolver errors) {
        this.accounts = accounts;
        this.errors = errors;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response,
                                    FilterChain chain) throws ServletException, IOException {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication != null && authentication.getPrincipal() instanceof AccountPrincipal stored) {
            SecurityContext context = SecurityContextHolder.createEmptyContext();
            Optional<AccountPrincipal> current;
            try {
                current = accounts.findActive(stored.getId()).filter(account -> account.hasSameCredentialsAs(stored));
            } catch (RuntimeException e) {
                // Without the account nothing is allowed, but the session stays: usually the database is only away for a moment.
                errors.resolveException(request, response, null, e);
                return;
            }
            if (current.isPresent()) {
                AccountPrincipal account = current.get();
                account.eraseCredentials();
                context.setAuthentication(
                        UsernamePasswordAuthenticationToken.authenticated(account, null, account.getAuthorities()));
            } else {
                HttpSession session = request.getSession(false);
                if (session != null) {
                    session.invalidate();
                }
            }
            SecurityContextHolder.setContext(context);
        }
        chain.doFilter(request, response);
    }
}
