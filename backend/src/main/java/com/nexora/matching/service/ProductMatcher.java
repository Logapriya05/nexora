package com.nexora.matching.service;

import com.nexora.normalization.ProductNormalizer;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Conservative, explainable matching of one listing against candidate canonical products.
 *
 * <p>Rules (version {@value #RULE_VERSION}):
 * <ol>
 *   <li>A candidate whose identity attribute differs from the listing's (256 GB vs 128 GB,
 *       5 kg vs 1 kg) is excluded outright. Similar names never override a variant difference.</li>
 *   <li>Score = 0.30 brand + 0.35 model + 0.20 attribute agreement + 0.15 title similarity. A model that is only
 *       found in the title counts in full if it is a maker's code (DSC-W150), and 0.7 if it is a name (Z5 Lite).</li>
 *   <li>If no product has the listing's maker, products of a shorter name of it ("Canon" for "Canon Camcorders") are
 *       compared instead, for a suggestion only.</li>
 *   <li>Auto-match only when the score reaches the auto threshold, the model matches, no identity
 *       attribute is missing on either side, and no other candidate is within {@link #AMBIGUITY_MARGIN}.</li>
 *   <li>Otherwise the best candidate is suggested for manual review, or, below the review
 *       threshold, the listing stays unmatched. Products are never created automatically.</li>
 * </ol>
 */
public final class ProductMatcher {

    public static final String RULE_VERSION = "rules-v4";
    static final double BRAND_WEIGHT = 0.30;
    static final double MODEL_WEIGHT = 0.35;
    static final double ATTRIBUTE_WEIGHT = 0.20;
    static final double TITLE_WEIGHT = 0.15;
    static final double MODEL_IN_TITLE_CREDIT = 0.7;
    static final double AMBIGUITY_MARGIN = 0.05;

    public enum Outcome { AUTO_MATCH, REVIEW, NO_CANDIDATE }

    /**
     * The incoming listing, already normalized. model is compact (see ProductNormalizer.compactModel) or null; brandKey
     * and shorterBrandKeys come from the methods of the same names.
     */
    public record ListingIdentity(String brandKey, List<String> shorterBrandKeys, String model, List<String> titleTokens,
                                  Map<String, String> attributes) {
    }

    /** A canonical product as stored: display brand/model, normalized title, normalized attributes. */
    public record Candidate(long productId, String brand, String model, String normalizedTitle,
                            Map<String, String> attributes) {
    }

    public record Result(Outcome outcome, Long productId, BigDecimal score, List<String> reasons) {
    }

    private record Scored(Candidate candidate, double score, boolean modelExact, boolean modelFound,
                          Set<String> missing, Set<String> extra) {
    }

    private final double autoThreshold;
    private final double reviewThreshold;

    public ProductMatcher(double autoThreshold, double reviewThreshold) {
        if (!(reviewThreshold > 0 && reviewThreshold < autoThreshold && autoThreshold <= 1)) {
            throw new IllegalArgumentException("Require 0 < reviewThreshold < autoThreshold <= 1");
        }
        this.autoThreshold = autoThreshold;
        this.reviewThreshold = reviewThreshold;
    }

    public Result match(ListingIdentity listing, List<Candidate> candidates) {
        List<String> reasons = new ArrayList<>();
        List<Scored> scored = new ArrayList<>();
        List<Candidate> sameBrand = ofBrand(candidates, listing.brandKey());
        boolean brandShortened = false;
        for (String shorter : listing.shorterBrandKeys()) {
            if (sameBrand.isEmpty()) {
                sameBrand = ofBrand(candidates, shorter);
                brandShortened = true;
            }
        }
        for (Candidate c : sameBrand) {
            List<String> conflicts = conflicts(listing.attributes(), c.attributes());
            if (!conflicts.isEmpty()) {
                reasons.add("product " + c.productId() + " excluded: " + String.join(", ", conflicts));
                continue;
            }
            scored.add(score(listing, c));
        }
        if (scored.isEmpty()) {
            reasons.add(0, "no compatible product for brand '" + listing.brandKey() + "'");
            return new Result(Outcome.NO_CANDIDATE, null, null, reasons);
        }
        scored.sort(Comparator.comparingDouble(Scored::score).reversed()
                .thenComparingLong(s -> s.candidate().productId()));
        Scored best = scored.get(0);
        BigDecimal score = BigDecimal.valueOf(best.score()).setScale(4, RoundingMode.HALF_UP);
        reasons.add(0, "best: product " + best.candidate().productId() + " score " + score.toPlainString());

        if (best.score() < reviewThreshold) {
            reasons.add("score below review threshold " + reviewThreshold);
            return new Result(Outcome.NO_CANDIDATE, null, score, reasons);
        }
        List<String> blockers = new ArrayList<>();
        if (brandShortened) {
            blockers.add("maker is only similar to '" + best.candidate().brand() + "'");
        }
        if (best.score() < autoThreshold) {
            blockers.add("score below auto threshold " + autoThreshold);
        }
        if (!best.modelFound()) {
            blockers.add("model not found in listing");
        }
        if (!best.missing().isEmpty()) {
            blockers.add("listing does not state " + String.join(", ", best.missing()));
        }
        if (!best.extra().isEmpty()) {
            blockers.add("product does not define " + String.join(", ", best.extra()));
        }
        if (scored.size() > 1 && best.score() - scored.get(1).score() < AMBIGUITY_MARGIN) {
            blockers.add("ambiguous with product " + scored.get(1).candidate().productId());
        }
        if (blockers.isEmpty()) {
            reasons.add(best.modelExact() ? "brand, model and all identity attributes agree"
                    : "brand, model (from title) and all identity attributes agree");
            return new Result(Outcome.AUTO_MATCH, best.candidate().productId(), score, reasons);
        }
        reasons.addAll(blockers);
        return new Result(Outcome.REVIEW, best.candidate().productId(), score, reasons);
    }

    private static List<Candidate> ofBrand(List<Candidate> candidates, String brandKey) {
        return candidates.stream().filter(c -> ProductNormalizer.brandKey(c.brand()).equals(brandKey)).toList();
    }

    /** Keys present on both sides with different values. Used by matching and by reviewer approval. */
    public static List<String> conflicts(Map<String, String> listing, Map<String, String> product) {
        List<String> out = new ArrayList<>();
        product.forEach((key, value) -> {
            String other = listing.get(key);
            if (other != null && !other.equals(value)) {
                out.add(key + " " + other + " vs " + value);
            }
        });
        return out;
    }

    private static Scored score(ListingIdentity listing, Candidate c) {
        String productModel = ProductNormalizer.compactModel(c.model());
        boolean modelExact = listing.model() != null && listing.model().equals(productModel);
        int modelAt = modelExact ? -1 : indexOfModel(listing.titleTokens(), productModel);
        boolean modelInTitle = modelAt >= 0;
        boolean codeInTitle = modelInTitle && isModelCode(c.model())
                && !namesAnotherProduct(listing.titleTokens().subList(0, modelAt));
        double modelScore = modelExact || codeInTitle ? 1.0 : modelInTitle ? MODEL_IN_TITLE_CREDIT : 0.0;

        Set<String> missing = new HashSet<>(c.attributes().keySet());
        missing.removeAll(listing.attributes().keySet());
        Set<String> extra = new HashSet<>(listing.attributes().keySet());
        extra.removeAll(c.attributes().keySet());
        double attributeScore = c.attributes().isEmpty() ? 1.0
                : (double) (c.attributes().size() - missing.size()) / c.attributes().size();

        double titleScore = jaccard(new HashSet<>(listing.titleTokens()),
                new HashSet<>(ProductNormalizer.titleTokens(c.normalizedTitle())));
        double total = BRAND_WEIGHT + MODEL_WEIGHT * modelScore + ATTRIBUTE_WEIGHT * attributeScore
                + TITLE_WEIGHT * titleScore;
        return new Scored(c, total, modelExact, modelExact || modelInTitle, missing, extra);
    }

    static double jaccard(Set<String> a, Set<String> b) {
        if (a.isEmpty() && b.isEmpty()) {
            return 0;
        }
        Set<String> intersection = new HashSet<>(a);
        intersection.retainAll(b);
        Set<String> union = new HashSet<>(a);
        union.addAll(b);
        return (double) intersection.size() / union.size();
    }

    /**
     * Where the model starts in the title, or -1. Whole words that together spell the model count, because sellers
     * split codes differently: "PS-LX350H" is PSLX350H. A part of a word never counts.
     */
    static int indexOfModel(List<String> tokens, String compactModel) {
        for (int from = 0; from < tokens.size() && !compactModel.isEmpty(); from++) {
            StringBuilder words = new StringBuilder();
            for (int i = from; i < tokens.size() && words.length() < compactModel.length(); i++) {
                words.append(tokens.get(i));
                if (compactModel.contentEquals(words)) {
                    return from;
                }
            }
        }
        return -1;
    }

    /**
     * A maker's code such as DSC-W150, which stands for one product. A name such as "Z5 Lite" or "iPhone 15" does not:
     * another word behind it ("iPhone 15 Pro") makes it a different product.
     */
    static boolean isModelCode(String model) {
        String compact = ProductNormalizer.compactModel(model);
        return !model.trim().contains(" ") && compact.length() >= 6
                && compact.chars().filter(Character::isDigit).count() >= 3
                && compact.chars().anyMatch(Character::isLetter);
    }

    /** "Leather case for DSC-W150" is not the camera. */
    private static boolean namesAnotherProduct(List<String> wordsBeforeModel) {
        return wordsBeforeModel.contains("for") || wordsBeforeModel.contains("fits")
                || wordsBeforeModel.contains("compatible");
    }
}
