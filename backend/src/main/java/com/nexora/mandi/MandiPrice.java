package com.nexora.mandi;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.time.format.ResolverStyle;
import java.util.Optional;

/** One accepted price of one market, in rupees per quintal. */
record MandiPrice(Series series, LocalDate date, BigDecimal min, BigDecimal max, BigDecimal modal) {

    record Series(String commodity, String state, String district, String market, String variety, String grade) {
    }

    /** What makes a price of the same day replace another one. */
    record Key(Series series, LocalDate date) {
    }

    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("dd/MM/uuuu").withResolverStyle(ResolverStyle.STRICT);
    private static final BigDecimal MAX_PRICE = new BigDecimal("100000000");

    Key key() {
        return new Key(series, date);
    }

    /**
     * Empty for a row that cannot be right. The source is typed in by hand at the markets: some rows ask 0.01 rupees for 100 kg.
     * An unusual price is kept, because it can be true; the middle price of all markets hardly moves with it.
     */
    static Optional<MandiPrice> from(MandiClient.Row row, LocalDate today, MandiProperties rules) {
        LocalDate date;
        BigDecimal min;
        BigDecimal max;
        BigDecimal modal;
        try {
            date = LocalDate.parse(text(row.arrivalDate()), DATE);
            min = price(row.minPrice());
            max = price(row.maxPrice());
            modal = price(row.modalPrice());
        } catch (DateTimeParseException | NumberFormatException e) {
            return Optional.empty();
        }
        Series series = new Series(text(row.commodity()), text(row.state()), text(row.district()), text(row.market()),
                text(row.variety()), text(row.grade()));
        boolean named = !series.commodity().isEmpty() && !series.state().isEmpty() && !series.market().isEmpty()
                && fits(series.commodity(), 120) && fits(series.state(), 120) && fits(series.district(), 120)
                && fits(series.market(), 200) && fits(series.variety(), 120) && fits(series.grade(), 120);
        boolean current = !date.isAfter(today) && !date.isBefore(today.minusDays(rules.maxAgeDays()));
        boolean plausible = min.compareTo(rules.minPrice()) >= 0 && min.compareTo(modal) <= 0 && modal.compareTo(max) <= 0
                && max.compareTo(MAX_PRICE) < 0;
        return named && current && plausible ? Optional.of(new MandiPrice(series, date, min, max, modal)) : Optional.empty();
    }

    private static BigDecimal price(String value) {
        return new BigDecimal(text(value)).setScale(2, RoundingMode.HALF_UP);
    }

    private static boolean fits(String value, int length) {
        return value.length() <= length;
    }

    /** Many names arrive with spaces at the end, which would make a second market of the same one. */
    private static String text(String value) {
        return value == null ? "" : value.strip().replaceAll("\\s+", " ");
    }
}
