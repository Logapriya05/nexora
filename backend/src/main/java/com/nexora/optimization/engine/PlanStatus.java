package com.nexora.optimization.engine;

public enum PlanStatus {
    FEASIBLE,
    INFEASIBLE,
    /** Not computed because the search space exceeded the configured bound. */
    SKIPPED
}
