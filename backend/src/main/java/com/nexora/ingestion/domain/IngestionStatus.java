package com.nexora.ingestion.domain;

public enum IngestionStatus {
    PENDING,
    RUNNING,
    /** Every record was applied or was an exact duplicate. */
    COMPLETED,
    /** Some records failed; the others were committed. */
    PARTIALLY_FAILED,
    /** The file was unreadable, or every record failed. */
    FAILED
}
