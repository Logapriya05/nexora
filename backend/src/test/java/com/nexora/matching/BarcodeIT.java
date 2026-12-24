package com.nexora.matching;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.nexora.support.PostgresIntegrationTest;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.test.context.TestSecurityContextHolder;
import org.springframework.security.test.context.support.WithUserDetails;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

/** Barcodes from the file to the match. Numbers that start with 952 are reserved for examples. */
@PostgresIntegrationTest
@WithUserDetails("admin@nexora.local")
class BarcodeIT {

    private static final String FIRST = "9520123456788";
    private static final String SECOND = "9520123456795";

    @Autowired
    MockMvc mvc;

    @Autowired
    JdbcTemplate jdbc;

    long sourceId;
    int day = 1;

    @BeforeEach
    void createSource() {
        sourceId = jdbc.queryForObject("insert into sources (name, source_type, status) values (?, 'CSV', 'ACTIVE') returning id",
                Long.class, "Barcode IT " + UUID.randomUUID());
    }

    @AfterEach
    void deleteWhatWasCreated() {
        String ours = "(select l.id from listings l join source_products sp on sp.id = l.source_product_id where sp.source_id = ?)";
        jdbc.update("delete from product_barcodes where barcode like '0952%'");
        jdbc.update("delete from match_decisions where listing_id in " + ours, sourceId);
        jdbc.update("delete from price_observations where listing_id in " + ours, sourceId);
        jdbc.update("delete from listings where id in " + ours, sourceId);
        jdbc.update("delete from source_products where source_id = ?", sourceId);
        jdbc.update("delete from stores where source_id = ?", sourceId);
        jdbc.update("delete from ingestion_jobs where source_id = ?", sourceId);
        jdbc.update("delete from sources where id = ?", sourceId);
    }

    /** Each row: external id, title, barcode. */
    private void importRows(String... rows) throws Exception {
        StringBuilder csv = new StringBuilder("external_id,title,barcode,store_name,brand,model,price,currency,availability,observed_at\n");
        for (String row : rows) {
            csv.append(row).append(",IT Store,Annapoorna Mills,Whole Wheat Atta,100,INR,IN_STOCK,2026-12-0").append(day).append("T06:00:00Z\n");
        }
        day++;
        mvc.perform(multipart("/api/v1/admin/ingestion-jobs")
                        .file(new MockMultipartFile("file", "it.csv", "text/csv", csv.toString().getBytes(StandardCharsets.UTF_8)))
                        .param("sourceId", "" + sourceId))
                .andExpect(status().isCreated()).andExpect(jsonPath("$.status").value("COMPLETED"));
    }

    private long id(String externalId) {
        return jdbc.queryForObject("select l.id from listings l join source_products sp on sp.id = l.source_product_id"
                + " where sp.source_id = ? and sp.external_product_id = ?", Long.class, sourceId, externalId);
    }

    private ResultActions decide(String externalId, String action, long productId) throws Exception {
        return mvc.perform(post("/api/v1/admin/match-reviews/" + id(externalId) + "/decision").contentType(MediaType.APPLICATION_JSON)
                .content("{\"action\":\"" + action + "\",\"productId\":" + productId + "}"));
    }

    /** For example "MATCHED 9" or "NEEDS_REVIEW null". */
    private String state(String externalId) {
        return jdbc.queryForObject("select match_status || ' ' || coalesce(canonical_product_id::text, 'null') from listings where id = ?",
                String.class, id(externalId));
    }

