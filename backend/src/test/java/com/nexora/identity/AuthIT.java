package com.nexora.identity;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.nexora.support.PostgresIntegrationTest;
import jakarta.servlet.http.Cookie;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

/** Login, CSRF, roles and ownership through the real filter chain: no mocked users and no test CSRF token. */
@PostgresIntegrationTest
class AuthIT {

    private static final String PASSWORD = "correct horse";

    @Autowired
    WebApplicationContext context;

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    ObjectMapper json;

    MockMvc mvc;

    @BeforeEach
    void realFilterChain() {
        mvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
    }

    @AfterEach
    void deleteTestAccounts() {
        String ids = "select id from users where email like '%@it.example'";
        jdbc.update("delete from shopping_lists where user_id in (" + ids + ")");
        jdbc.update("delete from users where email like '%@it.example'");
    }

    /** A browser: keeps its session and CSRF cookie between calls. */
    private class Browser {
        MockHttpSession session = new MockHttpSession();
        Cookie csrf;

        Browser() throws Exception {
            send(get("/api/v1/auth/session")).andExpect(status().isOk());
        }

        ResultActions send(MockHttpServletRequestBuilder request) throws Exception {
            request.session(session).with(sent -> {
                sent.setRequestedSessionId(session.getId()); // as the session cookie does; without it the id is not replaced
                return sent;
            });
            if (csrf != null) {
                request.cookie(csrf).header("X-XSRF-TOKEN", csrf.getValue());
            }
            ResultActions result = mvc.perform(request);
            MvcResult response = result.andReturn();
            for (Cookie cookie : response.getResponse().getCookies()) {
                if (cookie.getName().equals("XSRF-TOKEN")) {
                    csrf = cookie.getMaxAge() == 0 ? null : cookie; // the last Set-Cookie wins, 0 deletes
                }
            }
            if (session.isInvalid()) {
                session = new MockHttpSession();
            }
            return result;
        }

        ResultActions post(String path, Object body) throws Exception {
            return send(MockMvcRequestBuilders.post(path).contentType(MediaType.APPLICATION_JSON)
                    .content(json.writeValueAsString(body)));
        }

        ResultActions login(String email, String password) throws Exception {
            return post("/api/v1/auth/login", Map.of("email", email, "password", password));
        }
    }

    private Browser registered(String name) throws Exception {
        Browser browser = new Browser();
        browser.post("/api/v1/auth/register",
                Map.of("email", name + "@it.example", "displayName", name, "password", PASSWORD))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.roles.length()").value(1))
                .andExpect(jsonPath("$.roles[0]").value("USER"));
        browser.login(name + "@it.example", PASSWORD).andExpect(status().isOk());
        return browser;
    }

    private Browser demo(String account) throws Exception {
        String password = switch (account) {
            case "reviewer" -> PostgresIntegrationTest.REVIEWER_PASSWORD;
            case "partner" -> PostgresIntegrationTest.PARTNER_PASSWORD;
            case "admin" -> PostgresIntegrationTest.ADMIN_PASSWORD;
            default -> PostgresIntegrationTest.DEMO_PASSWORD;
        };
        Browser browser = new Browser();
        browser.login(account + "@nexora.local", password).andExpect(status().isOk());
        return browser;
    }

    private long createList(Browser browser) throws Exception {
        JsonNode list = json.readTree(browser.post("/api/v1/shopping-lists", Map.of("name", "Mine"))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString());
        return list.get("id").asLong();
    }

