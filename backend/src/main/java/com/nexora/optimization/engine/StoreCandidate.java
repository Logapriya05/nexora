package com.nexora.optimization.engine;

import java.math.BigDecimal;
import java.util.List;

/** How one store fares as a single-store plan, so the UI can show why a store lost. */
public record StoreCandidate(long storeId, String storeName, Status status, BigDecimal total,
                             List<String> missingProducts) {

    public enum Status { FEASIBLE, MISSING_ITEMS, BELOW_MINIMUM }

    public StoreCandidate {
        missingProducts = List.copyOf(missingProducts);
    }
}
