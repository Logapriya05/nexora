package com.nexora.matching.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.nexora.matching.service.ProductMatcher.Candidate;
import com.nexora.matching.service.ProductMatcher.ListingIdentity;
import com.nexora.matching.service.ProductMatcher.Outcome;
import com.nexora.matching.service.ProductMatcher.Result;
import com.nexora.normalization.ProductNormalizer;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class ProductMatcherTest {

    private final ProductMatcher matcher = new ProductMatcher(0.85, 0.50);

    private static final Candidate X2_128 = new Candidate(1, "Novatek", "X2", "novatek x2 128gb black",
            Map.of("storage_gb", "128", "color", "black"));
    private static final Candidate X2_256 = new Candidate(2, "Novatek", "X2", "novatek x2 256gb black",
            Map.of("storage_gb", "256", "color", "black"));
    private static final List<Candidate> PHONES = List.of(X2_128, X2_256);

    private static ListingIdentity listing(String title, String model, Map<String, String> attributes) {
        return new ListingIdentity("novatek", model == null ? null : ProductNormalizer.compactModel(model),
                ProductNormalizer.titleTokens(title), attributes);
    }

    @Test
    void exactVariantIsMatchedAutomatically() {
        Result r = matcher.match(listing("Novatek X2 (Black, 128 GB)", "X2",
                Map.of("storage_gb", "128", "color", "black")), PHONES);
        assertThat(r.outcome()).isEqualTo(Outcome.AUTO_MATCH);
        assertThat(r.productId()).isEqualTo(1L);
        assertThat(r.reasons()).anyMatch(s -> s.contains("product 2 excluded: storage_gb 128 vs 256"));
    }

    @Test
    void differentStorageIsNeverMergedEvenWithIdenticalName() {
        // 512 GB conflicts with both stored variants: no candidate survives, nothing is merged.
        Result r = matcher.match(listing("Novatek X2 512GB Black", "X2",
                Map.of("storage_gb", "512", "color", "black")), PHONES);
        assertThat(r.outcome()).isEqualTo(Outcome.NO_CANDIDATE);
        assertThat(r.productId()).isNull();
    }

    @Test
    void missingIdentityAttributeGoesToReviewNotAutoMatch() {
        Result r = matcher.match(listing("Novatek X2 Black", "X2", Map.of("color", "black")), PHONES);
        assertThat(r.outcome()).isEqualTo(Outcome.REVIEW);
        assertThat(r.reasons()).anyMatch(s -> s.contains("listing does not state storage_gb"));
        assertThat(r.reasons()).anyMatch(s -> s.contains("ambiguous"));
    }

    @Test
    void extraAttributeTheProductDoesNotDefineGoesToReview() {
        Candidate rice = new Candidate(6, "Novatek", "Rice", "novatek rice 5kg", Map.of("net_weight_g", "5000"));
        Result r = matcher.match(listing("Novatek Rice 5kg pack of 2", "Rice",
                Map.of("net_weight_g", "5000", "pack_count", "2")), List.of(rice));
        assertThat(r.outcome()).isEqualTo(Outcome.REVIEW);
    }

    @Test
    void modelFoundInTitleCanAutoMatch() {
        Candidate rice = new Candidate(6, "Harvest Gold", "Basmati Rice 5kg", "harvest gold basmati rice 5kg",
                Map.of("net_weight_g", "5000"));
        Result r = new ProductMatcher(0.85, 0.50).match(new ListingIdentity("harvest gold", null,
                ProductNormalizer.titleTokens("Harvest Gold Basmati Rice 5 kg"), Map.of("net_weight_g", "5000")),
                List.of(rice));
        assertThat(r.outcome()).isEqualTo(Outcome.AUTO_MATCH);
    }

    @Test
    void otherBrandsAreNotCandidates() {
        Candidate other = new Candidate(9, "Zentro", "X2", "zentro x2 128gb black", Map.of("storage_gb", "128"));
        Result r = matcher.match(listing("Novatek X2 128GB", "X2", Map.of("storage_gb", "128")), List.of(other));
        assertThat(r.outcome()).isEqualTo(Outcome.NO_CANDIDATE);
    }

    @Test
    void scoreIsReportedWithFourDecimals() {
        Result r = matcher.match(listing("Novatek X2 128GB Black", "X2",
                Map.of("storage_gb", "128", "color", "black")), PHONES);
        assertThat(r.score().scale()).isEqualTo(4);
        assertThat(r.score()).isEqualByComparingTo("1.0000");
    }

    @Test
    void conflictsListsOnlyDifferingSharedKeys() {
        assertThat(ProductMatcher.conflicts(Map.of("storage_gb", "128", "color", "blue"),
                Map.of("storage_gb", "128", "color", "black", "form_factor", "in-ear")))
                .containsExactly("color blue vs black");
    }
}
