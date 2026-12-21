package com.nexora.pricing.service;

/** How much to trust that a listing's last observed price is still the price today. */
public enum Freshness {
    FRESH,
    AGING,
    /** Too old to present as current; shown with a warning. */
    STALE
}
