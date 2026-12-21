package com.nexora.identity.service;

import org.springframework.security.authentication.AuthenticationCredentialsNotFoundException;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;

/** Who is calling. Services use this id for ownership checks and attribution, never an id from the request. */
@Component
public class CurrentUser {

    public long requireId() {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication != null && authentication.getPrincipal() instanceof AccountPrincipal account) {
            return account.getId();
        }
        throw new AuthenticationCredentialsNotFoundException("Log in to use this endpoint");
    }
}
