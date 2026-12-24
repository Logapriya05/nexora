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
import java.util.TreeSet;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/**
 * Conservative, explainable matching of one listing against candidate canonical products.
 *
 * <p>Rules (version {@value #RULE_VERSION}):
 * <ol>
 *   <li>A barcode that belongs to a product decides, whatever the title leaves out. If maker or attributes contradict it,
 *       a reviewer decides. A listing with a barcode is never linked by its text to a product with only other ones.</li>
 *   <li>A candidate whose identity attribute differs from the listing's (256 GB vs 128 GB,
 *       5 kg vs 1 kg) is excluded outright. Similar names never override a variant difference.</li>
 *   <li>Score = 0.30 brand + 0.35 model + 0.20 attribute agreement + 0.15 title similarity. A model that is only
 *       found in the title counts in full if it is a maker's code (DSC-W150). A name (Z5
 *       Lite) counts in full if both titles use the same words and state more than a colour. Otherwise it counts 0.7
 *       and the listing goes to review.</li>
 *   <li>If no product has the listing's maker, products of a shorter name of it ("Canon" for "Canon Camcorders") are
 *       compared instead, for a suggestion only.</li>
 *   <li>Auto-match only when the score reaches the auto threshold, the model matches, no identity
 *       attribute is missing on either side, and no other candidate is within {@link #AMBIGUITY_MARGIN}.</li>
 *   <li>Otherwise the best candidate is suggested for manual review, or, below the review
 *       threshold, the listing stays unmatched. Products are never created automatically.</li>
 * </ol>
 */
public final class ProductMatcher {

    public static final String RULE_VERSION = "rules-v6";
    static final double BRAND_WEIGHT = 0.30;
    static final double MODEL_WEIGHT = 0.35;
    static final double ATTRIBUTE_WEIGHT = 0.20;
    static final double TITLE_WEIGHT = 0.15;
    static final double MODEL_IN_TITLE_CREDIT = 0.7;
    static final double AMBIGUITY_MARGIN = 0.05;

    private static final Pattern SIZE = Pattern.compile("\\d+(\\.\\d+)?(gb|tb|kg|g|ml|l|ltr)");

    public enum Outcome { AUTO_MATCH, REVIEW, NO_CANDIDATE }

    /**
     * The incoming listing, already normalized. model is compact (see ProductNormalizer.compactModel) or null; barcode is a
     * GTIN or null; brandKey and shorterBrandKeys come from the methods of the same names.
     */
    public record ListingIdentity(String brandKey, List<String> shorterBrandKeys, String model, String barcode,
                                  List<String> titleTokens, Map<String, String> attributes) {
    }

    /** A canonical product: display brand and model, attributes, and the comparable forms, built once for all listings. */
    public record Candidate(long productId, String brand, String model, Map<String, String> attributes, String brandKey,
                            String compactModel, List<String> brandTokens, List<String> titleTokens, Set<String> barcodes) {

        public Candidate(long productId, String brand, String model, String normalizedTitle, Map<String, String> attributes,
                         Set<String> barcodes) {
            this(productId, brand, model, attributes, ProductNormalizer.brandKey(brand), ProductNormalizer.compactModel(model),
                    ProductNormalizer.titleTokens(brand), ProductNormalizer.titleTokens(normalizedTitle), barcodes);
        }

        public Candidate(long productId, String brand, String model, String normalizedTitle, Map<String, String> attributes) {
            this(productId, brand, model, normalizedTitle, attributes, Set.of());
        }
    }

    public record Result(Outcome outcome, Long productId, BigDecimal score, List<String> reasons) {
    }

