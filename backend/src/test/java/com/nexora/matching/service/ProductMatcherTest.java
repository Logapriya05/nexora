package com.nexora.matching.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.nexora.matching.service.ProductMatcher.Candidate;
import com.nexora.matching.service.ProductMatcher.ListingIdentity;
import com.nexora.matching.service.ProductMatcher.Outcome;
import com.nexora.matching.service.ProductMatcher.Result;
import com.nexora.normalization.ProductNormalizer;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;

class ProductMatcherTest {

    private final ProductMatcher matcher = new ProductMatcher(0.85, 0.50);

    private static final Candidate X2_128 = new Candidate(1, "Novatek", "X2", "novatek x2 128gb black",
            Map.of("storage_gb", "128", "color", "black"));
    private static final Candidate X2_256 = new Candidate(2, "Novatek", "X2", "novatek x2 256gb black",
            Map.of("storage_gb", "256", "color", "black"));
    private static final List<Candidate> PHONES = List.of(X2_128, X2_256);

    private static ListingIdentity listing(String title, String model, Map<String, String> attributes) {
        return new ListingIdentity("novatek", List.of(), model == null ? null : ProductNormalizer.compactModel(model), null,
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
        Result r = new ProductMatcher(0.85, 0.50).match(new ListingIdentity("harvestgold", List.of(), null, null,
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

    private static Result matchCamera(String productModel, String title) {
        Candidate camera = new Candidate(20, "Novatek", productModel, "novatek compact camera " + productModel, Map.of());
        return new ProductMatcher(0.85, 0.50).match(listing(title, null, Map.of()), List.of(camera));
    }

    @Test
    void aModelCodeIsFoundHoweverTheSellerSplitsIt() {
        assertThat(matchCamera("DSCW150", "Novatek Cyber DSC-W150 Digital Camera 8 MP").outcome()).isEqualTo(Outcome.AUTO_MATCH);
        assertThat(matchCamera("DSC-W150", "NOVATEK DSCW150").outcome()).isEqualTo(Outcome.AUTO_MATCH);
    }

    @Test
    void aLongerCodeIsAnotherModel() {
        assertThat(matchCamera("DSCW150", "Novatek DSC-W1500 Digital Camera").outcome()).isNotEqualTo(Outcome.AUTO_MATCH);
        assertThat(matchCamera("DSCW150", "Novatek XDSC-W150 Digital Camera").outcome()).isNotEqualTo(Outcome.AUTO_MATCH);
    }

    @Test
    void anAccessoryForAModelGoesToReview() {
        assertThat(matchCamera("DSCW150", "Novatek Leather Case for DSC-W150").outcome()).isEqualTo(Outcome.REVIEW);
    }

    @Test
    void aModelNameIsNotACodeBecauseAnotherWordCanFollow() {
        assertThat(matchCamera("Nova 15", "Novatek Nova 15 Pro with a long description of the phone").outcome())
                .isEqualTo(Outcome.REVIEW);
        assertThat(ProductMatcher.isModelCode("Nova15")).isFalse();
        assertThat(ProductMatcher.isModelCode("Z5 Lite 2026")).isFalse();
        assertThat(ProductMatcher.isModelCode("WH-1000XM4")).isTrue();
    }

    @Test
    void aSimilarMakerIsSuggestedButNeverLinked() {
        Candidate camera = new Candidate(20, "Novatek", "DSCW150", "novatek camera dscw150", Map.of());
        ListingIdentity listing = new ListingIdentity("novatekcameras", List.of("novatek"), null, null,
                ProductNormalizer.titleTokens("Novatek DSCW150 Camera"), Map.of());
        Result r = matcher.match(listing, List.of(camera));
        assertThat(r.outcome()).isEqualTo(Outcome.REVIEW);
        assertThat(r.reasons()).anyMatch(s -> s.contains("maker is only similar to 'Novatek'"));

        Candidate exact = new Candidate(21, "Novatek Cameras", "DSCW150", "novatek camera dscw150", Map.of());
        assertThat(matcher.match(listing, List.of(camera, exact)).productId()).isEqualTo(21L);
        assertThat(matcher.match(listing, List.of(camera, exact)).outcome()).isEqualTo(Outcome.AUTO_MATCH);
    }

    @Test
    void aNameInTheTitleIsLinkedOnlyIfAllWordsAndASizeAgree() {
        Candidate milk = new Candidate(30, "Novatek", "Whole Milk", "novatek whole milk 500 ml", Map.of("volume_ml", "500"));
        assertThat(matchMilk(milk, "NOVATEK Whole Milk 0.5 L", Map.of("volume_ml", "500")).outcome()).isEqualTo(Outcome.AUTO_MATCH);

        Result r = matchMilk(milk, "Novatek Diet Whole Milk 500ml", Map.of("volume_ml", "500"));
        assertThat(r.outcome()).isEqualTo(Outcome.REVIEW);
        assertThat(r.reasons()).contains("only the listing says diet");

        Candidate noSize = new Candidate(31, "Novatek", "Whole Milk", "novatek whole milk", Map.of());
        r = matchMilk(noSize, "Novatek Whole Milk", Map.of());
        assertThat(r.outcome()).isEqualTo(Outcome.REVIEW);
        assertThat(r.reasons()).contains("a size is not stated on both sides");

        Candidate tuna = new Candidate(32, "Novatek", "White Tuna", "novatek white tuna", Map.of("color", "white"));
        assertThat(matchMilk(tuna, "Novatek White Tuna", Map.of("color", "white")).outcome()).isEqualTo(Outcome.REVIEW);
    }

    private Result matchMilk(Candidate product, String title, Map<String, String> attributes) {
        return matcher.match(listing(title, null, attributes), List.of(product));
    }

    private static final Candidate X2_WITH_BARCODE = new Candidate(1, "Novatek", "X2", "novatek x2 128gb black",
            Map.of("storage_gb", "128", "color", "black"), Set.of("09520123456788"));

    private Result matchBarcode(String brandKey, String barcode, Map<String, String> attributes) {
        return matcher.match(new ListingIdentity(brandKey, List.of(), "x2", barcode,
                ProductNormalizer.titleTokens("Novatek X2"), attributes), List.of(X2_WITH_BARCODE, X2_256));
    }

    @Test
    void aKnownBarcodeDecidesAlthoughTheTitleSaysLittle() {
        Result r = matchBarcode("novatek", "09520123456788", Map.of());
        assertThat(r.outcome()).isEqualTo(Outcome.AUTO_MATCH);
        assertThat(r.productId()).isEqualTo(1L);
        assertThat(r.reasons()).containsExactly("barcode 09520123456788 belongs to product 1");
    }

    @Test
    void aKnownBarcodeThatContradictsTheListingGoesToReview() {
        Result r = matchBarcode("novatek", "09520123456788", Map.of("storage_gb", "256"));
        assertThat(r.outcome()).isEqualTo(Outcome.REVIEW);
        assertThat(r.reasons()).contains("storage_gb 256 vs 128");
        assertThat(matchBarcode("zentro", "09520123456788", Map.of()).outcome()).isEqualTo(Outcome.REVIEW);
    }

    @Test
    void anotherBarcodeThanTheProductsStopsAnAutomaticMatch() {
        Map<String, String> same = Map.of("storage_gb", "128", "color", "black");
        assertThat(matchBarcode("novatek", null, same).outcome()).isEqualTo(Outcome.AUTO_MATCH);
        Result r = matchBarcode("novatek", "09520123456795", same);
        assertThat(r.outcome()).isEqualTo(Outcome.REVIEW);
        assertThat(r.productId()).isEqualTo(1L);
        assertThat(r.reasons()).contains("product has another barcode than 09520123456795");
    }
}
