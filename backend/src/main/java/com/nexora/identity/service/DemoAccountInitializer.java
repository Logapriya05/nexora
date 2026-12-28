package com.nexora.identity.service;

import com.nexora.identity.domain.UserAccountRepository;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;

/**
 * Gives each seeded account (V100, V103, V105) its first password, from a variable of its own. The repository contains
 * no working credentials: without its variable an account cannot log in. A password that is already stored is never
 * replaced here, whatever the variable says; it is changed on the account page (docs/running.md).
 */
@Component
class DemoAccountInitializer implements ApplicationRunner {

    private static final int MIN_PASSWORD_LENGTH = 8;
    private static final Logger log = LoggerFactory.getLogger(DemoAccountInitializer.class);

    /** Not a record: its toString would contain the password. */
    private static final class Credential {
        final String email;
        final String variable;
        final String password;

        Credential(String email, String variable, String password) {
            this.email = email;
            this.variable = variable;
            this.password = password;
        }
    }

    private final UserAccountRepository accounts;
    private final PasswordEncoder passwordEncoder;
    private final List<Credential> credentials;

    DemoAccountInitializer(UserAccountRepository accounts, PasswordEncoder passwordEncoder,
                           @Value("${nexora.auth.demo-password:}") String demoPassword,
                           @Value("${nexora.auth.reviewer-password:}") String reviewerPassword,
                           @Value("${nexora.auth.partner-password:}") String partnerPassword,
                           @Value("${nexora.auth.admin-password:}") String adminPassword) {
        this.accounts = accounts;
        this.passwordEncoder = passwordEncoder;
        this.credentials = List.of(
                new Credential("demo@nexora.local", "NEXORA_DEMO_PASSWORD", demoPassword),
                new Credential("reviewer@nexora.local", "NEXORA_REVIEWER_PASSWORD", reviewerPassword),
                new Credential("partner@nexora.local", "NEXORA_PARTNER_PASSWORD", partnerPassword),
                new Credential("admin@nexora.local", "NEXORA_ADMIN_PASSWORD", adminPassword));
    }

    @Override
    public void run(ApplicationArguments args) {
        checkConfiguration(); // before the first account is touched
        for (Credential credential : credentials) {
            accounts.findByEmail(credential.email).ifPresent(account -> {
                if (account.getPasswordHash() != null) {
                    log.info("{} already has a password; {} is not used", credential.email, credential.variable);
                } else if (credential.password.isBlank()) {
                    log.info("{} cannot log in until {} is set", credential.email, credential.variable);
                } else {
                    account.changePasswordHash(passwordEncoder.encode(credential.password));
                    accounts.save(account);
                    log.info("First password set for {} from {}", credential.email, credential.variable);
                }
            });
        }
    }

    /** The messages name the variables, never their values. */
    private void checkConfiguration() {
        Map<String, String> variableByPassword = new HashMap<>();
        for (Credential credential : credentials) {
            if (credential.password.isBlank()) {
                continue;
            }
            if (credential.password.length() < MIN_PASSWORD_LENGTH) {
                throw new IllegalStateException(
                        credential.variable + " must have at least " + MIN_PASSWORD_LENGTH + " characters");
            }
            String other = variableByPassword.putIfAbsent(credential.password, credential.variable);
            if (other != null) {
                throw new IllegalStateException(other + " and " + credential.variable + " must be different");
            }
        }
    }
}
