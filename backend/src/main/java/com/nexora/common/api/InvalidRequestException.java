package com.nexora.common.api;

/** A request that fails a business rule the bean-validation annotations cannot express (HTTP 400). */
public class InvalidRequestException extends RuntimeException {
    public InvalidRequestException(String message) {
        super(message);
    }
}
