package com.nexora.ingestion.domain;

public enum IngestionStatus {
    PENDING,
    RUNNING,
    /** Every record was applied or was an exact duplicate. */
    COMPLETED,
    /** Some records failed; the others were committed. */
    PARTIALLY_FAILED,
    /** The file was unreadable, or every record failed. */
    FAILED,
    /** Taken out of the queue by an administrator before it started. */
    CANCELLED;

    /** A finished job never changes again; running it once more makes a new job. */
    boolean canBecome(IngestionStatus next) {
        return switch (this) {
            case PENDING -> next == RUNNING || next == CANCELLED;
            case RUNNING -> next == COMPLETED || next == PARTIALLY_FAILED || next == FAILED;
            case COMPLETED, PARTIALLY_FAILED, FAILED, CANCELLED -> false;
        };
    }
}
