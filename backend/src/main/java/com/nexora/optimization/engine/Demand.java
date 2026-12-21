package com.nexora.optimization.engine;

/** One shopping-list item: a canonical product and how many units are needed. */
public record Demand(long productId, String productName, int quantity) {

    public Demand {
        if (quantity <= 0) {
            throw new IllegalArgumentException("quantity must be positive");
        }
    }
}
