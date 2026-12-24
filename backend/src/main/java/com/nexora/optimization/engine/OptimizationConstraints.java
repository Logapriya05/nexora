package com.nexora.optimization.engine;

/**
 * User constraints and the search bound. maxStores limits how many separate orders a plan may use;
 * maxCombinations is the most steps (offers tried for an item) the multi-store search may take.
 */
public record OptimizationConstraints(int maxStores, boolean excludeStale, long maxCombinations) {

    public OptimizationConstraints {
        if (maxStores < 1) {
            throw new IllegalArgumentException("maxStores must be at least 1");
        }
        if (maxCombinations < 1) {
            throw new IllegalArgumentException("maxCombinations must be at least 1");
        }
    }
}