    @Test
    void loginReplacesTheSessionAndLogoutEndsIt() throws Exception {
        Browser browser = new Browser();
        String guestSession = browser.session.getId();
        String guestToken = browser.csrf.getValue();
        browser.post("/api/v1/auth/register",
                Map.of("email", "Asha@IT.example", "displayName", "Asha", "password", PASSWORD))
                .andExpect(status().isCreated())
                .andExpect(content().string(org.hamcrest.Matchers.not(org.hamcrest.Matchers.containsString("$2"))));
        browser.send(get("/api/v1/auth/session")).andExpect(jsonPath("$.user").isEmpty());

        browser.login("asha@it.example", PASSWORD).andExpect(status().isOk());
        assertThat(browser.session.getId()).isNotEqualTo(guestSession);
        createList(browser); // the login response already carries a usable new token
        browser.send(get("/api/v1/auth/session")).andExpect(jsonPath("$.user.email").value("asha@it.example"));
        assertThat(browser.csrf.getValue()).isNotEqualTo(guestToken);

        browser.send(post("/api/v1/auth/logout")).andExpect(status().isNoContent());
        browser.send(get("/api/v1/auth/session")).andExpect(jsonPath("$.user").isEmpty());
        browser.send(get("/api/v1/shopping-lists")).andExpect(status().isUnauthorized());
    }

