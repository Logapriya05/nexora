package com.nexora.normalization;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.text.Normalizer;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Turns seller text into comparable values: brand, model, title tokens and the
 * identity-defining attributes (storage, colour, net weight, volume, pack count, form factor,
 * length, generation).
 * Pure functions with no Spring or database dependency, so they are unit-tested directly.
 * Ingestion uses this for incoming rows; matching uses the same rules on canonical products.
 */
public final class ProductNormalizer {

    public static final String STORAGE_GB = "storage_gb";
    public static final String COLOR = "color";
    public static final String NET_WEIGHT_G = "net_weight_g";
    public static final String VOLUME_ML = "volume_ml";
    public static final String PACK_COUNT = "pack_count";
    public static final String FORM_FACTOR = "form_factor";
    /** Screens, pans, knives: one length, whatever unit the seller uses. */
    public static final String LENGTH_MM = "length_mm";
    public static final String GENERATION = "generation";

    /** Known spellings of the same brand. Keys and values are already normalized text. */
    private static final Map<String, String> BRAND_ALIASES = Map.of("auralis audio", "auralis");

    /** Words behind a maker's name that do not make it another maker. The same list is in V20__brand_key.sql. */
    private static final Set<String> COMPANY_WORDS = Set.of("inc", "incorporated", "corp", "corporation", "co", "company",
            "ltd", "limited", "llc", "llp", "plc", "gmbh", "pvt", "private", "electronics", "electronic", "systems",
            "technologies", "technology", "industries");

    private static final Map<String, String> COLOR_ALIASES = Map.ofEntries(
            Map.entry("black", "black"), Map.entry("white", "white"), Map.entry("blue", "blue"),
            Map.entry("red", "red"), Map.entry("green", "green"), Map.entry("silver", "silver"),
            Map.entry("grey", "grey"), Map.entry("gray", "grey"), Map.entry("gold", "gold"),
            Map.entry("pink", "pink"), Map.entry("purple", "purple"), Map.entry("yellow", "yellow"));

    // "8GB RAM" describes memory, not storage, so it is ignored.
    private static final Pattern STORAGE = Pattern.compile("\\b(\\d{1,4})\\s?(gb|tb)\\b(?!\\s?ram)");
    private static final Pattern WEIGHT = Pattern.compile("\\b(\\d+(?:\\.\\d+)?)\\s?(kg|kgs|g|gm|gms|grams?)\\b");
    private static final Pattern VOLUME = Pattern.compile("\\b(\\d+(?:\\.\\d+)?)\\s?(ml|l|ltr|litres?|liters?)\\b");
    private static final Pattern PACK = Pattern.compile("\\bpack of (\\d{1,3})\\b|\\b(\\d{1,3})\\s?(?:pack|pcs|pieces)\\b");
    private static final Pattern IN_EAR = Pattern.compile("\\b(in ear|earbuds?|tws)\\b");
    private static final Pattern OVER_EAR = Pattern.compile("\\b(over ear|on ear)\\b");
    private static final Pattern LENGTH = Pattern.compile("\\b(\\d+(?:\\.\\d+)?)\\s?(inch|inches|cm)\\b");
    // "USB 3.2 Gen 2" is a port, not a generation of the product.
    private static final Pattern GENERATION_NUMBER = Pattern.compile(
            "\\b(\\d{1,2})(?:st|nd|rd|th) gen(?:eration)?\\b|(?<!\\d\\.\\d )\\bgen(?:eration)?\\s?(\\d{1,2})\\b");
    private static final BigDecimal MM_PER_INCH = new BigDecimal("25.4");
    private static final Pattern UNIT_GLUE = Pattern.compile("(\\d)\\s+(gb|tb|kg|g|ml|l|ltr)\\b");

    private ProductNormalizer() {
    }

    /** Unicode-normalized, lower case, punctuation replaced by spaces, single-spaced. Decimal points survive. */
    public static String normalizeText(String value) {
        if (value == null) {
            return "";
        }
        String s = Normalizer.normalize(value, Normalizer.Form.NFKC).toLowerCase(Locale.ROOT);
        s = s.replaceAll("[^\\p{L}\\p{N}.]+", " ");
        s = s.replaceAll("(?<!\\d)\\.|\\.(?!\\d)", " ");
        return s.replaceAll("\\s+", " ").trim();
    }

    /** Collapses whitespace and strips control characters, keeping the seller's casing for display. */
    public static String cleanDisplayText(String value) {
        if (value == null) {
            return null;
        }
        String s = value.replaceAll("\\p{Cntrl}", " ").replaceAll("\\s+", " ").trim();
        return s.isEmpty() ? null : s;
    }

