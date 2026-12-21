package com.nexora.optimization.engine;

public enum PlanType {
    /** Cheapest offer per item, chosen independently, then priced as real store orders. */
    BASELINE,
    /** Everything from one store. */
    SINGLE_STORE,
    /** Bounded exhaustive search over store assignments. */
    MULTI_STORE
}
