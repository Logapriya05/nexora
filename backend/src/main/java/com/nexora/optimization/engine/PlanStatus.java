package com.nexora.optimization.engine;

public enum PlanStatus {
    FEASIBLE,
    INFEASIBLE,
    /** The search reached its step limit before it found a plan. One may exist. */
    SKIPPED
}