    /** The same for every spelling of a maker: "LG Electronics Inc." and "LG" are "lg", "Tom Tom" is "tomtom". */
    public static String brandKey(String brand) {
        return String.join("", brandWords(brand));
    }

    /**
     * Keys of the shorter names a longer one starts with: "Canon Camcorders" may be a line of "Canon". It may also be
     * another maker, so this is good enough for a suggestion and never for an automatic match.
     */
    public static List<String> shorterBrandKeys(String brand) {
        List<String> words = brandWords(brand);
        List<String> keys = new ArrayList<>();
        for (int n = words.size() - 1; n > 0; n--) {
            String key = String.join("", words.subList(0, n));
            if (key.length() > 1) {
                keys.add(key);
            }
        }
        return keys;
    }

    private static List<String> brandWords(String brand) {
        String s = normalizeText(brand).replace('.', ' ');
        List<String> words = Arrays.asList(BRAND_ALIASES.getOrDefault(s, s).split(" "));
        int end = words.size();
        while (end > 1 && COMPANY_WORDS.contains(words.get(end - 1))) {
            end--;
        }
        return words.subList(0, end);
    }

    /** Model codes compare without spaces or punctuation: "Z5-Lite", "z5 lite" and "Z5LITE" are equal. */
    public static String compactModel(String model) {
        return normalizeText(model).replace(" ", "");
    }

    /** Ordered title tokens with numbers glued to their unit ("128 GB" becomes "128gb"). */
    public static List<String> titleTokens(String title) {
        String s = UNIT_GLUE.matcher(normalizeText(title)).replaceAll("$1$2");
        return s.isEmpty() ? List.of() : Arrays.asList(s.split(" "));
    }

    /**
     * Identity attributes found in a title, plus explicit values from source columns.
     * An explicit column wins, but if the title states a different value for the same key,
     * that is reported as a conflict instead of guessing which one is right.
     *
     * @param brand used to stop brand words ("Harvest Gold") being read as a colour
     */
    public static AttributeExtraction extractAttributes(String title, String brand,
                                                        String storageColumn, String colorColumn,
                                                        String sizeColumn) {
        String text = " " + normalizeText(title) + " ";
        String brandText = normalizeText(brand);
        if (!brandText.isEmpty()) {
            text = text.replace(" " + brandText + " ", " ");
        }
        Map<String, Set<String>> fromTitle = new TreeMap<>();
        collectStorage(text, fromTitle);
        collectWeight(text, fromTitle);
        collectVolume(text, fromTitle);
        collectPack(text, fromTitle);
        collectColor(text, fromTitle);
        collectFormFactor(text, fromTitle);
        collectLength(text, fromTitle);
        collectGeneration(text, fromTitle);

        Map<String, String> explicit = new TreeMap<>();
        List<String> problems = new ArrayList<>();
        if (hasText(storageColumn)) {
            String gb = parseStorageColumn(storageColumn);
            if (gb == null) {
                problems.add("storage '" + storageColumn + "' is not a size like 128GB or 1TB");
            } else {
                explicit.put(STORAGE_GB, gb);
            }
        }
        if (hasText(colorColumn)) {
            String c = normalizeText(colorColumn);
            explicit.put(COLOR, COLOR_ALIASES.getOrDefault(c, c));
        }
        if (hasText(sizeColumn)) {
            Map<String, Set<String>> size = new TreeMap<>();
            String sizeText = " " + normalizeText(sizeColumn) + " ";
            collectWeight(sizeText, size);
            collectVolume(sizeText, size);
            if (size.size() != 1 || size.values().iterator().next().size() != 1) {
                problems.add("size '" + sizeColumn + "' is not a single weight or volume like 5kg or 500ml");
            } else {
                Map.Entry<String, Set<String>> e = size.entrySet().iterator().next();
                explicit.put(e.getKey(), e.getValue().iterator().next());
            }
        }

        Map<String, String> result = new TreeMap<>();
        Set<String> keys = new LinkedHashSet<>(fromTitle.keySet());
        keys.addAll(explicit.keySet());
        for (String key : keys) {
            Set<String> titleValues = fromTitle.getOrDefault(key, Set.of());
            String column = explicit.get(key);
            if (column != null) {
                if (!titleValues.isEmpty() && !titleValues.contains(column)) {
                    problems.add(key + " column says " + column + " but the title says " + String.join("/", titleValues));
                } else {
                    result.put(key, column);
                }
            } else if (titleValues.size() == 1) {
                result.put(key, titleValues.iterator().next());
            } else {
                problems.add("title has more than one " + key + ": " + String.join("/", titleValues));
            }
        }
        return new AttributeExtraction(result, problems);
    }

