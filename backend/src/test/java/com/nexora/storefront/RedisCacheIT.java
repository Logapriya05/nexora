package com.nexora.storefront;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.nexora.support.RedisKafkaContainers;
import com.nexora.support.RedisKafkaTest;
import io.micrometer.core.instrument.MeterRegistry;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Set;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.test.context.support.WithUserDetails;
import org.springframework.test.web.servlet.MockMvc;

/** Cache-aside with a real Redis: what is stored, when it is replaced, and what happens when Redis stops answering. */
@RedisKafkaTest
@WithUserDetails("admin@nexora.local")
class RedisCacheIT {

    private static final String BY_PRICE = "/api/v1/products?sort=PRICE_ASC&size=20";
    private static final String HOME = "/api/v1/home";

    @Autowired
    MockMvc mvc;

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    StringRedisTemplate template;

    @Autowired
    MeterRegistry meters;

    @BeforeEach
    void emptyCache() {
        await().ignoreExceptions().until(() -> template.keys("nexora:*") != null);
        Set<String> keys = template.keys("nexora:*");
        template.delete(keys);
        // After a failure in another test Redis is asked again half a second later.
        await().until(() -> {
            read(HOME);
            return !template.keys("nexora:v1:home:*").isEmpty();
        });
    }

    @AfterEach
    void deleteTheImportedOffer() {
        String listings = "(select l.id from listings l join source_products sp on sp.id = l.source_product_id"
                + " where sp.external_product_id = 'CACHE-1')";
        jdbc.update("delete from match_decisions where listing_id in " + listings);
        jdbc.update("delete from price_observations where listing_id in " + listings);
        jdbc.update("delete from listings where id in " + listings);
        jdbc.update("delete from source_products where external_product_id = 'CACHE-1'");
        jdbc.update("update categories set name = 'Staples' where slug = 'staples'");
        jdbc.update("delete from stores where name = 'Cache Store'");
        jdbc.update("delete from ingestion_jobs where file_name = 'cache.csv'");
    }

    @Test
    void theSecondVisitorGetsTheSameAnswerFromRedis() throws Exception {
        String first = read(BY_PRICE);
        double hits = hits("products-by-price");
        assertThat(read(BY_PRICE)).isEqualTo(first);
        assertThat(hits("products-by-price")).isEqualTo(hits + 1);

        String key = template.keys("nexora:v1:products-by-price:*").iterator().next();
        assertThat(template.getExpire(key)).isBetween(1L, 60L);

        String home = read(HOME);
        hits = hits("home");
        assertThat(read(HOME)).isEqualTo(home);
        assertThat(hits("home")).isEqualTo(hits + 1);
    }

    @Test
    void anImportReplacesTheStoredAnswersAtOnce() throws Exception {
        String before = read(BY_PRICE);
        String homeBefore = read(HOME);
        importPrice("111.00");
        assertThat(before).doesNotContain("111.00");
        assertThat(read(BY_PRICE)).contains("\"lowestPrice\":111.00");
        assertThat(read(HOME)).isNotEqualTo(homeBefore);
    }

    @Test
    void aRenamedCategoryIsOnTheStartPageAtOnce() throws Exception {
        assertThat(read(HOME)).contains("\"Staples\"");
        Long id = jdbc.queryForObject("select id from categories where slug = 'staples'", Long.class);
        Integer version = jdbc.queryForObject("select version from categories where id = ?", Integer.class, id);
        mvc.perform(patch("/api/v1/admin/categories/" + id).contentType(MediaType.APPLICATION_JSON)
                .content("{\"name\":\"Staples IT\",\"version\":" + version + "}")).andExpect(status().isOk());
        assertThat(read(HOME)).contains("\"Staples IT\"");
    }

    @Test
    void whenRedisStopsAnsweringPagesAndImportsWorkWithoutIt() throws Exception {
        String before = read(BY_PRICE);
        RedisKafkaContainers.whilePaused(RedisKafkaContainers.REDIS, () -> {
            long start = System.nanoTime();
            assertThat(read(BY_PRICE)).isEqualTo(before);
            assertThat(read(HOME)).contains("\"stats\"");
            assertThat(Duration.ofNanos(System.nanoTime() - start)).isLessThan(Duration.ofSeconds(3));
            importPrice("112.00");
            assertThat(read(BY_PRICE)).contains("\"lowestPrice\":112.00");
            mvc.perform(get("/actuator/health")).andExpect(status().isOk());
        });
        await().atMost(Duration.ofSeconds(20)).until(() -> {
            double hits = hits("products-by-price");
            read(BY_PRICE);
            return hits("products-by-price") > hits;
        });
    }

    private void importPrice(String price) throws Exception {
        String csv = "external_id,store_name,title,brand,model,price,currency,availability,observed_at\n"
                + "CACHE-1,Cache Store,\"Annapoorna Mills Whole Wheat Atta (10 kg)\",Annapoorna Mills,Whole Wheat Atta," + price + ",INR,IN_STOCK,2026-12-12T06:00:00Z\n";
        mvc.perform(multipart("/api/v1/admin/ingestion-jobs")
                        .file(new MockMultipartFile("file", "cache.csv", "text/csv", csv.getBytes(StandardCharsets.UTF_8)))
                        .param("sourceId", "2"))
                .andExpect(status().isCreated());
    }

    private String read(String path) throws Exception {
        return mvc.perform(get(path)).andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
    }

    private double hits(String cache) {
        return meters.counter("nexora.cache.requests", "cache", cache, "result", "hit").count();
    }
}
