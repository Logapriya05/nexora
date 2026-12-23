package com.nexora.mandi;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.nexora.support.FakeSellerServer;
import com.nexora.support.FakeSellerServer.Answer;
import com.nexora.support.PostgresIntegrationTest;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;

/** From the feed to the page, with pages of two rows. */
@PostgresIntegrationTest
@ExtendWith(OutputCaptureExtension.class)
class MandiIT {

    private static final LocalDate TODAY = LocalDate.now(ZoneId.of("Asia/Kolkata"));

    @Autowired
    MockMvc mvc;

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    FakeSellerServer source;

    @Autowired
    MandiFetchService fetches;

    @Autowired
    MandiUpdater updater;

    @BeforeEach
    @AfterEach
    void empty() {
        jdbc.update("truncate mandi_prices, mandi_series, mandi_daily, mandi_fetches");
        source.answer(n -> Answer.status(404));
    }

    private static String row(String state, String market, String commodity, LocalDate date, String modal) {
        return """
                {"state":"%s","district":"D","market":"%s","commodity":"%s","variety":"Other","grade":"Local",
                 "arrival_date":"%s","min_price":%s,"max_price":%s,"modal_price":%s}
                """.formatted(state, market, commodity, date.format(DateTimeFormatter.ofPattern("dd/MM/uuuu")), modal, modal, modal);
    }

    /** Two rows per page, as the offset asks. */
    private void feed(String... rows) {
        source.answer(n -> {
            int offset = Integer.parseInt(source.lastQuery().replaceAll(".*offset=(\\d+).*", "$1"));
            List<String> page = List.of(rows).subList(Math.min(offset, rows.length), Math.min(offset + 2, rows.length));
            return Answer.json("{\"total\":%d,\"records\":[%s]}".formatted(rows.length, String.join(",", page)));
        });
    }

    @Test
    void savesEveryPageRejectsBadRowsAndShowsTheMedianPerKilogram() throws Exception {
        feed(row("Tamil Nadu", "Polur ", "Tomato", TODAY, "2000"), row("Tamil Nadu", "Arani", "Tomato", TODAY, "3000"),
                row("Punjab", "Patti", "Tomato", TODAY, "0.01"), row("Kerala", "Aluva", "Tomato", TODAY, "9000"),
                row("Kerala", "Aluva", "Onion", TODAY, "4500"));

        assertThat(fetches.fetch()).isTrue();

        assertThat(source.requests()).isEqualTo(3);
        assertThat(source.lastQuery()).contains("api-key=it-key");
        mvc.perform(get("/api/v1/mandi-prices")).andExpect(status().isOk())
                .andExpect(jsonPath("$.enabled").value(true))
                .andExpect(jsonPath("$.priceDate").value(TODAY.toString()))
                .andExpect(jsonPath("$.lastFetch.received").value(5))
                .andExpect(jsonPath("$.lastFetch.saved").value(4))
                .andExpect(jsonPath("$.lastFetch.rejected").value(1))
                .andExpect(jsonPath("$.states", hasSize(2)))
                .andExpect(jsonPath("$.commodities[0].name").value("Tomato"))
                .andExpect(jsonPath("$.commodities[0].pricePerKg").value(30.0))
                .andExpect(jsonPath("$.commodities[0].markets").value(3));
        mvc.perform(get("/api/v1/mandi-prices").param("state", "Tamil Nadu"))
                .andExpect(jsonPath("$.commodities", hasSize(1)))
                .andExpect(jsonPath("$.commodities[0].pricePerKg").value(25.0));
        mvc.perform(get("/api/v1/mandi-prices/markets").param("commodity", "Tomato").param("size", "2"))
                .andExpect(jsonPath("$.totalElements").value(3)).andExpect(jsonPath("$.totalPages").value(2))
                .andExpect(jsonPath("$.content[0].market").value("Aluva"))
                .andExpect(jsonPath("$.content[0].usualPerKg").value(90.0));
    }

    /** The source changed between two pages: A arrives twice and B, which moved forward, not at all. */
    @Test
    void readsAgainWhenRepeatedRowsHideAnotherOne() {
        String a = row("Kerala", "A", "Onion", TODAY, "4000");
        String b = row("Kerala", "B", "Onion", TODAY, "4000");
        String c = row("Kerala", "C", "Onion", TODAY, "4000");
        source.answer(n -> Answer.json("{\"total\":3,\"records\":[" + switch (n) {
            case 1 -> c + "," + a;
            case 2 -> a;
            case 3 -> a + "," + b;
            default -> c;
        } + "]}"));

        assertThat(fetches.fetch()).isTrue();

        assertThat(source.requests()).isEqualTo(4);
        assertThat(jdbc.queryForObject("select count(*) from mandi_prices", Integer.class)).isEqualTo(3);
        assertThat(jdbc.queryForObject("select received from mandi_fetches", Integer.class)).isEqualTo(3);
    }

