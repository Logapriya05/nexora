package com.nexora.ingestion.adapter;

/** The source did not answer usefully now, but may do so later. */
public class SourceUnavailableException extends RuntimeException {

    private static final long serialVersionUID = 1L;

    private final long retryAfterMillis;

    /** @param retryAfterMillis how long the source asked us to wait (Retry-After), or 0 */
    public SourceUnavailableException(String message, long retryAfterMillis, Throwable cause) {
        super(message, cause);
        this.retryAfterMillis = retryAfterMillis;
    }

    public long retryAfterMillis() {
        return retryAfterMillis;
    }
}
