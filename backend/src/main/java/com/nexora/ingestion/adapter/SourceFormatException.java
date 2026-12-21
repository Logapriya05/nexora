package com.nexora.ingestion.adapter;

/** The whole input is unusable (bad header, unterminated quote, too many rows). The job fails. */
public class SourceFormatException extends Exception {
    public SourceFormatException(String message) {
        super(message);
    }
}
