package com.nexora.ingestion.service;

/** Thrown inside a row transaction to roll that row back and record it as an error. */
class RowRejectedException extends RuntimeException {

    private final RowError error;

    RowRejectedException(RowError error) {
        super(error.message());
        this.error = error;
    }

    RowError error() {
        return error;
    }
}
