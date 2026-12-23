package com.nexora.identity.service;

import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;
import com.nexora.common.api.ConflictException;
import com.nexora.common.api.InvalidRequestException;
import com.nexora.identity.domain.UserAccount;
import com.nexora.identity.domain.UserAccountRepository;
import com.nexora.identity.domain.UserPreferences;
import com.nexora.identity.domain.UserPreferencesRepository;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Accounts for Spring Security (lookup by email), self-registration, and changes to one's own account. */
@Service
public class AccountService implements UserDetailsService {

    /** BCrypt only reads the first 72 bytes, so anything longer would be silently truncated. */
    static final int MAX_PASSWORD_BYTES = 72;

    private final UserAccountRepository accounts;
    private final UserPreferencesRepository preferences;
    private final PasswordEncoder passwordEncoder;
    private final Clock clock;

    public AccountService(UserAccountRepository accounts, UserPreferencesRepository preferences,
                          PasswordEncoder passwordEncoder, Clock clock) {
        this.accounts = accounts;
        this.preferences = preferences;
        this.passwordEncoder = passwordEncoder;
        this.clock = clock;
    }

    @Override
    public UserDetails loadUserByUsername(String email) {
        return accounts.findByEmail(normalize(email))
                .filter(account -> account.getPasswordHash() != null && !account.isGuest())
                .map(AccountPrincipal::new)
                .orElseThrow(() -> new UsernameNotFoundException("No account with a password for this email"));
    }

    /** Current state of an account, or empty if it was deleted, disabled or lost its password. */
    public Optional<AccountPrincipal> findActive(long id) {
        return accounts.findWithRolesById(id)
                .filter(account -> account.isActive() && account.getPasswordHash() != null)
                .map(AccountPrincipal::new);
    }

    public AccountPrincipal register(String email, String displayName, String password) {
        checkLength(password);
        String normalized = normalize(email);
        if (accounts.existsByEmail(normalized)) {
            throw emailTaken();
        }
        try {
            return new AccountPrincipal(accounts.save(new UserAccount(normalized, displayName.trim(),
                    passwordEncoder.encode(password), clock.instant())));
        } catch (DataIntegrityViolationException e) {
            throw emailTaken(); // two registrations raced; the unique index decided
        }
    }

    /** A throwaway account for one visitor of the demo. */
    public AccountPrincipal createGuest(Duration lifetime) {
        Instant now = clock.instant();
        return new AccountPrincipal(accounts.save(UserAccount.guest(
                "guest-" + UUID.randomUUID() + "@guest.invalid", "Demo shopper", now, now.plus(lifetime))));
    }

    @Transactional
    public AccountPrincipal rename(long id, String displayName) {
        UserAccount account = accounts.findWithRolesById(id).orElseThrow();
        account.rename(displayName.trim());
        return new AccountPrincipal(account);
    }

    @Transactional
    public AccountPrincipal changePassword(long id, String currentPassword, String newPassword) {
        checkLength(newPassword);
        UserAccount account = accounts.findWithRolesById(id).orElseThrow();
        if (account.isGuest()) {
            throw new ConflictException("A demo account has no password; create an account of your own");
        }
        if (!passwordEncoder.matches(currentPassword, account.getPasswordHash())) {
            throw new InvalidRequestException("The current password is not correct");
        }
        account.changePassword(passwordEncoder.encode(newPassword));
        return new AccountPrincipal(account);
    }

    /** Before a step that cannot be undone. A demo account has no password, so there is nothing to compare. */
    @Transactional(readOnly = true)
    public AccountPrincipal confirmPassword(long id, String password) {
        UserAccount account = accounts.findWithRolesById(id).orElseThrow();
        if (!account.isGuest() && (password == null || !passwordEncoder.matches(password, account.getPasswordHash()))) {
            throw new InvalidRequestException("The password is not correct");
        }
        return new AccountPrincipal(account);
    }

    public Optional<UserPreferences> findPreferences(long userId) {
        return preferences.findById(userId);
    }

    public UserPreferences savePreferences(UserPreferences wanted) {
        return preferences.save(wanted);
    }

    private static void checkLength(String password) {
        if (password.getBytes(StandardCharsets.UTF_8).length > MAX_PASSWORD_BYTES) {
            throw new InvalidRequestException("password must be at most " + MAX_PASSWORD_BYTES + " bytes");
        }
    }

    private static ConflictException emailTaken() {
        return new ConflictException("An account with this email already exists");
    }

    private static String normalize(String email) {
        return email.trim().toLowerCase(Locale.ROOT);
    }
}
