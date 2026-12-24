package com.nexora.matching;

import static org.assertj.core.api.Assertions.assertThat;

import com.nexora.normalization.ProductNormalizer;
import com.nexora.support.PostgresIntegrationTest;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.transaction.annotation.Transactional;

/** The maker's key exists in Java and in V20__brand_key.sql. If they differ, products are silently not found. */
@PostgresIntegrationTest
class BrandKeyIT {

    @Autowired
    private JdbcClient jdbc;

    @Test
    void theDatabaseBuildsTheSameKeyAsJava() {
        for (String brand : List.of("LG", "LG Electronics, Inc.", "Tom Tom", "H&M", "Co", "Systems Inc", "Dr. Oetker",
                "  Tata  Consumer Products Pvt. Ltd. ", "Nestlé", "3M Company", "Pioneer Electronics USA", "ＬＧ", "!")) {
            String key = jdbc.sql("select nexora_brand_key(:brand)").param("brand", brand).query(String.class).single();
            assertThat(key).as(brand).isEqualTo(ProductNormalizer.brandKey(brand));
        }
    }

    @Test
    @Transactional
    void theIndexServesTheSearchForAMaker() {
        // The demo catalog is so small that reading all of it, directly or through any other index, can look cheapest.
        // Only the plan that combines the two indexes made for this search is left.
        for (String other : List.of("enable_seqscan", "enable_indexscan", "enable_indexonlyscan")) {
            jdbc.sql("set local " + other + " = off").update();
        }
        String plan = String.join("\n", jdbc.sql("""
                explain select id from canonical_products where nexora_brand_key(brand) in ('lg', 'lgelectronics') or lower(brand) = 'lg'
                """).query(String.class).list());
        assertThat(plan).contains("ix_canonical_products_brand_key", "ix_canonical_products_brand ");
    }
}
