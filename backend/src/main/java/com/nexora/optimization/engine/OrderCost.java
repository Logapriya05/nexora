package com.nexora.optimization.engine;

import java.math.BigDecimal;
import java.util.List;

/**
 * The effective cost of buying some lines from one store:
 * total = itemSubtotal + itemShipping + deliveryFee + orderFee - discount.
 */
public record OrderCost(long storeId, String storeName, List<Line> lines, BigDecimal itemSubtotal,
                        BigDecimal itemShipping, BigDecimal deliveryFee, BigDecimal orderFee, BigDecimal discount,
                        String couponCode, BigDecimal total, boolean meetsMinimum, List<String> notes) {

    public OrderCost {
        lines = List.copyOf(lines);
        notes = List.copyOf(notes);
    }
}
