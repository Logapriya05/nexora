package com.nexora.showcase;

import com.nexora.identity.api.AuthController.UserDto;
import com.nexora.identity.api.SessionLogin;
import com.nexora.identity.service.AccountPrincipal;
import com.nexora.identity.service.AccountService;
import io.swagger.v3.oas.annotations.Operation;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.HttpStatus;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@ConditionalOnProperty("nexora.showcase.enabled")
class DemoController {

    private final AccountService accounts;
    private final SessionLogin sessions;
    private final DemoGuestService guests;
    private final ShowcaseProperties properties;

    DemoController(AccountService accounts, SessionLogin sessions, DemoGuestService guests, ShowcaseProperties properties) {
        this.accounts = accounts;
        this.sessions = sessions;
        this.guests = guests;
        this.properties = properties;
    }

    @Operation(summary = "Try the demo: a private account with a filled shopping list, deleted after a day. Limited like a login")
    @PostMapping("/api/v1/auth/demo")
    @ResponseStatus(HttpStatus.CREATED)
    UserDto start(HttpServletRequest request, HttpServletResponse response) {
        AccountPrincipal guest = accounts.createGuest(properties.guestLifetime());
        guest.eraseCredentials();
        sessions.start(UsernamePasswordAuthenticationToken.authenticated(guest, null, guest.getAuthorities()), request, response);
        guests.prepareAccount();
        return UserDto.from(guest);
    }
}
