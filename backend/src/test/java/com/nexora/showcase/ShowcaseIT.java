package com.nexora.showcase;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.nexora.support.PostgresIntegrationTest;
import java.time.Duration;
import java.time.Instant;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

/** The simulated market and the demo account. Has its own database, because the other tests expect only the small demo seed. */
@PostgresIntegrationTest
@TestPropertySource(properties = {"nexora.showcase.enabled=true", "nexora.showcase.initial-delay=100ms",
        "nexora.showcase.check-every=200ms", "nexora.showcase.history-days=10"})
@DirtiesContext
class ShowcaseIT {

    private static final String MARKET = " from listings l join stores s on s.id = l.store_id join sources src on src.id = s.source_id"
            + " where src.name = '" + ShowcaseSetup.SOURCE + "'";

    @Autowired
    MockMvc mvc;

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    ObjectMapper json;

    @Autowired
    DemoGuestService guests;

    @Autowired
    ShowcaseSetup setup;

    private final ShowcaseCatalog catalog = ShowcaseCatalog.load();

    @BeforeEach
    void waitForTheMarket() throws InterruptedException {
        Instant deadline = Instant.now().plus(Duration.ofMinutes(2));
        while (count("select count(*) from price_observations where listing_id in (select l.id" + MARKET + ")")
                < catalog.offers().size() * 11L) { // ten days and today
            assertThat(Instant.now()).as("simulated prices are complete").isBefore(deadline);
            Thread.sleep(200);
        }
    }

    @Test
    void everyOfferIsMatchedWithoutAReviewer() {
        assertThat(count("select count(*)" + MARKET)).isEqualTo(catalog.offers().size());
        assertThat(jdbc.queryForList("select l.title" + MARKET + " and l.match_status <> 'MATCHED'", String.class)).isEmpty();
        // and with its own product, not a similar one
        assertThat(count("select count(distinct l.canonical_product_id)" + MARKET)).isEqualTo(catalog.products().size());
    }

    @Test
    void preparingAgainChangesNothing() {
        long products = count("select count(*) from canonical_products");
        long stores = count("select count(*) from stores");
        setup.prepare(catalog);
        assertThat(count("select count(*) from canonical_products")).isEqualTo(products);
        assertThat(count("select count(*) from stores")).isEqualTo(stores);
    }

    @Test
    void homeShowsRealDropsLargestFirst() throws Exception {
        JsonNode home = json.readTree(mvc.perform(get("/api/v1/home")).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString());
        JsonNode drops = home.get("priceDrops");
        assertThat(drops).isNotEmpty();
        double previous = 100;
        for (JsonNode drop : drops) {
            assertThat(drop.get("price").asDouble()).isLessThan(drop.get("averagePrice").asDouble());
            assertThat(drop.get("percentBelow").asDouble()).isPositive().isLessThanOrEqualTo(previous);
            previous = drop.get("percentBelow").asDouble();
        }
    }

    @Test
    void homeExplainsTheListThatADemoVisitorGets() throws Exception {
        JsonNode example = json.readTree(mvc.perform(get("/api/v1/home")).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString()).get("example");
        MockHttpSession session = startDemo();
        long listId = json.readTree(mvc.perform(get("/api/v1/shopping-lists").session(session))
                .andReturn().getResponse().getContentAsString()).get(0).get("id").asLong();
        JsonNode run = json.readTree(mvc.perform(post("/api/v1/shopping-lists/" + listId + "/optimization-runs").session(session))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString());

        assertThat(example.get("items")).hasSize(7);
        JsonNode comparison = example.get("comparison");
        assertThat(comparison.get("recommendedTotal").asDouble()).isEqualTo(run.get("recommendedTotal").asDouble());
        assertThat(comparison.get("summary")).isEqualTo(run.get("summary"));
        assertThat(comparison.get("storeCandidates")).hasSize(4);
    }

    @Test
    void demoVisitorGetsAFilledPrivateAccount() throws Exception {
        MockHttpSession session = startDemo();
        long listId = json.readTree(mvc.perform(get("/api/v1/shopping-lists").session(session)).andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1)).andReturn().getResponse().getContentAsString()).get(0).get("id").asLong();
        mvc.perform(get("/api/v1/shopping-lists/" + listId).session(session)).andExpect(jsonPath("$.items.length()").value(7));
        mvc.perform(get("/api/v1/followed-products").session(session)).andExpect(jsonPath("$.length()").value(3));
        mvc.perform(get("/api/v1/price-alerts").session(session)).andExpect(jsonPath("$.length()").value(1));
        mvc.perform(post("/api/v1/shopping-lists/" + listId + "/optimization-runs").session(session))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.singleStore.status").value("FEASIBLE"))
                .andExpect(jsonPath("$.multiStore.status").value("FEASIBLE"));

        MockHttpSession other = startDemo();
        mvc.perform(get("/api/v1/shopping-lists/" + listId).session(other)).andExpect(status().isNotFound());
        mvc.perform(get("/api/v1/admin/users").session(other)).andExpect(status().isForbidden());
    }

    @Test
    void demoAccountHasNoPasswordAndDisappears() throws Exception {
        MockHttpSession session = startDemo();
        String email = jdbc.queryForObject("select email from users where guest_until is not null order by id desc limit 1", String.class);
        mvc.perform(post("/api/v1/auth/login").contentType(MediaType.APPLICATION_JSON)
                .content(json.createObjectNode().put("email", email).put("password", "!").toString()))
                .andExpect(status().isUnauthorized());
        mvc.perform(post("/api/v1/me/password").session(session).contentType(MediaType.APPLICATION_JSON)
                .content("{\"currentPassword\":\"anything\",\"newPassword\":\"long enough 1\"}"))
                .andExpect(status().isConflict());

        long people = count("select count(*) from users where guest_until is null");
        guests.deleteExpiredGuests();
        assertThat(count("select count(*) from users where email = '" + email + "'")).as("still valid").isEqualTo(1);
        jdbc.update("update users set guest_until = now() - interval '1 minute' where email = ?", email);
        guests.deleteExpiredGuests();
        assertThat(count("select count(*) from users where email = '" + email + "'")).isZero();
        assertThat(count("select count(*) from users where guest_until is null")).isEqualTo(people);
    }

    @Test
    void demoVisitorCanDeleteTheAccountWithoutAPassword() throws Exception {
        MockHttpSession session = startDemo();
        long id = jdbc.queryForObject("select max(id) from users where guest_until is not null", Long.class);
        mvc.perform(post("/api/v1/me/deletion").session(session).contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isNoContent());
        assertThat(session.isInvalid()).isTrue();
        assertThat(count("select count(*) from users where id = " + id)).isZero();
    }

    private MockHttpSession startDemo() throws Exception {
        MockHttpSession session = new MockHttpSession();
        mvc.perform(post("/api/v1/auth/demo").session(session)).andExpect(status().isCreated())
                .andExpect(jsonPath("$.guest").value(true));
        return session;
    }

    private long count(String sql) {
        return jdbc.queryForObject(sql, Long.class);
    }
}