    @Test
    void oneDecisionLinksEveryListingWithTheBarcodeNowAndLater() throws Exception {
        importRows("A,Annapoorna Mills Whole Wheat Atta," + FIRST, "B,Annapoorna Mills Whole Wheat Atta Flour," + FIRST, "C,Annapoorna Mills Whole Wheat Atta," + SECOND);
        assertThat(List.of(state("A"), state("B"), state("C"))).containsOnly("NEEDS_REVIEW null");
        mvc.perform(get("/api/v1/admin/match-reviews").param("size", "50"))
                .andExpect(jsonPath("$.content[?(@.listingId == " + id("A") + ")].barcode").value("0" + FIRST));

        decide("A", "APPROVE", 9).andExpect(status().isOk()).andExpect(jsonPath("$.reasons").value(containsString("learned")));
        importRows("D,Annapoorna Atta," + FIRST, "E,Annapoorna Mills Whole Wheat Atta 10kg," + FIRST);

        assertThat(state("B")).isEqualTo("MATCHED 9");
        assertThat(state("C")).isEqualTo("NEEDS_REVIEW null");
        assertThat(state("D")).isEqualTo("MATCHED 9");
        assertThat(state("E")).as("10 kg contradicts the product of the barcode").isEqualTo("NEEDS_REVIEW null");
    }

    @Test
    void anAutomaticMatchTeachesNoBarcode() throws Exception {
        importRows("A,Annapoorna Mills Whole Wheat Atta 5kg," + FIRST);
        assertThat(state("A")).isEqualTo("MATCHED 9");
        assertThat(jdbc.queryForObject("select count(*) from product_barcodes", Integer.class)).isZero();
    }

    @Test
    void aBarcodeCannotBelongToTwoProductsButAMistakeCanBeCorrected() throws Exception {
        importRows("A,Annapoorna Mills Whole Wheat Atta," + FIRST, "B,Annapoorna Mills Whole Wheat Atta Flour," + FIRST);
        decide("A", "APPROVE", 9).andExpect(status().isOk());
        importRows("C,Annapoorna Mills Whole Wheat Atta 10kg," + FIRST);
        decide("C", "APPROVE", 10).andExpect(status().isConflict()).andExpect(jsonPath("$.detail").value(containsString("belongs to product 9")));

        decide("A", "REASSIGN", 10).andExpect(status().isOk());
        assertThat(state("B")).as("moves along, because it has the same barcode").isEqualTo("MATCHED 10");
        assertThat(state("C")).isEqualTo("MATCHED 10");
    }

    @Test
    void aBarcodeAddedLaterDoesNotUndoADecisionButAnotherOneDoes() throws Exception {
        importRows("A,Annapoorna Mills Whole Wheat Atta,");
        decide("A", "APPROVE", 9).andExpect(status().isOk());
        importRows("A,Annapoorna Mills Whole Wheat Atta," + FIRST);
        assertThat(state("A")).isEqualTo("MATCHED 9");
        importRows("A,Annapoorna Mills Whole Wheat Atta,"); // does not mention it
        assertThat(jdbc.queryForObject("select barcode from listings where id = ?", String.class, id("A"))).isEqualTo("0" + FIRST);
        importRows("A,Annapoorna Mills Whole Wheat Atta," + SECOND);
        assertThat(state("A")).isEqualTo("NEEDS_REVIEW null");
    }

    /** The primary key decides; without it the barcode would belong to whoever wrote last. */
    @Test
    void twoReviewersCannotGiveOneBarcodeToTwoProducts() throws Exception {
        importRows("A,Annapoorna Mills Whole Wheat Atta," + FIRST, "B,Annapoorna Mills Whole Wheat Atta Flour," + FIRST);
        SecurityContext admin = TestSecurityContextHolder.getContext();
        CountDownLatch go = new CountDownLatch(1);
        List<Integer> statuses = new ArrayList<>();
        try (ExecutorService pool = Executors.newFixedThreadPool(2)) {
            List<Future<Integer>> results = new ArrayList<>();
            for (int i = 0; i < 2; i++) {
                String listing = i == 0 ? "A" : "B";
                int product = i + 9;
                results.add(pool.submit(() -> {
                    TestSecurityContextHolder.setContext(admin);
                    go.await();
                    return decide(listing, "APPROVE", product).andReturn().getResponse().getStatus();
                }));
            }
            go.countDown();
            for (Future<Integer> result : results) {
                statuses.add(result.get(20, TimeUnit.SECONDS));
            }
        }
        assertThat(statuses).containsExactlyInAnyOrder(200, 409);
    }
}
