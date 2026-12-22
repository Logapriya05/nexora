package com.nexora.ingestion.domain;

public enum JobKind {
    /** Reads an uploaded file. */
    FILE,
    /** Reads the source over the network. */
    FETCH
}
