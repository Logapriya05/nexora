package com.nexora.ingestion.service;

/** One problem with one source record. Permanent errors (retryable=false) need a corrected file. */
public record RowError(String code, String message, boolean retryable) {

    public static RowError permanent(String code, String message) {
        return new RowError(code, message, false);
    }
}