    /** Attributes for a listing plus any contradictions that make them untrustworthy. */
    public record AttributeExtraction(Map<String, String> attributes, List<String> conflicts) {
    }

    private static void collectStorage(String text, Map<String, Set<String>> out) {
        Matcher m = STORAGE.matcher(text);
        while (m.find()) {
            long gb = Long.parseLong(m.group(1)) * ("tb".equals(m.group(2)) ? 1024 : 1);
            add(out, STORAGE_GB, Long.toString(gb));
        }
    }

    private static void collectWeight(String text, Map<String, Set<String>> out) {
        Matcher m = WEIGHT.matcher(text);
        while (m.find()) {
            BigDecimal amount = new BigDecimal(m.group(1));
            String unit = m.group(2);
            boolean kilo = unit.startsWith("kg");
            // A bare "5g" on a phone is the network generation, not five grams.
            if (!kilo && "g".equals(unit) && amount.compareTo(BigDecimal.TEN) < 0) {
                continue;
            }
            add(out, NET_WEIGHT_G, plain(kilo ? amount.movePointRight(3) : amount));
        }
    }

    private static void collectVolume(String text, Map<String, Set<String>> out) {
        Matcher m = VOLUME.matcher(text);
        while (m.find()) {
            BigDecimal amount = new BigDecimal(m.group(1));
            add(out, VOLUME_ML, plain("ml".equals(m.group(2)) ? amount : amount.movePointRight(3)));
        }
    }

    private static void collectPack(String text, Map<String, Set<String>> out) {
        Matcher m = PACK.matcher(text);
        while (m.find()) {
            String n = m.group(1) != null ? m.group(1) : m.group(2);
            int count = Integer.parseInt(n);
            if (count > 1) {
                add(out, PACK_COUNT, Integer.toString(count));
            }
        }
    }

    private static void collectColor(String text, Map<String, Set<String>> out) {
        for (String token : text.trim().split(" ")) {
            String color = COLOR_ALIASES.get(token);
            if (color != null) {
                add(out, COLOR, color);
            }
        }
    }

    /** Headphone shape: an in-ear and an over-ear model are different products. */
    private static void collectFormFactor(String text, Map<String, Set<String>> out) {
        if (IN_EAR.matcher(text).find()) {
            add(out, FORM_FACTOR, "in-ear");
        }
        if (OVER_EAR.matcher(text).find()) {
            add(out, FORM_FACTOR, "over-ear");
        }
    }

    /** Two lengths ("20 cm x 30 cm") do not identify one size, so they are left out instead of guessed. */
    private static void collectLength(String text, Map<String, Set<String>> out) {
        Set<String> found = new LinkedHashSet<>();
        Matcher m = LENGTH.matcher(text);
        while (m.find()) {
            BigDecimal perUnit = "cm".equals(m.group(2)) ? BigDecimal.TEN : MM_PER_INCH;
            found.add(new BigDecimal(m.group(1)).multiply(perUnit).setScale(0, RoundingMode.HALF_UP).toPlainString());
        }
        if (found.size() == 1) {
            add(out, LENGTH_MM, found.iterator().next());
        }
    }

    private static void collectGeneration(String text, Map<String, Set<String>> out) {
        Set<String> found = new LinkedHashSet<>();
        Matcher m = GENERATION_NUMBER.matcher(text);
        while (m.find()) {
            found.add(Integer.toString(Integer.parseInt(m.group(1) != null ? m.group(1) : m.group(2))));
        }
        if (found.size() == 1) {
            add(out, GENERATION, found.iterator().next());
        }
    }

    private static String parseStorageColumn(String value) {
        String s = normalizeText(value);
        if (s.matches("\\d{1,4}")) {
            return Long.toString(Long.parseLong(s));
        }
        Map<String, Set<String>> out = new TreeMap<>();
        collectStorage(" " + s + " ", out);
        Set<String> values = out.getOrDefault(STORAGE_GB, Set.of());
        return values.size() == 1 ? values.iterator().next() : null;
    }

    private static void add(Map<String, Set<String>> out, String key, String value) {
        out.computeIfAbsent(key, k -> new LinkedHashSet<>()).add(value);
    }

    private static String plain(BigDecimal value) {
        return value.stripTrailingZeros().toPlainString();
    }

    private static boolean hasText(String s) {
        return s != null && !s.isBlank();
    }
}
