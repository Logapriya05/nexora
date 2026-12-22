package com.nexora.ingestion;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.nexora.support.PostgresIntegrationTest;
import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.test.context.support.WithUserDetails;
import org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

@PostgresIntegrationTest
@WithUserDetails("partner@nexora.local")
class PartnerFeedIT {

    private static final String CSV = "external_id,store_name,title,brand,price,currency,availability,observed_at\n"
            + "P-1,Partner Store,Partner item,Partnerbrand,10.00,INR,IN_STOCK,2026-12-10T06:00:00Z\n"
            + "P-2,Partner Store,Partner item two,Partnerbrand,-1,INR,IN_STOCK,2026-12-10T06:00:00Z\n";

    @Autowired
    MockMvc mvc;

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    ObjectMapper json;

    @Autowired
    UserDetailsService users;

    long partnerId;
    long sourceId;

    @BeforeEach
    void createSource() {
        partnerId = jdbc.queryForObject("select id from users where email = 'partner@nexora.local'", Long.class);
        sourceId = jdbc.queryForObject("insert into sources (name, source_type, owner_id) values ('Partner IT', 'PARTNER_FEED', ?)"
                + " returning id", Long.class, partnerId);
    }

    @AfterEach
    void cleanUp() {
        await().until(() -> jdbc.queryForObject("select count(*) from ingestion_jobs where source_id = ?"
                + " and status in ('PENDING', 'RUNNING')", Integer.class, sourceId) == 0);
        String listings = "select l.id from listings l join source_products sp on sp.id = l.source_product_id where sp.source_id = ?";
        jdbc.update("delete from match_decisions where listing_id in (" + listings + ")", sourceId);
        jdbc.update("delete from price_observations where listing_id in (" + listings + ")", sourceId);
        jdbc.update("delete from listings where id in (" + listings + ")", sourceId);
        jdbc.update("delete from source_products where source_id = ?", sourceId);
        jdbc.update("delete from stores where source_id = ?", sourceId);
        jdbc.update("delete from ingestion_jobs where source_id = ?", sourceId);
        jdbc.update("delete from sources where id = ?", sourceId);
    }

    private ResultActions submit(long source, String fileName) throws Exception {
        return mvc.perform(multipart("/api/v1/partner/feeds")
                .file(new MockMultipartFile("file", fileName, "text/csv", CSV.getBytes(StandardCharsets.UTF_8)))
                .param("sourceId", "" + source));
    }

    private RequestPostProcessor as(String email) {
        return SecurityMockMvcRequestPostProcessors.user(users.loadUserByUsername(email));
    }

    private ResultActions changeOwner(String body) throws Exception {
        return mvc.perform(put("/api/v1/admin/sources/" + sourceId + "/owner").with(as("admin@nexora.local"))
                .contentType(MediaType.APPLICATION_JSON).content(body));
    }

    @Test
    void aFeedIsImportedInTheBackgroundAndItsErrorsAreVisibleToThePartner() throws Exception {
        long job = json.readTree(submit(sourceId, "feed.csv").andExpect(status().isAccepted())
                .andReturn().getResponse().getContentAsString()).get("id").asLong();
        String path = "/api/v1/partner/feeds/" + job;
        await().until(() -> jdbc.queryForObject("select status from ingestion_jobs where id = ?", String.class, job)
                .equals("PARTIALLY_FAILED"));
        mvc.perform(get(path)).andExpect(jsonPath("$.listingsCreated").value(1));
        mvc.perform(get(path + "/errors")).andExpect(jsonPath("$.content[0].sourceRecordKey").value("P-2"));
        mvc.perform(get("/api/v1/partner/feeds")).andExpect(jsonPath("$.content[0].id").value(job));
    }

    @Test
    void otherSourcesAndTheirJobsLookMissing() throws Exception {
        submit(1, "feed.csv").andExpect(status().isNotFound());
        mvc.perform(get("/api/v1/partner/feeds/1")).andExpect(status().isNotFound());
        mvc.perform(get("/api/v1/partner/feeds/1/errors")).andExpect(status().isNotFound());
        mvc.perform(get("/api/v1/partner/sources"))
                .andExpect(jsonPath("$[*].name", contains("Demo Partner Feed (synthetic)", "Partner IT")));
    }

    @Test
    void onlyCsvFilesAreAccepted() throws Exception {
        submit(sourceId, "feed.exe").andExpect(status().isBadRequest());
        assertThat(jdbc.queryForObject("select count(*) from ingestion_jobs where source_id = ?", Integer.class, sourceId)).isZero();
    }

    @Test
    void losingTheSourceEndsAccessAndOnlyPartnersCanOwnOne() throws Exception {
        changeOwner("{\"userId\":1}").andExpect(status().isConflict()); // the demo user is not a partner
        changeOwner("{\"userId\":null}").andExpect(status().isOk());
        submit(sourceId, "feed.csv").andExpect(status().isNotFound());
        mvc.perform(get("/api/v1/partner/sources")).andExpect(jsonPath("$", hasSize(1)));
        changeOwner("{\"userId\":" + partnerId + "}").andExpect(status().isOk());
        assertThat(jdbc.queryForList("select action from audit_events where entity_type = 'SOURCE' and entity_id = ?",
                String.class, sourceId)).containsExactly("SOURCE_OWNER_CHANGED", "SOURCE_OWNER_CHANGED");
    }
}
