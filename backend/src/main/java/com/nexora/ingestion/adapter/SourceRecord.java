package com.nexora.ingestion.adapter;

import java.util.Map;

/**
 * One record in the common internal shape every adapter produces: field name to raw text.
 *
 * @param rowNumber  where the record starts in the source (CSV line number), for error reports
 * @param recordKey  the source's external product id when readable, else null
 * @param parseError set when the record could not be read at all (e.g. wrong field count)
 */
public record SourceRecord(int rowNumber, String recordKey, Map<String, String> fields, String parseError) {

    public String field(String name) {
        return fields.get(name);
    }
}
