package com.nexora.identity.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.nexora.identity.domain.UserAccountRepository;
import com.nexora.support.PostgresIntegrationTest;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.crypto.password.PasswordEncoder;

/** First passwords of the four seeded accounts, and starts after that, against the real login and database. */
@PostgresIntegrationTest
class DemoAccountInitializerIT {

    private static final String DEMO = "demo@nexora.local";
    private static final String REVIEWER = "reviewer@nexora.local";
    private static final String PARTNER = "partner@nexora.local";
    private static final String ADMIN = "admin@nexora.local";

    /** What the application of the integration tests was started with. */
    private static final Map<String, String> CONFIGURED = Map.of(
            DEMO, PostgresIntegrationTest.DEMO_PASSWORD, REVIEWER, PostgresIntegrationTest.REVIEWER_PASSWORD,
            PARTNER, PostgresIntegrationTest.PARTNER_PASSWORD, ADMIN, PostgresIntegrationTest.ADMIN_PASSWORD);

    @Autowired
    DemoAccountInitializer startedWithTheApplication;

    @Autowired
    UserAccountRepository accounts;

    @Autowired
    AccountService accountService;

    @Autowired
    PasswordEncoder passwordEncoder;

    @Autowired
    AuthenticationManager login;

    @Autowired
    JdbcTemplate jdbc;

    private List<Map<String, Object>> before;

    @BeforeEach
    void remember() {
        before = jdbc.queryForList("select id, password_hash, credentials_version from users where email like '%@nexora.local'");
        assertThat(before).hasSize(4);
    }

    /** The other test classes log in with these accounts too. */
    @AfterEach
    void putBack() {
        for (Map<String, Object> row : before) {
            jdbc.update("update users set password_hash = ?, credentials_version = ? where id = ?",
                    row.get("password_hash"), row.get("credentials_version"), row.get("id"));
        }
    }

    private void start(String demo, String reviewer, String partner, String admin) {
        new DemoAccountInitializer(accounts, passwordEncoder, demo, reviewer, partner, admin).run(null);
    }

    private void asAfterTheSeed() {
        jdbc.update("update users set password_hash = null where email like '%@nexora.local'");
    }

    private boolean opens(String email, String password) {
        try {
            return login.authenticate(UsernamePasswordAuthenticationToken.unauthenticated(email, password)).isAuthenticated();
        } catch (AuthenticationException e) {
            return false;
        }
    }

    private Map<String, String> hashes() {
        Map<String, String> hashes = new LinkedHashMap<>();
        jdbc.query("select email, password_hash from users where email like '%@nexora.local' order by email",
                row -> {
                    hashes.put(row.getString("email"), row.getString("password_hash"));
                });
        return hashes;
    }

    private List<Map<String, Object>> identities() {
        return jdbc.queryForList("""
                select u.id, u.email, u.display_name, u.status, u.created_at,
                       (select string_agg(r.role, ',' order by r.role) from user_roles r where r.user_id = u.id) as roles
                from users u where u.email like '%@nexora.local' order by u.email""");
    }

    /** Every password against every account: 4 logins work, 12 do not. */
    private void assertEachOpensOnlyItsOwn(Map<String, String> passwords) {
        for (String account : passwords.keySet()) {
            for (Map.Entry<String, String> entry : passwords.entrySet()) {
                assertThat(opens(account, entry.getValue())).as("%s with the password of %s", account, entry.getKey())
                        .isEqualTo(account.equals(entry.getKey()));
            }
        }
    }

    @Test
    void theStartedApplicationGaveEachAccountItsOwnPassword() {
        assertEachOpensOnlyItsOwn(CONFIGURED);
    }

    @Test
    void theFirstStartSetsFourSeparateBcryptPasswordsAndNothingElse() {
        List<Map<String, Object>> identities = identities();
        asAfterTheSeed();
        start("first-demo", "first-reviewer", "first-partner", "first-admin");

        assertEachOpensOnlyItsOwn(Map.of(DEMO, "first-demo", REVIEWER, "first-reviewer", PARTNER, "first-partner", ADMIN, "first-admin"));
        assertThat(hashes().values()).doesNotHaveDuplicates().allMatch(hash -> hash.matches("\\$2[aby]\\$\\d\\d\\$.{53}"));
        assertThat(identities()).isEqualTo(identities);
        assertThat(identities).extracting(row -> row.get("email") + " " + row.get("roles")).containsExactly(
                ADMIN + " ADMIN,USER", DEMO + " USER", PARTNER + " PARTNER,USER", REVIEWER + " REVIEWER,USER");
    }

    @Test
    void laterStartsNeverReplaceAStoredPassword() {
        long admin = accounts.findByEmail(ADMIN).orElseThrow().getId();
        accountService.changePassword(admin, PostgresIntegrationTest.ADMIN_PASSWORD, "chosen by the administrator");
        Map<String, String> stored = hashes();
        List<Map<String, Object>> identities = identities();

        startedWithTheApplication.run(null);                                    // the same variables again
        start("other-demo", "other-reviewer", "other-partner", "other-admin");  // changed variables
        start("", "", "", "");                                                  // removed variables

        assertThat(hashes()).isEqualTo(stored);
        assertThat(identities()).isEqualTo(identities);
        assertThat(opens(ADMIN, "chosen by the administrator")).isTrue();
        assertThat(opens(ADMIN, PostgresIntegrationTest.ADMIN_PASSWORD)).isFalse();
        assertThat(opens(ADMIN, "other-admin")).isFalse();
    }

    @Test
    void anAccountWithoutItsVariableStaysClosed() {
        asAfterTheSeed();
        start("first-demo", "", "   ", "");

        assertThat(opens(DEMO, "first-demo")).isTrue();
        assertThat(hashes()).containsEntry(REVIEWER, null).containsEntry(PARTNER, null).containsEntry(ADMIN, null);
        for (String account : List.of(REVIEWER, PARTNER, ADMIN)) {
            for (String guess : List.of("", "   ", "first-demo", "password", "admin", "nexora", account)) {
                assertThat(opens(account, guess)).as("%s with '%s'", account, guess).isFalse();
            }
        }

        start("", "", "", "added-later"); // the variable can follow at a later start
        assertThat(opens(ADMIN, "added-later")).isTrue();
        assertThat(opens(DEMO, "first-demo")).isTrue();
    }

    @Test
    void aSharedOrShortPasswordStopsTheStartBeforeAnythingIsStored() {
        asAfterTheSeed();
        assertThatThrownBy(() -> start("first-demo", "", "", "first-demo")).isInstanceOf(IllegalStateException.class)
                .hasMessage("NEXORA_DEMO_PASSWORD and NEXORA_ADMIN_PASSWORD must be different");
        assertThatThrownBy(() -> start("first-demo", "", "", "2short")).isInstanceOf(IllegalStateException.class)
                .hasMessage("NEXORA_ADMIN_PASSWORD must have at least 8 characters");
        assertThat(hashes().values()).containsOnlyNulls();
    }
}
