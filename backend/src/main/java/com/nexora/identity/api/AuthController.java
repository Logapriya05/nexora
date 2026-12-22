package com.nexora.identity.api;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import com.nexora.identity.service.AccountPrincipal;
import com.nexora.identity.service.AccountService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.util.List;

@Tag(name = "Authentication", description = "Session-cookie login. State-changing calls need the X-XSRF-TOKEN header")
@RestController
@RequestMapping("/api/v1/auth")
public class AuthController {

    public record RegisterRequest(@NotBlank @Email @Size(max = 320) String email,
                                  @NotBlank @Size(max = 120) String displayName,
                                  @NotBlank @Size(min = 8, max = 72) String password) {
    }

    public record LoginRequest(@NotBlank @Size(max = 320) String email, @NotBlank @Size(max = 200) String password) {
    }

    public record UserDto(long id, String email, String displayName, List<String> roles, boolean guest) {
        public static UserDto from(AccountPrincipal account) {
            return new UserDto(account.getId(), account.getUsername(), account.getDisplayName(),
                    account.getAuthorities().stream().map(GrantedAuthority::getAuthority)
                            .map(authority -> authority.substring("ROLE_".length())).sorted().toList(), account.isGuest());
        }
    }

    /** user is null for a visitor who is not logged in; demo: "Try the demo" is available. */
    public record SessionDto(UserDto user, boolean demo) {
    }

    private final AccountService accounts;
    private final AuthenticationManager authenticationManager;
    private final SessionLogin sessions;
    private final boolean demo;

    public AuthController(AccountService accounts, AuthenticationManager authenticationManager,
                          SessionLogin sessions, @Value("${nexora.showcase.enabled:false}") boolean demo) {
        this.accounts = accounts;
        this.authenticationManager = authenticationManager;
        this.sessions = sessions;
        this.demo = demo;
    }

    @Operation(summary = "Who is logged in (user is null for a guest); also sets the XSRF-TOKEN cookie")
    @GetMapping("/session")
    public SessionDto session(@AuthenticationPrincipal AccountPrincipal account) {
        return new SessionDto(account == null ? null : UserDto.from(account), demo);
    }

    @Operation(summary = "Create a USER account; 409 if the email is taken. Does not log in")
    @PostMapping("/register")
    @ResponseStatus(HttpStatus.CREATED)
    public UserDto register(@Valid @RequestBody RegisterRequest request) {
        return UserDto.from(accounts.register(request.email(), request.displayName(), request.password()));
    }

    @Operation(summary = "Log in; the session cookie is replaced. 401 for any wrong email or password")
    @PostMapping("/login")
    public UserDto login(@Valid @RequestBody LoginRequest body, HttpServletRequest request, HttpServletResponse response) {
        Authentication authentication = authenticationManager.authenticate(
                UsernamePasswordAuthenticationToken.unauthenticated(body.email(), body.password()));
        sessions.start(authentication, request, response);
        return UserDto.from((AccountPrincipal) authentication.getPrincipal());
    }
}
