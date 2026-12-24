package com.nexora.optimization.engine;

public enum PlanType {
    /** Cheapest offer per item, chosen independently, then priced as real store orders. */
    BASELINE,
    /** Everything from one store. */
    SINGLE_STORE,
    /** The cheapest split over several stores. */
    MULTI_STORE
}
