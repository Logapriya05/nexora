package com.nexora.catalog.service;

import com.nexora.catalog.api.CatalogDtos.UnitPriceDto;
import com.nexora.normalization.ProductNormalizer;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/** Identity attributes as people read them: "256 GB, black", "5 kg", and the price of one kg, litre or piece. */
public final class PackSize {

    private static final BigDecimal THOUSAND = BigDecimal.valueOf(1000);

    private PackSize() {
    }

    /** Empty when the product has no size or colour. */
    public static String describe(Map<String, String> attributes) {
        List<String> parts = new ArrayList<>();
        String storage = attributes.get(ProductNormalizer.STORAGE_GB);
        if (storage != null) {
            int gb = Integer.parseInt(storage);
            parts.add(gb % 1024 == 0 ? gb / 1024 + " TB" : gb + " GB");
        }
        amount(attributes, ProductNormalizer.NET_WEIGHT_G, " g", " kg", parts);
        amount(attributes, ProductNormalizer.VOLUME_ML, " ml", " L", parts);
        String pieces = attributes.get(ProductNormalizer.PACK_COUNT);
        if (pieces != null) {
            parts.add(pieces + " pieces");
        }
        String generation = attributes.get(ProductNormalizer.GENERATION);
        if (generation != null) {
            parts.add("generation " + generation);
        }
        String color = attributes.get(ProductNormalizer.COLOR);
        if (color != null) {
            parts.add(color);
        }
        return String.join(", ", parts);
    }

    private static void amount(Map<String, String> attributes, String key, String small, String large, List<String> parts) {
        String value = attributes.get(key);
        if (value != null) {
            BigDecimal n = new BigDecimal(value);
            parts.add(n.compareTo(THOUSAND) < 0 ? value + small
                    : n.divide(THOUSAND).stripTrailingZeros().toPlainString() + large);
        }
    }

    /** Null when the product is not sold by weight, volume or count, or when more than one of them is known. */
    public static UnitPriceDto unitPrice(BigDecimal price, Map<String, String> attributes) {
        String grams = attributes.get(ProductNormalizer.NET_WEIGHT_G);
        String millilitres = attributes.get(ProductNormalizer.VOLUME_ML);
        String pieces = attributes.get(ProductNormalizer.PACK_COUNT);
        if (pieces != null) {
            return grams != null || millilitres != null ? null : per(price, pieces, BigDecimal.ONE, "piece");
        }
        if (grams != null) {
            return millilitres != null ? null : per(price, grams, THOUSAND, "kg");
        }
        return millilitres == null ? null : per(price, millilitres, THOUSAND, "litre");
    }

    private static UnitPriceDto per(BigDecimal price, String amount, BigDecimal unit, String name) {
        return new UnitPriceDto(price.multiply(unit).divide(new BigDecimal(amount), 2, RoundingMode.HALF_UP), name);
    }
}
