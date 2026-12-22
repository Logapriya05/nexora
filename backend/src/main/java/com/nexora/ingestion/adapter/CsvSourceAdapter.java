package com.nexora.ingestion.adapter;

import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Reads the documented NEXORA price CSV (see docs/csv-format.md): UTF-8, comma separated,
 * a header row, RFC 4180 quoting ("a, b" and "say ""hi""" are single fields).
 * Unknown columns are ignored; missing required columns fail the whole file.
 */
public final class CsvSourceAdapter implements SourceRecordAdapter {

    public static final String EXTERNAL_ID = "external_id";
    public static final Set<String> REQUIRED_COLUMNS = Set.of(
            EXTERNAL_ID, "store_name", "title", "brand", "price", "currency", "availability", "observed_at");

    private final int maxRows;

    public CsvSourceAdapter(int maxRows) {
        this.maxRows = maxRows;
    }

    @Override
    public String format() {
        return "csv";
    }

    @Override
    public List<SourceRecord> read(InputStream input) throws IOException, SourceFormatException {
        String text;
        try {
            // A new decoder reports bad bytes; new String(...) would silently turn them into question marks.
            text = StandardCharsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(input.readAllBytes())).toString();
        } catch (CharacterCodingException e) {
            throw new SourceFormatException("File is not UTF-8 text; save it as \"CSV UTF-8\" and upload it again");
        }
        if (text.startsWith("\uFEFF")) {
            text = text.substring(1); // byte order mark written by Excel
        }
        List<RawRow> rows = parse(text);
        if (rows.isEmpty()) {
            throw new SourceFormatException("File is empty; expected a header row");
        }
        List<String> header = rows.get(0).fields().stream()
                .map(h -> h.trim().toLowerCase(Locale.ROOT)).toList();
        if (Set.copyOf(header).size() != header.size()) {
            throw new SourceFormatException("Header has duplicate column names");
        }
        List<String> missing = REQUIRED_COLUMNS.stream().filter(c -> !header.contains(c)).sorted().toList();
        if (!missing.isEmpty()) {
            throw new SourceFormatException("Header is missing required columns: " + String.join(", ", missing));
        }
        if (rows.size() - 1 > maxRows) {
            throw new SourceFormatException("File has " + (rows.size() - 1) + " data rows; the limit is " + maxRows);
        }
        int keyIndex = header.indexOf(EXTERNAL_ID);
        List<SourceRecord> records = new ArrayList<>(rows.size() - 1);
        for (RawRow row : rows.subList(1, rows.size())) {
            List<String> f = row.fields();
            String key = keyIndex < f.size() ? blankToNull(f.get(keyIndex)) : null;
            if (f.size() != header.size()) {
                records.add(new SourceRecord(row.line(), key, Map.of(),
                        "expected " + header.size() + " fields but found " + f.size()));
                continue;
            }
            Map<String, String> fields = new LinkedHashMap<>();
            for (int i = 0; i < header.size(); i++) {
                fields.put(header.get(i), blankToNull(f.get(i)));
            }
            records.add(new SourceRecord(row.line(), key, fields, null));
        }
        return records;
    }

    private record RawRow(int line, List<String> fields) {
    }

    /** RFC 4180 tokenizer. Blank lines are skipped; quoted fields may contain commas and line breaks. */
    static List<RawRow> parse(String text) throws SourceFormatException {
        List<RawRow> rows = new ArrayList<>();
        List<String> fields = new ArrayList<>();
        StringBuilder field = new StringBuilder();
        boolean inQuotes = false;
        boolean rowHasContent = false;
        int line = 1;
        int rowStart = 1;
        int quoteStart = 0;
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (inQuotes) {
                if (c == '"') {
                    if (i + 1 < text.length() && text.charAt(i + 1) == '"') {
                        field.append('"');
                        i++;
                    } else {
                        inQuotes = false;
                    }
                } else {
                    if (c == '\n') {
                        line++;
                    }
                    field.append(c);
                }
                continue;
            }
            switch (c) {
                case '"' -> {
                    inQuotes = true;
                    quoteStart = line;
                    rowHasContent = true;
                }
                case ',' -> {
                    fields.add(field.toString());
                    field.setLength(0);
                    rowHasContent = true;
                }
                case '\r' -> {
                    // handled with the following \n; a lone \r is ignored
                }
                case '\n' -> {
                    endRow(rows, fields, field, rowHasContent, rowStart);
                    rowHasContent = false;
                    line++;
                    rowStart = line;
                }
                default -> {
                    field.append(c);
                    rowHasContent = true;
                }
            }
        }
        if (inQuotes) {
            throw new SourceFormatException("Unterminated quoted field starting on line " + quoteStart);
        }
        endRow(rows, fields, field, rowHasContent, rowStart);
        return rows;
    }

    private static void endRow(List<RawRow> rows, List<String> fields, StringBuilder field,
                               boolean rowHasContent, int rowStart) {
        if (rowHasContent) {
            fields.add(field.toString());
            rows.add(new RawRow(rowStart, List.copyOf(fields)));
        }
        fields.clear();
        field.setLength(0);
    }

    private static String blankToNull(String s) {
        if (s == null) {
            return null;
        }
        String t = s.trim();
        return t.isEmpty() ? null : t;
    }
}
