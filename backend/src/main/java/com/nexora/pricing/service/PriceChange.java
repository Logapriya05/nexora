package com.nexora.pricing.service;

import java.math.BigDecimal;
import java.math.RoundingMode;

/**
 * Difference between two prices. BigDecimal throughout; the percentage is rounded once,
 * HALF_UP to 2 decimals, at the end. percent is null when the starting price is zero.
 */
public record PriceChange(BigDecimal from, BigDecimal to, BigDecimal amount, BigDecimal percent) {

    public enum Direction { UP, DOWN, UNCHANGED }

    public static PriceChange between(BigDecimal from, BigDecimal to) {
        BigDecimal amount = to.subtract(from).setScale(2, RoundingMode.UNNECESSARY);
        BigDecimal percent = from.signum() == 0 ? null
                : amount.multiply(BigDecimal.valueOf(100)).divide(from, 2, RoundingMode.HALF_UP);
        return new PriceChange(from, to, amount, percent);
    }

    public Direction direction() {
        return switch (amount.signum()) {
            case 1 -> Direction.UP;
            case -1 -> Direction.DOWN;
            default -> Direction.UNCHANGED;
        };
    }
}
