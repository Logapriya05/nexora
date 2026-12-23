package com.nexora.matching.service;

import com.nexora.matching.service.ProductMatcher.Candidate;
import com.nexora.normalization.ProductNormalizer;
import com.nexora.normalization.ProductNormalizer.AttributeExtraction;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Real product names of two electronics shops, with the pairs that are the same product (see README.md next to the
 * files). Abt plays the NEXORA catalog and Buy plays the incoming seller listings.
 */
final class AbtBuy {

    /** A seller's row: only what the shop wrote. Its model has to be found in the title. */
    record Row(String id, String title, String brand) {
    }

    /** Abt writes "Sony Turntable - PSLX350H": the model is behind the last dash. */
    private static final Pattern MODEL = Pattern.compile("^(.*\\S)\\s+-\\s+(\\S.*)$");

    final Map<Long, Candidate> catalog = new HashMap<>();
    final List<Row> listings = new ArrayList<>();
    /** Listing id to the ids of the products it really is. */
    final Map<String, Set<Long>> truth = new HashMap<>();
    /** Catalog names without a model or a known brand; NEXORA cannot store a product without them. */
    int unusableProducts;

    static AbtBuy load() {
        AbtBuy data = new AbtBuy();
        Set<String> brands = new HashSet<>();
        for (Map<String, String> r : read("buy.csv")) {
            data.listings.add(new Row(r.get("id"), r.get("name"), r.get("manufacturer")));
            brands.add(ProductNormalizer.brandKey(r.get("manufacturer")));
        }
        for (Map<String, String> r : read("abt.csv")) {
            Matcher m = MODEL.matcher(r.get("name"));
            String brand = m.matches() ? leadingBrand(m.group(1), brands) : null;
            if (brand == null) {
                data.unusableProducts++;
                continue;
            }
            AttributeExtraction extraction = ProductNormalizer.extractAttributes(r.get("name"), brand, null, null, null);
            long id = Long.parseLong(r.get("id"));
            data.catalog.put(id, new Candidate(id, brand, m.group(2), ProductNormalizer.normalizeText(r.get("name")),
                    extraction.attributes()));
        }
        for (Map<String, String> r : read("pairs.csv")) {
            data.truth.computeIfAbsent(r.get("buy_id"), k -> new HashSet<>()).add(Long.parseLong(r.get("abt_id")));
        }
        return data;
    }

    /** Abt has no brand column. The longest maker's name the text starts with, or its first word if none is known. */
    private static String leadingBrand(String name, Set<String> brands) {
        List<String> words = List.of(ProductNormalizer.normalizeText(name).split(" "));
        for (int n = Math.min(4, words.size()); n > 0; n--) {
            String start = String.join(" ", words.subList(0, n));
            if (!start.isEmpty() && brands.contains(ProductNormalizer.brandKey(start))) {
                return start;
            }
        }
        return words.get(0).isEmpty() ? null : words.get(0);
    }

    private static List<Map<String, String>> read(String file) {
        try (InputStream in = AbtBuy.class.getResourceAsStream("/matching/abt-buy/" + file)) {
            List<List<String>> rows = parse(new String(in.readAllBytes(), StandardCharsets.UTF_8));
            List<String> header = rows.get(0);
            List<Map<String, String>> out = new ArrayList<>();
            for (List<String> row : rows.subList(1, rows.size())) {
                Map<String, String> fields = new HashMap<>();
                for (int i = 0; i < header.size(); i++) {
                    fields.put(header.get(i), row.get(i));
                }
                out.add(fields);
            }
            return out;
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /** RFC 4180: quoted fields, doubled quotes, line breaks inside quotes. */
    private static List<List<String>> parse(String text) {
        List<List<String>> rows = new ArrayList<>();
        List<String> row = new ArrayList<>();
        StringBuilder field = new StringBuilder();
        boolean quoted = false;
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (quoted) {
                if (c != '"') {
                    field.append(c);
                } else if (i + 1 < text.length() && text.charAt(i + 1) == '"') {
                    field.append(c);
                    i++;
                } else {
                    quoted = false;
                }
            } else if (c == '"') {
                quoted = true;
            } else if (c == ',' || c == '\n') {
                row.add(field.toString());
                field.setLength(0);
                if (c == '\n') {
                    rows.add(row);
                    row = new ArrayList<>();
                }
            } else if (c != '\r') {
                field.append(c);
            }
        }
        if (!field.isEmpty() || !row.isEmpty()) {
            row.add(field.toString());
            rows.add(row);
        }
        return rows;
    }
}
