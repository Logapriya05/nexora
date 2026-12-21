package com.nexora.optimization.engine;

import java.util.List;

/**
 * Every plan that was evaluated, the recommendation and why. recommended is null when no plan is feasible.
 */
public record OptimizationOutcome(PlanType recommended, Plan baseline, Plan singleStore, Plan multiStore,
                                  List<StoreCandidate> storeCandidates, List<String> unavailableItems,
                                  List<String> summary, List<String> warnings, long combinationsEvaluated,
                                  int offersConsidered, int staleOffersExcluded) {

    public boolean feasible() {
        return recommended != null;
    }

    public Plan recommendedPlan() {
        if (recommended == null) {
            return null;
        }
        return switch (recommended) {
            case BASELINE -> baseline;
            case SINGLE_STORE -> singleStore;
            case MULTI_STORE -> multiStore;
        };
    }
}
