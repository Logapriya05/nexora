package com.nexora.mandi;

/** The day's prices could not be read. The message is safe to store and log. */
class MandiFetchException extends RuntimeException {

    MandiFetchException(String message) {
        super(message);
    }
}
