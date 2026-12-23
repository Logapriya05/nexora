package com.nexora.common.csv;

import java.math.BigDecimal;

/**
 * Writes CSV (RFC 4180) that people open in a spreadsheet. Product titles come from sellers, and a spreadsheet runs a cell
 * such as {@code =HYPERLINK(...)} as a formula. A text that starts like one gets an apostrophe in front, which makes it text.
 */
public final class CsvWriter {

    /** Excel reads the file as UTF-8 only with this mark; without it "é" becomes "Ã©". */
    private static final char BYTE_ORDER_MARK = '\uFEFF';
    private static final String FORMULA_STARTS = "=+-@\t\r\n";

    private final StringBuilder out = new StringBuilder().append(BYTE_ORDER_MARK);

    public CsvWriter row(Object... values) {
        for (int i = 0; i < values.length; i++) {
            if (i > 0) {
                out.append(',');
            }
            out.append(cell(values[i]));
        }
        out.append("\r\n");
        return this;
    }

    private static String cell(Object value) {
        if (value == null) {
            return "";
        }
        if (value instanceof BigDecimal number) {
            return number.toPlainString(); // a negative number is a number, not a formula
        }
        String text = value.toString();
        if (startsLikeAFormula(text)) {
            text = "'" + text;
        }
        return '"' + text.replace("\"", "\"\"") + '"';
    }

    /** Spaces in front do not help: some spreadsheets remove them. */
    private static boolean startsLikeAFormula(String text) {
        int first = 0;
        while (first < text.length() && text.charAt(first) == ' ') {
            first++;
        }
        return first < text.length() && FORMULA_STARTS.indexOf(text.charAt(first)) >= 0;
    }

    @Override
    public String toString() {
        return out.toString();
    }
}
