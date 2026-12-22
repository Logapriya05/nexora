package com.nexora.identity.api;

import com.nexora.identity.domain.UserPreferences;
import com.nexora.identity.service.AccountPrincipal;
import com.nexora.identity.service.AccountService;
import com.nexora.identity.service.CurrentUser;
import io.swagger.v3.oas.annotations.Operation;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import org.springframework.http.HttpStatus;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.context.SecurityContextRepository;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** The caller's own account. Needs a login (SecurityConfig). */
@RestController
@RequestMapping("/api/v1/me")
public class ProfileController {

    /** preferences is null until the user saves some. */
    public record ProfileDto(String email, String displayName, PreferencesDto preferences) {
    }

    public record PreferencesDto(@NotNull @Min(1) @Max(5) Integer maxStores, @NotNull Boolean excludeStale) {
        static PreferencesDto from(UserPreferences p) {
            return new PreferencesDto(p.getMaxStores(), p.isExcludeStale());
        }
    }

    public record RenameRequest(@NotBlank @Size(max = 120) String displayName) {
    }

    public record ChangePasswordRequest(@NotBlank @Size(max = 200) String currentPassword,
                                        @NotBlank @Size(min = 8, max = 72) String newPassword) {
    }

    private final AccountService accounts;
    private final CurrentUser currentUser;
    private final SecurityContextRepository contexts;

    public ProfileController(AccountService accounts, CurrentUser currentUser, SecurityContextRepository contexts) {
        this.accounts = accounts;
        this.currentUser = currentUser;
        this.contexts = contexts;
    }

    @GetMapping
    public ProfileDto profile() {
        return toDto(accounts.findActive(currentUser.requireId()).orElseThrow());
    }

    @PatchMapping
    public ProfileDto rename(@Valid @RequestBody RenameRequest request) {
        return toDto(accounts.rename(currentUser.requireId(), request.displayName()));
    }

    @Operation(summary = "Save what optimization runs use when the request leaves it out")
    @PutMapping("/preferences")
    public PreferencesDto savePreferences(@Valid @RequestBody PreferencesDto request) {
        return PreferencesDto.from(accounts.savePreferences(
                new UserPreferences(currentUser.requireId(), request.maxStores(), request.excludeStale())));
    }

    @Operation(summary = "Change the password; every other session of the account is logged out")
    @PostMapping("/password")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void changePassword(@Valid @RequestBody ChangePasswordRequest body, HttpServletRequest request,
                               HttpServletResponse response) {
        AccountPrincipal account = accounts.changePassword(currentUser.requireId(), body.currentPassword(), body.newPassword());
        account.eraseCredentials();
        // Without this the session making the change would be logged out too.
        SecurityContext context = SecurityContextHolder.createEmptyContext();
        context.setAuthentication(UsernamePasswordAuthenticationToken.authenticated(account, null, account.getAuthorities()));
        SecurityContextHolder.setContext(context);
        contexts.saveContext(context, request, response);
    }

    private ProfileDto toDto(AccountPrincipal account) {
        return new ProfileDto(account.getUsername(), account.getDisplayName(),
                accounts.findPreferences(account.getId()).map(PreferencesDto::from).orElse(null));
    }
}
