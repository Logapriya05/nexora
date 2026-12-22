package com.nexora.identity.service;

import com.nexora.identity.domain.UserAccountRepository;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;

/**
 * Gives the seeded demo accounts (V100, V103, V105) the password from NEXORA_DEMO_PASSWORD. The repository contains no
 * working credentials, and without the variable the demo accounts keep whatever they had (initially: no login).
 */
@Component
class DemoAccountInitializer implements ApplicationRunner {

    static final List<String> EMAILS = List.of("demo@nexora.local", "reviewer@nexora.local", "admin@nexora.local",
            "partner@nexora.local");
    private static final Logger log = LoggerFactory.getLogger(DemoAccountInitializer.class);

    private final UserAccountRepository accounts;
    private final PasswordEncoder passwordEncoder;
    private final String password;

    DemoAccountInitializer(UserAccountRepository accounts, PasswordEncoder passwordEncoder,
                           @Value("${nexora.auth.demo-password:}") String password) {
        this.accounts = accounts;
        this.passwordEncoder = passwordEncoder;
        this.password = password;
    }

    @Override
    public void run(ApplicationArguments args) {
        if (password.isBlank()) {
            log.info("NEXORA_DEMO_PASSWORD is not set; demo account passwords are unchanged");
            return;
        }
        if (password.length() < 8) {
            throw new IllegalStateException("NEXORA_DEMO_PASSWORD must have at least 8 characters");
        }
        for (String email : EMAILS) {
            accounts.findByEmail(email)
                    .filter(account -> account.getPasswordHash() == null
                            || !passwordEncoder.matches(password, account.getPasswordHash()))
                    .ifPresent(account -> {
                        account.changePasswordHash(passwordEncoder.encode(password));
                        accounts.save(account);
                        log.info("Demo password set for {}", email);
                    });
        }
    }
}
