package com.nexora.optimization.engine;

import java.math.BigDecimal;
import java.util.List;

/** One way to buy the whole list. total is null unless the plan is FEASIBLE. */
public record Plan(PlanType type, PlanStatus status, BigDecimal total, List<OrderCost> orders,
                   List<String> explanation) {

    public Plan {
        orders = List.copyOf(orders);
        explanation = List.copyOf(explanation);
    }

    public int storeCount() {
        return orders.size();
    }

    public boolean feasible() {
        return status == PlanStatus.FEASIBLE;
    }

    static Plan notFeasible(PlanType type, PlanStatus status, List<OrderCost> orders, List<String> explanation) {
        return new Plan(type, status, null, orders, explanation);
    }
}
