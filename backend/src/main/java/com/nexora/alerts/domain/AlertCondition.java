package com.nexora.alerts.domain;

public enum AlertCondition {
    /** Best price at or below an amount. */
    PRICE_BELOW,
    /** Best price at least this many percent below the best price when the alert was created. */
    PERCENT_DROP
}