    @Test
    void changesWithoutACsrfTokenAreRefusedEvenWhenLoggedIn() throws Exception {
        Browser browser = registered("csrf");
        mvc.perform(post("/api/v1/shopping-lists").session(browser.session)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"name\":\"forged\"}"))
                .andExpect(status().isForbidden())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.detail").value(org.hamcrest.Matchers.containsString("CSRF")));
    }

    @Test
    void everyFailedLoginLooksTheSame() throws Exception {
        registered("wrong");
        registered("disabled");
        jdbc.update("update users set status = 'DISABLED' where email = 'disabled@it.example'");
        String expected = null;
        for (String[] attempt : new String[][] {
                {"wrong@it.example", "not the password"}, {"nobody@it.example", PASSWORD}, {"disabled@it.example", PASSWORD}}) {
            String body = new Browser().login(attempt[0], attempt[1]).andExpect(status().isUnauthorized())
                    .andReturn().getResponse().getContentAsString();
            assertThat(body).contains("Email or password is incorrect");
            expected = expected == null ? body : expected;
            assertThat(body).isEqualTo(expected);
        }
    }

    @Test
    void registrationValidatesInputAndIgnoresCaseForDuplicates() throws Exception {
        registered("taken");
        Browser browser = new Browser();
        browser.post("/api/v1/auth/register",
                Map.of("email", "TAKEN@it.example", "displayName", "x", "password", PASSWORD)).andExpect(status().isConflict());
        browser.post("/api/v1/auth/register", Map.of("email", "nope", "displayName", "x", "password", "short"))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.errors.length()").value(2));
        // 30 characters but 90 bytes: BCrypt would ignore everything after byte 72.
        browser.post("/api/v1/auth/register",
                Map.of("email", "long@it.example", "displayName", "x", "password", "\u20b9".repeat(30)))
                .andExpect(status().isBadRequest());
    }

    /** Expected status for guest, user, reviewer, admin and partner. 404 and 400 mean the request got past security. */
    @ParameterizedTest
    @CsvSource({
            "GET,  /api/v1/products,                          200, 200, 200, 200, 200",
            "GET,  /api/v1/listings/1/price-history,          200, 200, 200, 200, 200",
            "GET,  /actuator/health,                          200, 200, 200, 200, 200",
            "GET,  /v3/api-docs,                              200, 200, 200, 200, 200",
            "GET,  /api/v1/shopping-lists,                    401, 200, 200, 200, 200",
            "GET,  /api/v1/product-attributes,                200, 200, 200, 200, 200",
            "GET,  /api/v1/followed-products,                 401, 200, 200, 200, 200",
            "GET,  /api/v1/price-alerts,                      401, 200, 200, 200, 200",
            "GET,  /api/v1/me/export,                         401, 200, 200, 200, 200",
            "POST, /api/v1/me/deletion,                       401, 400, 400, 400, 400",
            "GET,  /api/v1/optimization-runs/999999,          401, 404, 404, 404, 404",
            "GET,  /api/v1/admin/match-reviews,               401, 403, 200, 200, 403",
            "POST, /api/v1/admin/match-reviews/999999/decision, 401, 403, 400, 400, 403",
            "GET,  /api/v1/admin/ingestion-jobs,              401, 403, 403, 200, 403",
            "POST, /api/v1/admin/sources,                     401, 403, 403, 400, 403",
            "GET,  /api/v1/admin/audit-events,                401, 403, 403, 200, 403",
            "GET,  /api/v1/admin/sources/health,              401, 403, 403, 200, 403",
            "POST, /api/v1/admin/ingestion-jobs/999999/retry, 401, 403, 403, 404, 403",
            "GET,  /mock-seller/v1/products,                  200, 200, 200, 200, 200",
            "GET,  /actuator/metrics,                         401, 403, 403, 200, 403",
            "GET,  /actuator/metrics/,                        401, 403, 403, 404, 403",
            "GET,  /api/v1/admin/users,                       401, 403, 403, 200, 403",
            "PATCH, /api/v1/admin/users/999999,               401, 403, 403, 404, 403",
            "PUT,  /api/v1/admin/sources/999999/owner,        401, 403, 403, 404, 403",
            "GET,  /api/v1/partner/feeds,                     401, 403, 403, 403, 200",
            "GET,  /api/v1/partner/feeds/999999,              401, 403, 403, 403, 404",
            "GET,  /api/v1/not-an-endpoint,                   401, 404, 404, 404, 404",
    })
    void accessByRole(String method, String path, int guest, int user, int reviewer, int admin, int partner) throws Exception {
        Object[][] expectations = {{new Browser(), guest}, {demo("demo"), user}, {demo("reviewer"), reviewer}, {demo("admin"), admin},
                {demo("partner"), partner}};
        for (Object[] expectation : expectations) {
            ((Browser) expectation[0]).send(MockMvcRequestBuilders.request(HttpMethod.valueOf(method), path)
                            .contentType(MediaType.APPLICATION_JSON).content("{}"))
                    .andExpect(status().is((int) expectation[1]));
        }
    }

    @Test
    void anotherUsersListAndRunsLookMissing() throws Exception {
        Browser owner = registered("owner");
        Browser other = registered("other");
        long list = createList(owner);
        String listPath = "/api/v1/shopping-lists/" + list;
        JsonNode withItem = json.readTree(owner.post(listPath + "/items", Map.of("productId", 6, "quantity", 1))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString());
        String itemPath = listPath + "/items/" + withItem.get("items").get(0).get("id").asLong();
        long run = json.readTree(owner.post(listPath + "/optimization-runs", Map.of())
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString()).get("runId").asLong();

        other.send(get("/api/v1/shopping-lists")).andExpect(jsonPath("$").isEmpty());
        other.send(get(listPath)).andExpect(status().isNotFound());
        other.send(patch(listPath).contentType(MediaType.APPLICATION_JSON).content("{\"name\":\"stolen\"}"))
                .andExpect(status().isNotFound());
        other.post(listPath + "/items", Map.of("productId", 1, "quantity", 1)).andExpect(status().isNotFound());
        other.send(patch(itemPath).contentType(MediaType.APPLICATION_JSON).content("{\"quantity\":9}"))
                .andExpect(status().isNotFound());
        other.send(delete(itemPath)).andExpect(status().isNotFound());
        other.post(listPath + "/optimization-runs", Map.of()).andExpect(status().isNotFound());
        other.send(get("/api/v1/optimization-runs/" + run)).andExpect(status().isNotFound());
        other.send(delete(listPath)).andExpect(status().isNotFound());

        owner.send(get(listPath)).andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("Mine"))
                .andExpect(jsonPath("$.items[0].quantity").value(1));
        owner.send(get("/api/v1/optimization-runs/" + run)).andExpect(status().isOk());
    }

    @Test
    void roleChangesAndDisablingApplyToOpenSessions() throws Exception {
        Browser browser = registered("staff");
        browser.send(get("/api/v1/admin/match-reviews")).andExpect(status().isForbidden());
        jdbc.update("insert into user_roles select id, 'REVIEWER' from users where email = 'staff@it.example'");
        browser.send(get("/api/v1/admin/match-reviews")).andExpect(status().isOk());
        jdbc.update("delete from user_roles where role = 'REVIEWER' and user_id = (select id from users where email = 'staff@it.example')");
        browser.send(get("/api/v1/admin/match-reviews")).andExpect(status().isForbidden());

        jdbc.update("update users set status = 'DISABLED' where email = 'staff@it.example'");
        browser.send(get("/api/v1/shopping-lists")).andExpect(status().isUnauthorized());
    }

    @Test
    void passwordChangeKeepsThisSessionAndEndsTheOthers() throws Exception {
        Browser here = registered("changer");
        Browser elsewhere = new Browser();
        elsewhere.login("changer@it.example", PASSWORD).andExpect(status().isOk());

        here.post("/api/v1/me/password", Map.of("currentPassword", "wrong", "newPassword", "new password"))
                .andExpect(status().isBadRequest());
        elsewhere.send(get("/api/v1/me")).andExpect(status().isOk());

        here.post("/api/v1/me/password", Map.of("currentPassword", PASSWORD, "newPassword", "new password"))
                .andExpect(status().isNoContent());
        here.send(get("/api/v1/me")).andExpect(status().isOk());
        elsewhere.send(get("/api/v1/me")).andExpect(status().isUnauthorized());
        new Browser().login("changer@it.example", PASSWORD).andExpect(status().isUnauthorized());
        new Browser().login("changer@it.example", "new password").andExpect(status().isOk());
    }

    @Test
    void profileAndPreferencesBelongToTheCaller() throws Exception {
        Browser user = registered("prefs");
        user.send(get("/api/v1/me")).andExpect(status().isOk()).andExpect(jsonPath("$.preferences").isEmpty());
        user.send(MockMvcRequestBuilders.put("/api/v1/me/preferences").contentType(MediaType.APPLICATION_JSON)
                .content("{\"maxStores\":6,\"excludeStale\":true}")).andExpect(status().isBadRequest());
        for (int maxStores : new int[] {2, 4}) { // the second one replaces the first
            user.send(MockMvcRequestBuilders.put("/api/v1/me/preferences").contentType(MediaType.APPLICATION_JSON)
                    .content("{\"maxStores\":" + maxStores + ",\"excludeStale\":true}")).andExpect(status().isOk());
        }
        user.send(patch("/api/v1/me").contentType(MediaType.APPLICATION_JSON).content("{\"displayName\":\" New Name \"}"))
                .andExpect(status().isOk());
        user.send(get("/api/v1/me")).andExpect(jsonPath("$.displayName").value("New Name"))
                .andExpect(jsonPath("$.preferences.maxStores").value(4))
                .andExpect(jsonPath("$.preferences.excludeStale").value(true));
        user.send(get("/api/v1/auth/session")).andExpect(jsonPath("$.user.displayName").value("New Name"));
        registered("other").send(get("/api/v1/me")).andExpect(jsonPath("$.preferences").isEmpty());
        new Browser().send(get("/api/v1/me")).andExpect(status().isUnauthorized());
    }

    @Test
    void theExportHoldsTheCallersDataAndNobodyElses() throws Exception {
        Browser user = registered("export");
        long list = createList(user);
        user.post("/api/v1/shopping-lists/" + list + "/items", Map.of("productId", 6, "quantity", 3)).andExpect(status().isCreated());
        user.post("/api/v1/shopping-lists/" + list + "/optimization-runs", Map.of()).andExpect(status().isCreated());
        user.send(MockMvcRequestBuilders.put("/api/v1/followed-products/6")).andExpect(status().is2xxSuccessful());

        String body = user.send(get("/api/v1/me/export")).andExpect(status().isOk())
                .andExpect(header().string("Content-Disposition", "attachment; filename=\"nexora-my-data.json\""))
                .andExpect(jsonPath("$.account.email").value("export@it.example"))
                .andExpect(jsonPath("$.account.roles[0]").value("USER"))
                .andExpect(jsonPath("$.shoppingLists[0].name").value("Mine"))
                .andExpect(jsonPath("$.shoppingLists[0].items[0].quantity").value(3))
                .andExpect(jsonPath("$.comparisons.length()").value(1))
                .andExpect(jsonPath("$.followedProducts.length()").value(1))
                .andReturn().getResponse().getContentAsString();
        assertThat(body).doesNotContainIgnoringCase("password").doesNotContain("$2");
        registered("other").send(get("/api/v1/me/export")).andExpect(status().isOk())
                .andExpect(jsonPath("$.shoppingLists").isEmpty()).andExpect(jsonPath("$.comparisons").isEmpty())
                .andExpect(jsonPath("$.followedProducts").isEmpty());
    }

    @Test
    void deletingTheAccountNeedsThePasswordAndEndsEverySession() throws Exception {
        Browser here = registered("leaver");
        Browser elsewhere = new Browser();
        elsewhere.login("leaver@it.example", PASSWORD).andExpect(status().isOk());
        long list = createList(here);
        here.post("/api/v1/shopping-lists/" + list + "/items", Map.of("productId", 6, "quantity", 1)).andExpect(status().isCreated());
        here.post("/api/v1/shopping-lists/" + list + "/optimization-runs", Map.of()).andExpect(status().isCreated());

        here.post("/api/v1/me/deletion", Map.of()).andExpect(status().isBadRequest());
        here.post("/api/v1/me/deletion", Map.of("password", "wrong")).andExpect(status().isBadRequest());
        here.send(get("/api/v1/shopping-lists/" + list)).andExpect(status().isOk());

        here.post("/api/v1/me/deletion", Map.of("password", PASSWORD)).andExpect(status().isNoContent());
        here.send(get("/api/v1/me")).andExpect(status().isUnauthorized());
        elsewhere.send(get("/api/v1/me")).andExpect(status().isUnauthorized());
        new Browser().login("leaver@it.example", PASSWORD).andExpect(status().isUnauthorized());
        assertThat(jdbc.queryForObject("select count(*) from users where email = 'leaver@it.example'", Integer.class)).isZero();
        assertThat(jdbc.queryForObject("select count(*) from shopping_lists where id = ?", Integer.class, list)).isZero();
        registered("leaver"); // the address is free again
    }

    @Test
    void anAccountWithRecordedWorkIsEmptiedAndOneWithARoleIsRefused() throws Exception {
        Browser browser = registered("worker");
        long id = jdbc.queryForObject("select id from users where email = 'worker@it.example'", Long.class);
        jdbc.update("insert into user_roles (user_id, role) values (?, 'REVIEWER')", id);
        browser.post("/api/v1/me/deletion", Map.of("password", PASSWORD)).andExpect(status().isConflict());

        jdbc.update("delete from user_roles where user_id = ? and role = 'REVIEWER'", id);
        long event = jdbc.queryForObject("insert into audit_events (actor_id, action, entity_type, entity_id, created_at)"
                + " values (?, 'CATEGORY_RENAMED', 'CATEGORY', 1, now()) returning id", Long.class, id);
        long aboutThem = jdbc.queryForObject("insert into audit_events (actor_id, action, entity_type, entity_id, metadata, created_at)"
                + " values (1, 'USER_ENABLED', 'USER', ?, '{\"email\":\"worker@it.example\"}', now()) returning id", Long.class, id);
        try {
            browser.post("/api/v1/me/deletion", Map.of("password", PASSWORD)).andExpect(status().isNoContent());
            assertThat(jdbc.queryForObject("select metadata::text from audit_events where id = ?", String.class, aboutThem)).isEqualTo("{}");
            assertThat(jdbc.queryForMap("select email, display_name, password_hash, status from users where id = ?", id))
                    .containsEntry("email", "deleted-" + id + "@deleted.invalid").containsEntry("display_name", "Deleted account")
                    .containsEntry("password_hash", null).containsEntry("status", "DISABLED");
            browser.send(get("/api/v1/me")).andExpect(status().isUnauthorized());
            new Browser().login("deleted-" + id + "@deleted.invalid", PASSWORD).andExpect(status().isUnauthorized());
        } finally {
            jdbc.update("delete from audit_events where id in (?, ?)", event, aboutThem);
            jdbc.update("delete from users where id = ?", id);
        }
    }

    @Test
    void demoAccountsExistOnlyWithTheShowcase() throws Exception {
        Browser browser = new Browser();
        browser.send(get("/api/v1/auth/session")).andExpect(jsonPath("$.demo").value(false));
        browser.post("/api/v1/auth/demo", Map.of()).andExpect(status().is4xxClientError());
    }
}
