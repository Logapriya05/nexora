package com.nexora.common.api;

/** The request is valid but clashes with the current state (mapped to HTTP 409). */
public class ConflictException extends RuntimeException {
    public ConflictException(String message) {
        super(message);
    }
}
