package com.nexora;

import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.head;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.nexora.support.PostgresIntegrationTest;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.MockMvc;

/** How the files of the page are delivered: to everybody, kept by browsers, and with a content security policy. */
@PostgresIntegrationTest
class PageFilesIT {

    private static final String ASSET = "/assets/it-0a1b2c3d.css";

    @Autowired
    MockMvc mvc;

    @Test
    void browsersKeepFilesWithAHashInTheirNameButNoAnswerOfTheApi() throws Exception {
        mvc.perform(get(ASSET)).andExpect(status().isOk())
                .andExpect(header().string("Cache-Control", "max-age=31536000, private, immutable"));
        mvc.perform(get("/assets/missing.css")).andExpect(status().isNotFound())
                .andExpect(header().string("Cache-Control", containsString("no-store")));
        mvc.perform(get("/api/v1/categories")).andExpect(status().isOk())
                .andExpect(header().string("Cache-Control", containsString("no-store")));
    }

    @Test
    void headIsOpenForThePageOnly() throws Exception {
        mvc.perform(head(ASSET)).andExpect(status().isOk());
        mvc.perform(head("/api/v1/admin/users")).andExpect(status().isUnauthorized());
    }

    @Test
    void onlyOwnScriptsMayRun() throws Exception {
        mvc.perform(get(ASSET))
                .andExpect(header().string("Content-Security-Policy", containsString("default-src 'self'")))
                .andExpect(header().string("Referrer-Policy", "strict-origin-when-cross-origin"));
    }
}
