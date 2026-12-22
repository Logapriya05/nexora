package com.nexora.catalog.service;

public enum ProductSort {
    /** Brand, then model. */
    NAME,
    /** Lowest in-stock price; products without one come last in both directions. */
    PRICE_ASC,
    PRICE_DESC
}
