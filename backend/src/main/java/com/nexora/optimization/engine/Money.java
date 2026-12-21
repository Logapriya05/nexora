package com.nexora.optimization.engine;

import java.math.BigDecimal;
import java.math.RoundingMode;

/** Formatting helper for explanations. Amounts are always INR with two decimals. */
public final class Money {

    private Money() {
    }

    public static String format(BigDecimal amount) {
        return "INR " + amount.setScale(2, RoundingMode.UNNECESSARY).toPlainString();
    }
}
