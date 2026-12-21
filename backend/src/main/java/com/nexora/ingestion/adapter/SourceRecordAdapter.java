package com.nexora.ingestion.adapter;

import java.io.IOException;
import java.io.InputStream;
import java.util.List;

/**
 * Boundary between a source format and the ingestion pipeline. An adapter only reads and
 * maps fields; validation, normalization, idempotency and matching happen after it, the same
 * way for every source. A partner feed or public API adapter would implement this too.
 */
public interface SourceRecordAdapter {

    /** Short format name, e.g. "csv". */
    String format();

    List<SourceRecord> read(InputStream input) throws IOException, SourceFormatException;
}