    @Test
    void savesTheFirstReadWhenReadingAgainFailsOrFindsNothingNew() {
        String a = row("Kerala", "A", "Onion", TODAY, "4000");
        String twice = "{\"total\":2,\"records\":[" + a + "," + a + "]}";
        source.answer(n -> n == 1 ? Answer.json(twice) : Answer.status(403));
        assertThat(fetches.fetch()).isTrue();
        assertThat(jdbc.queryForObject("select count(*) from mandi_prices", Integer.class)).isEqualTo(1);

        source.answer(n -> Answer.json(twice));
        assertThat(fetches.fetch()).isTrue();
        assertThat(source.requests()).as("one extra read, not endless ones").isEqualTo(2);
    }

    @Test
    void sameDayAgainReplacesPricesInsteadOfAddingThem() {
        feed(row("Kerala", "Aluva", "Onion", TODAY, "4500"));
        fetches.fetch();
        feed(row("Kerala", "Aluva ", "Onion", TODAY, "4700"));
        fetches.fetch();
        assertThat(jdbc.queryForList("select modal_price::int from mandi_prices", Integer.class)).containsExactly(4700);
        assertThat(jdbc.queryForList("select typical_price::int from mandi_daily where state = ''", Integer.class)).containsExactly(4700);
    }

    @Test
    void comparesWithTheDayBeforeAndKeepsTheHistory() throws Exception {
        feed(row("Kerala", "Aluva", "Onion", TODAY.minusDays(1), "4000"), row("Kerala", "Aluva", "Onion", TODAY, "5000"));
        fetches.fetch();
        mvc.perform(get("/api/v1/mandi-prices")).andExpect(jsonPath("$.commodities[0].previousPricePerKg").value(40.0));
        mvc.perform(get("/api/v1/mandi-prices/history").param("commodity", "Onion"))
                .andExpect(jsonPath("$", hasSize(2))).andExpect(jsonPath("$[0].date").value(TODAY.toString()));
    }

    /** Shortly after midnight only a few markets have reported; the page stays on the full day. */
    @Test
    void doesNotShowADayWithOnlyAFewPrices() throws Exception {
        LocalDate yesterday = TODAY.minusDays(1);
        feed(row("Kerala", "A", "Onion", yesterday, "4000"), row("Kerala", "B", "Onion", yesterday, "4000"),
                row("Kerala", "C", "Onion", yesterday, "4000"), row("Kerala", "D", "Onion", yesterday, "4000"),
                row("Kerala", "E", "Onion", yesterday, "4000"), row("Kerala", "A", "Onion", TODAY, "6000"));
        fetches.fetch();
        mvc.perform(get("/api/v1/mandi-prices")).andExpect(jsonPath("$.priceDate").value(yesterday.toString()));
    }

    @Test
    void repeatsAPageAfterATemporaryFailure() {
        source.answer(n -> n < 3 ? Answer.status(503) : Answer.json("{\"total\":1,\"records\":[" + row("Kerala", "Aluva", "Onion", TODAY, "4500") + "]}"));
        assertThat(fetches.fetch()).isTrue();
        assertThat(source.requests()).isEqualTo(3);
    }

    @Test
    void aFailureKeepsTheOldPricesAndNeverLogsTheKey(CapturedOutput output) {
        feed(row("Kerala", "Aluva", "Onion", TODAY, "4500"));
        fetches.fetch();
        String page = "{\"total\":4,\"records\":[" + row("Kerala", "Aluva", "Onion", TODAY, "1000") + "]}";
        source.answer(n -> n == 1 ? Answer.json(page) : Answer.status(403));
        assertThat(fetches.fetch()).isFalse();
        source.answer(n -> Answer.status(500));
        assertThat(fetches.fetch()).isFalse();

        assertThat(jdbc.queryForList("select modal_price::int from mandi_prices", Integer.class)).containsExactly(4500);
        assertThat(jdbc.queryForList("select message from mandi_fetches where status = 'FAILED' order by id", String.class))
                .containsExactly("data.gov.in refused the request (403); check NEXORA_MANDI_API_KEY", "data.gov.in answered 500");
        assertThat(output).contains("Mandi prices were not updated").doesNotContain("it-key");
    }

    @Test
    void isDueOncePerDayAndWaitsAfterAFailure() {
        assertThat(updater.isDue()).isTrue();
        fetches.fetch(); // refused
        assertThat(updater.isDue()).as("right after a failure").isFalse();
        jdbc.update("update mandi_fetches set started_at = started_at - interval '31 minutes'");
        assertThat(updater.isDue()).as("half an hour later").isTrue();
        feed(row("Kerala", "Aluva", "Onion", TODAY, "4500"));
        fetches.fetch();
        assertThat(updater.isDue()).as("after a success").isFalse();
        jdbc.update("update mandi_fetches set started_at = started_at - interval '1 day'");
        assertThat(updater.isDue()).as("a day later").isTrue();
    }

    @Test
    void answersWithoutPrices() throws Exception {
        mvc.perform(get("/api/v1/mandi-prices")).andExpect(status().isOk()).andExpect(jsonPath("$.priceDate").isEmpty());
        mvc.perform(get("/api/v1/mandi-prices/markets").param("commodity", "Onion")).andExpect(jsonPath("$.totalElements").value(0));
        mvc.perform(get("/api/v1/mandi-prices/history").param("commodity", "Onion")).andExpect(jsonPath("$", hasSize(0)));
        mvc.perform(get("/api/v1/mandi-prices/markets")).andExpect(status().isBadRequest());
    }
}
