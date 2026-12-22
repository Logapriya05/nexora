package com.nexora.ingestion.adapter;

import java.util.List;

/**
 * Reads one page at a time from a source over the network and maps it to the common record shape. Repeating a page
 * after a temporary failure is the caller's job, so every fetcher gets the same retry policy.
 */
public interface SourceFetcher {

    /** Stored in sources.fetcher, e.g. "mock-seller". */
    String key();

    /**
     * @param page 0 for the first page
     * @throws SourceUnavailableException temporary: timeout, connection failure, rate limit, server error
     * @throws SourceFormatException      permanent: the request was refused or the answer cannot be read
     */
    Page fetch(int page) throws SourceFormatException;

    record Page(List<SourceRecord> records, boolean last) {
    }
}
