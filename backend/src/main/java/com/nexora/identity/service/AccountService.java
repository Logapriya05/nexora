package com.nexora.identity.service;

import com.nexora.common.api.ConflictException;
import com.nexora.common.api.InvalidRequestException;
import com.nexora.identity.domain.UserAccount;
import com.nexora.identity.domain.UserAccountRepository;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.util.Locale;
import java.util.Optional;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;

/** Accounts for Spring Security (lookup by email) and self-registration. */
@Service
public class AccountService implements UserDetailsService {

    /** BCrypt only reads the first 72 bytes, so anything longer would be silently truncated. */
    static final int MAX_PASSWORD_BYTES = 72;

    private final UserAccountRepository accounts;
    private final PasswordEncoder passwordEncoder;
    private final Clock clock;

    public AccountService(UserAccountRepository accounts, PasswordEncoder passwordEncoder, Clock clock) {
        this.accounts = accounts;
        this.passwordEncoder = passwordEncoder;
        this.clock = clock;
    }

    @Override
    public UserDetails loadUserByUsername(String email) {
        return accounts.findByEmail(normalize(email))
                .filter(account -> account.getPasswordHash() != null)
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
        if (password.getBytes(StandardCharsets.UTF_8).length > MAX_PASSWORD_BYTES) {
            throw new InvalidRequestException("password must be at most " + MAX_PASSWORD_BYTES + " bytes");
        }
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

    private static ConflictException emailTaken() {
        return new ConflictException("An account with this email already exists");
    }

    private static String normalize(String email) {
        return email.trim().toLowerCase(Locale.ROOT);
    }
}
