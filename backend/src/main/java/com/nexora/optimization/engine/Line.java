package com.nexora.optimization.engine;

import java.math.BigDecimal;

/** A demand assigned to an offer. Amounts are exact: scale-2 prices times an integer quantity. */
public record Line(Demand demand, Offer offer) {

    public BigDecimal subtotal() {
        return offer.unitPrice().multiply(BigDecimal.valueOf(demand.quantity()));
    }

    public BigDecimal shipping() {
        return offer.unitShipping().multiply(BigDecimal.valueOf(demand.quantity()));
    }
}
