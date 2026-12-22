package com.nexora.identity;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.nexora.support.PostgresIntegrationTest;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.test.context.support.WithUserDetails;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

@PostgresIntegrationTest
@WithUserDetails("admin@nexora.local")
class UserAdminIT {

    private static final String PATH = "/api/v1/admin/users";

    @Autowired
    MockMvc mvc;

    @Autowired
    JdbcTemplate jdbc;

    long userId;

    @BeforeEach
    void createUser() {
        userId = jdbc.queryForObject("insert into users (email, display_name) values ('ravi@admin-it.example', 'Ravi_K')"
                + " returning id", Long.class);
        jdbc.update("insert into user_roles values (?, 'USER')", userId);
    }

    @AfterEach
    void deleteUser() {
        jdbc.update("delete from users where id = ?", userId);
    }

    private ResultActions change(long id, String body) throws Exception {
        return mvc.perform(patch(PATH + "/" + id).contentType(MediaType.APPLICATION_JSON).content(body));
    }

    private java.util.List<String> audit() {
        return jdbc.queryForList("select action from audit_events where entity_type = 'USER' and entity_id = ? order by id",
                String.class, userId);
    }

    @Test
    void rolesAndStatusChangeAreAuditedOnlyWhenSomethingChanged() throws Exception {
        change(userId, "{\"roles\":[\"PARTNER\"]}").andExpect(status().isOk()).andExpect(jsonPath("$.roles", contains("USER", "PARTNER")));
        change(userId, "{\"roles\":[\"PARTNER\",\"USER\"]}").andExpect(status().isOk());
        change(userId, "{\"active\":false}").andExpect(jsonPath("$.active").value(false))
                .andExpect(jsonPath("$.roles", contains("USER", "PARTNER")));
        change(userId, "{\"active\":true,\"roles\":[]}").andExpect(jsonPath("$.roles", contains("USER")));
        assertThat(audit()).containsExactly("USER_ROLES_CHANGED", "USER_DISABLED", "USER_ROLES_CHANGED", "USER_ENABLED");
        change(userId, "{\"roles\":[\"KING\"]}").andExpect(status().isBadRequest());
    }

    @Test
    void administratorsCannotLockThemselvesOut() throws Exception {
        Long self = jdbc.queryForObject("select id from users where email = 'admin@nexora.local'", Long.class);
        change(self, "{\"roles\":[]}").andExpect(status().isConflict());
        change(self, "{\"active\":false}").andExpect(status().isConflict());
    }

    @Test
    void searchByTextAndRole() throws Exception {
        mvc.perform(get(PATH).param("query", "RAVI")).andExpect(jsonPath("$.content[*].id", contains((int) userId)));
        mvc.perform(get(PATH).param("role", "PARTNER")).andExpect(jsonPath("$.content[*].email", contains("partner@nexora.local")));
        mvc.perform(get(PATH).param("query", "ravi@admin-it")).andExpect(jsonPath("$.content[0].passwordHash").doesNotExist());
    }
}
