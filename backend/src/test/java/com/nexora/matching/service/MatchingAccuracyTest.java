package com.nexora.matching.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.nexora.matching.service.ProductMatcher.Candidate;
import com.nexora.matching.service.ProductMatcher.ListingIdentity;
import com.nexora.matching.service.ProductMatcher.Result;
import com.nexora.normalization.ProductNormalizer;
import com.nexora.normalization.ProductNormalizer.AttributeExtraction;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;

/** Precision and recall on real product names. The numbers are explained in docs/matching-accuracy.md. */
class MatchingAccuracyTest {

    private static final MatchingProperties DEFAULTS = new MatchingProperties(0.85, 0.50);

    /** What happened to the listings: linked by itself, suggested to a reviewer, or neither. */
    record Score(int listings, int withProduct, int autoRight, int autoWrong, int reviewRight, int reviewWrong,
                 int nothing, int rejected) {

        double precision() {
            return (double) autoRight / (autoRight + autoWrong);
        }

        double recall() {
            return (double) autoRight / withProduct;
        }

        double recallWithReview() {
            return (double) (autoRight + reviewRight) / withProduct;
        }
    }

    @Test
    void electronics() {
        LabelledNames data = LabelledNames.electronics();
        assertThat(data.catalog).hasSize(1081);
        assertThat(data.unusableProducts).isZero();

        Score score = score(data, false);

        // Exact on purpose: a changed rule must show here what it does to real names, better or worse.
        assertThat(score).isEqualTo(new Score(1092, 1088, 172, 2, 713, 166, 29, 10));
        assertThat(score.precision()).isGreaterThan(0.98);
        assertThat(score.recall()).isBetween(0.15, 0.16);
        assertThat(score.recallWithReview()).isBetween(0.81, 0.82);
    }

    @Test
    void aMissingProductIsNotReplacedByASimilarOne() {
        Score score = score(LabelledNames.electronics(), true);

        // The same two links as above; both look like gaps in the labels (docs/matching-accuracy.md).
        assertThat(score.autoRight()).isZero();
        assertThat(score.autoWrong()).isEqualTo(2);
    }

    @Test
    void groceries() {
        // The rules were made stricter because of this sample: rules-v4 linked 49 rightly and 57 wrongly.
        assertThat(score(LabelledNames.groceries(), false))
                .isEqualTo(new Score(16994, 2000, 10, 3, 710, 13039, 3042, 190));
    }

    /** @param withoutTruth takes the right products out of the catalog first, so that every link is a wrong one */
    private static Score score(LabelledNames data, boolean withoutTruth) {
        ProductMatcher matcher = new ProductMatcher(DEFAULTS.autoThreshold(), DEFAULTS.reviewThreshold());
        Map<String, List<Candidate>> byBrand = data.catalog.values().stream()
                .collect(Collectors.groupingBy(c -> ProductNormalizer.brandKey(c.brand())));
        int withProduct = 0;
        int[] auto = new int[2];
        int[] review = new int[2];
        int nothing = 0;
        int rejected = 0;
        for (LabelledNames.Row row : data.listings) {
            Set<Long> right = data.truth.getOrDefault(row.id(), Set.of());
            if (!right.isEmpty()) {
                withProduct++;
            }
            String brand = ProductNormalizer.brandKey(row.brand());
            AttributeExtraction extraction = ProductNormalizer.extractAttributes(row.title(), row.brand(), null, null, null);
            if (brand.isEmpty() || !extraction.conflicts().isEmpty()) {
                rejected++; // the import refuses the row
                continue;
            }
            List<String> shorter = ProductNormalizer.shorterBrandKeys(row.brand());
            List<Candidate> candidates = Stream.concat(Stream.of(brand), shorter.stream())
                    .flatMap(key -> byBrand.getOrDefault(key, List.of()).stream())
                    .filter(c -> !withoutTruth || !right.contains(c.productId())).toList();
            Result result = matcher.match(new ListingIdentity(brand, shorter, null, null, ProductNormalizer.titleTokens(row.title()),
                    extraction.attributes()), candidates);
            int wrong = result.productId() != null && right.contains(result.productId()) ? 0 : 1;
            switch (result.outcome()) {
                case AUTO_MATCH -> auto[wrong]++;
                case REVIEW -> review[wrong]++;
                case NO_CANDIDATE -> nothing++;
            }
        }
        return new Score(data.listings.size(), withProduct, auto[0], auto[1], review[0], review[1], nothing, rejected);
    }
}
