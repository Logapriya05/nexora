package com.nexora.optimization.engine;

import java.math.BigDecimal;
import java.math.RoundingMode;

/** Rupees as the page writes them, for the explanations: ₹1,812 or ₹1,08,050.50. */
public final class Money {

    private Money() {
    }

    public static String format(BigDecimal amount) {
        String[] parts = amount.setScale(2, RoundingMode.UNNECESSARY).toPlainString().split("\\.");
        String rupees = parts[0].replaceAll("(\\d)(?=(\\d\\d)*\\d{3}$)", "$1,");
        return "\u20b9" + rupees + (parts[1].equals("00") ? "" : "." + parts[1]);
    }
}