    private record Scored(Candidate candidate, double score, boolean modelExact, boolean modelFound,
                          List<String> nameDoubts, Set<String> missing, Set<String> extra) {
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
        for (Candidate c : candidates) {
            if (listing.barcode() != null && c.barcodes().contains(listing.barcode())) {
                return matchByBarcode(listing, c);
            }
        }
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
        if (listing.barcode() != null && !best.candidate().barcodes().isEmpty()) {
            blockers.add("product has another barcode than " + listing.barcode());
        }
        if (best.score() < autoThreshold) {
            blockers.add("score below auto threshold " + autoThreshold);
        }
        if (!best.modelFound()) {
            blockers.add("model not found in listing");
        }
        blockers.addAll(best.nameDoubts());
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

    /**
     * A name in the title ("Whole Milk") is weak evidence. Any other word can make it another product ("Lactose Free Whole
     * Milk"), and without a size nobody can tell the small pack from the large one.
     */
    private static List<String> doubtsAboutName(ListingIdentity listing, Candidate c) {
        List<String> doubts = new ArrayList<>();
        Set<String> ofListing = describingWords(listing.titleTokens());
        Set<String> ofProduct = describingWords(c.titleTokens());
        ofProduct.addAll(c.brandTokens());
        Set<String> onlyListing = new TreeSet<>(ofListing);
        onlyListing.removeAll(ofProduct);
        ofListing.addAll(c.brandTokens());
        Set<String> onlyProduct = new TreeSet<>(ofProduct);
        onlyProduct.removeAll(ofListing);
        if (!onlyListing.isEmpty()) {
            doubts.add("only the listing says " + String.join(" ", onlyListing));
        }
        if (!onlyProduct.isEmpty()) {
            doubts.add("only the product says " + String.join(" ", onlyProduct));
        }
        if (!statesMoreThanColour(listing.attributes()) || !statesMoreThanColour(c.attributes())) {
            doubts.add("a size is not stated on both sides");
        }
        return doubts;
    }

    /** "Chunk White Albacore Tuna" states a colour, but not which tin it is. */
    private static boolean statesMoreThanColour(Map<String, String> attributes) {
        return attributes.keySet().stream().anyMatch(key -> !key.equals(ProductNormalizer.COLOR));
    }

    /** Without sizes such as 500g: they are compared as attributes, where 0.5 kg is the same. */
    private static Set<String> describingWords(List<String> tokens) {
        return tokens.stream().filter(t -> !SIZE.matcher(t).matches()).collect(Collectors.toCollection(HashSet::new));
    }

    private static Result matchByBarcode(ListingIdentity listing, Candidate c) {
        List<String> doubts = conflicts(listing.attributes(), c.attributes());
        if (!listing.brandKey().equals(c.brandKey()) && !listing.shorterBrandKeys().contains(c.brandKey())
                && !ProductNormalizer.shorterBrandKeys(c.brand()).contains(listing.brandKey())) {
            doubts.add("maker is not '" + c.brand() + "'");
        }
        List<String> reasons = new ArrayList<>();
        reasons.add("barcode " + listing.barcode() + " belongs to product " + c.productId());
        reasons.addAll(doubts);
        return new Result(doubts.isEmpty() ? Outcome.AUTO_MATCH : Outcome.REVIEW, c.productId(),
                doubts.isEmpty() ? BigDecimal.ONE.setScale(4) : null, reasons);
    }

    private static List<Candidate> ofBrand(List<Candidate> candidates, String brandKey) {
        return candidates.stream().filter(c -> c.brandKey().equals(brandKey)).toList();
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
        String productModel = c.compactModel();
        boolean modelExact = listing.model() != null && listing.model().equals(productModel);
        int modelAt = modelExact ? -1 : indexOfModel(listing.titleTokens(), productModel);
        boolean modelInTitle = modelAt >= 0;
        boolean codeInTitle = modelInTitle && isModelCode(c.model())
                && !namesAnotherProduct(listing.titleTokens().subList(0, modelAt));
        List<String> nameDoubts = modelInTitle && !codeInTitle ? doubtsAboutName(listing, c) : List.of();
        double modelScore = modelExact || modelInTitle && nameDoubts.isEmpty() ? 1.0 : modelInTitle ? MODEL_IN_TITLE_CREDIT : 0.0;

        Set<String> missing = new HashSet<>(c.attributes().keySet());
        missing.removeAll(listing.attributes().keySet());
        Set<String> extra = new HashSet<>(listing.attributes().keySet());
        extra.removeAll(c.attributes().keySet());
        double attributeScore = c.attributes().isEmpty() ? 1.0
                : (double) (c.attributes().size() - missing.size()) / c.attributes().size();

        double titleScore = jaccard(new HashSet<>(listing.titleTokens()),
                new HashSet<>(c.titleTokens()));
        double total = BRAND_WEIGHT + MODEL_WEIGHT * modelScore + ATTRIBUTE_WEIGHT * attributeScore
                + TITLE_WEIGHT * titleScore;
        return new Scored(c, total, modelExact, modelExact || modelInTitle, nameDoubts, missing, extra);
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
