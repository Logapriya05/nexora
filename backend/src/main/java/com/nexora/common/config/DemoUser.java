package com.nexora.common.config;

import com.nexora.common.api.ConflictException;
import java.util.List;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/**
 * Until authentication exists (Phase 2), actions that need a user (reviews now, lists on Day 3)
 * are attributed to the seeded demo user. See DECISIONS.md D6.
 */
@Component
public class DemoUser {

    static final String EMAIL = "demo@nexora.local";

    private final JdbcTemplate jdbc;

    public DemoUser(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public long requireId() {
        List<Long> ids = jdbc.queryForList("select id from users where email = ?", Long.class, EMAIL);
        if (ids.isEmpty()) {
            throw new ConflictException("Demo user " + EMAIL + " is missing; load the demo seed (db/seed)");
        }
        return ids.get(0);
    }
}
