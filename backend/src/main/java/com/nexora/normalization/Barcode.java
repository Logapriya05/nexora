package com.nexora.normalization;

import java.util.regex.Pattern;

/**
 * The number below a barcode (GTIN: EAN-8, UPC-A, EAN-13, GTIN-14), stored with 14 digits so that every length of the
 * same number is equal.
 */
public final class Barcode {

    /** gtin is null if the number is valid but says nothing about the product; valid is false for a mistyped number. */
    public record Parsed(boolean valid, String gtin) {
    }

    private static final Pattern GTIN = Pattern.compile("\\d{8}|\\d{12,14}");
    /** 02, 04 and 2 are for numbers a shop gives itself, for example for weighed cheese. Another shop uses the same ones. */
    private static final Pattern GIVEN_BY_SHOP = Pattern.compile("0(0[24]|2)\\d+|000000[02]\\d{7}|9\\d{13}");

    private Barcode() {
    }

    /** Spaces and hyphens are allowed. The last digit must fit the others, which finds every single wrong digit. */
    public static Parsed parse(String raw) {
        String digits = raw.replaceAll("[\\s-]", "");
        if (!GTIN.matcher(digits).matches()) {
            return new Parsed(false, null);
        }
        String gtin = "0".repeat(14 - digits.length()) + digits;
        int sum = 0;
        for (int i = 0; i < 14; i++) {
            sum += (gtin.charAt(i) - '0') * (i % 2 == 0 ? 3 : 1);
        }
        if (sum % 10 != 0 || gtin.chars().allMatch(c -> c == '0')) {
            return new Parsed(false, null);
        }
        return new Parsed(true, GIVEN_BY_SHOP.matcher(gtin).matches() ? null : gtin);
    }
}
