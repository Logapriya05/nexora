package com.nexora.normalization;

import static org.assertj.core.api.Assertions.assertThat;

import com.nexora.normalization.ProductNormalizer.AttributeExtraction;
import java.util.Map;
import org.junit.jupiter.api.Test;

class ProductNormalizerTest {

    private static AttributeExtraction fromTitle(String title, String brand) {
        return ProductNormalizer.extractAttributes(title, brand, null, null, null);
    }

    @Test
    void normalizesCasePunctuationAndWhitespace() {
        assertThat(ProductNormalizer.normalizeText("  NOVATEK  X2 (Black, 128 GB)!  ")).isEqualTo("novatek x2 black 128 gb");
        assertThat(ProductNormalizer.normalizeText("Oil 1.5 L.")).isEqualTo("oil 1.5 l");
    }

    @Test
    void brandAliasesAndModelCodesCompareEqual() {
        assertThat(ProductNormalizer.brandKey("Pure Leaf")).isEqualTo("pureleaf");
        assertThat(ProductNormalizer.brandKey("HARVEST-GOLD")).isEqualTo("harvestgold");
        assertThat(ProductNormalizer.compactModel("Z5-Lite")).isEqualTo(ProductNormalizer.compactModel("z5 lite"));
    }

    @Test
    void titleTokensGlueNumbersToUnits() {
        assertThat(ProductNormalizer.titleTokens("Novatek X2 128 GB")).containsExactly("novatek", "x2", "128gb");
    }

    @Test
    void extractsStorageAndColourAndIgnoresRam() {
        AttributeExtraction a = fromTitle("Novatek X2 (Black, 8GB RAM, 128 GB)", "Novatek");
        assertThat(a.conflicts()).isEmpty();
        assertThat(a.attributes()).isEqualTo(Map.of("storage_gb", "128", "color", "black"));
    }

    @Test
    void terabytesBecomeGigabytes() {
        assertThat(fromTitle("Phone 1TB", "X").attributes()).containsEntry("storage_gb", "1024");
    }

    @Test
    void convertsWeightAndVolumeUnits() {
        assertThat(fromTitle("Basmati Rice 5 kg", "Harvest Gold").attributes()).containsEntry("net_weight_g", "5000");
        assertThat(fromTitle("Basmati 500g", "X").attributes()).containsEntry("net_weight_g", "500");
        assertThat(fromTitle("Sunflower Oil 1 L", "X").attributes()).containsEntry("volume_ml", "1000");
        assertThat(fromTitle("Oil 1.5 litre", "X").attributes()).containsEntry("volume_ml", "1500");
        assertThat(fromTitle("Juice 250ml pack of 6", "X").attributes())
                .containsEntry("volume_ml", "250").containsEntry("pack_count", "6");
    }

    @Test
    void readsLengthInMillimetres() {
        assertThat(fromTitle("Vividra 43 inch 4K Smart TV", "Vividra").attributes()).containsEntry("length_mm", "1092");
        assertThat(fromTitle("Fry Pan 24 cm", "X").attributes()).containsEntry("length_mm", "240");
        assertThat(fromTitle("Fry Pan 24cm", "X").attributes()).containsEntry("length_mm", "240");
        assertThat(fromTitle("Tray 20 cm x 30 cm", "X").attributes()).doesNotContainKey("length_mm");
    }

    @Test
    void readsTheGenerationOfAProductButNotOfAPort() {
        assertThat(fromTitle("Sonique Buds (2nd Gen)", "Sonique").attributes()).containsEntry("generation", "2");
        assertThat(fromTitle("Sonique Buds 2nd generation", "Sonique").attributes()).containsEntry("generation", "2");
        assertThat(fromTitle("Sonique Buds Gen 2", "Sonique").attributes()).containsEntry("generation", "2");
        assertThat(fromTitle("Fast Cable USB 3.2 Gen 2", "X").attributes()).doesNotContainKey("generation");
    }

    @Test
    void fiveGIsANetworkNotAWeight() {
        assertThat(fromTitle("Novatek X2 5G 128GB", "Novatek").attributes()).doesNotContainKey("net_weight_g");
    }

    @Test
    void brandWordsAreNotReadAsColour() {
        assertThat(fromTitle("Harvest Gold Basmati Rice 5kg", "Harvest Gold").attributes()).doesNotContainKey("color");
    }

    @Test
    void explicitColumnMustAgreeWithTitle() {
        AttributeExtraction agree = ProductNormalizer.extractAttributes("X2 128GB", "N", "128 GB", "Gray", null);
        assertThat(agree.conflicts()).isEmpty();
        assertThat(agree.attributes()).containsEntry("storage_gb", "128").containsEntry("color", "grey");

        AttributeExtraction clash = ProductNormalizer.extractAttributes("X2 128GB", "N", "256", null, null);
        assertThat(clash.conflicts()).singleElement().asString().contains("storage_gb");
        assertThat(clash.attributes()).doesNotContainKey("storage_gb");
    }

    @Test
    void twoDifferentValuesInOneTitleAreAConflict() {
        assertThat(fromTitle("X2 128GB / 256GB", "N").conflicts()).isNotEmpty();
    }

    @Test
    void sizeColumnIsParsedAsWeightOrVolume() {
        assertThat(ProductNormalizer.extractAttributes("Rice", "X", null, null, "1 kg").attributes())
                .containsEntry("net_weight_g", "1000");
        assertThat(ProductNormalizer.extractAttributes("Rice", "X", null, null, "large").conflicts()).isNotEmpty();
    }

    @Test
    void aMakerHasOneKeyHoweverItIsWritten() {
        assertThat(ProductNormalizer.brandKey("LG Electronics, Inc.")).isEqualTo("lg");
        assertThat(ProductNormalizer.brandKey("Tom Tom")).isEqualTo(ProductNormalizer.brandKey("TomTom"));
        assertThat(ProductNormalizer.brandKey("Systems Inc")).isEqualTo("systems");
        assertThat(ProductNormalizer.brandKey("LG Chem")).isNotEqualTo("lg");
        assertThat(ProductNormalizer.brandKey(null)).isEmpty();
    }

    @Test
    void shorterNamesOfAMakerStartWithTheLongest() {
        assertThat(ProductNormalizer.shorterBrandKeys("Sony Computer Entertainment Inc")).containsExactly("sonycomputer", "sony");
        assertThat(ProductNormalizer.shorterBrandKeys("Sony")).isEmpty();
        assertThat(ProductNormalizer.shorterBrandKeys("T Fal")).isEmpty();
    }
}
