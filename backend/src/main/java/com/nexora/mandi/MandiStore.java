package com.nexora.mandi;

import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.function.Function;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

/**
 * Writes mandi prices. Plain SQL with arrays: a day has about 17,000 rows and the database of the live site is in another
 * data centre, so a statement per row would take minutes.
 */
@Repository
class MandiStore {

    private static final int CHUNK = 2000;

    private static final String INPUT = """
            unnest(?::text[], ?::text[], ?::text[], ?::text[], ?::text[], ?::text[])
                as i(commodity, state, district, market, variety, grade)
            """;

    private static final String SAME_SERIES = """
            s.commodity = i.commodity and s.state = i.state and s.district = i.district
              and s.market = i.market and s.variety = i.variety and s.grade = i.grade
            """;

    private static final String ADD_SERIES = """
            insert into mandi_series (commodity, state, district, market, variety, grade)
            select distinct i.* from %s where not exists (select 1 from mandi_series s where %s)
            on conflict do nothing
            """.formatted(INPUT, SAME_SERIES);

    private static final String SAVE_PRICES = """
            insert into mandi_prices (price_date, series_id, min_price, max_price, modal_price)
            select i.price_date, s.id, i.min_price, i.max_price, i.modal_price
            from unnest(?::text[], ?::text[], ?::text[], ?::text[], ?::text[], ?::text[], ?::date[], ?::numeric[], ?::numeric[], ?::numeric[])
                as i(commodity, state, district, market, variety, grade, price_date, min_price, max_price, modal_price)
            join mandi_series s on %s
            on conflict (price_date, series_id) do update
                set min_price = excluded.min_price, max_price = excluded.max_price, modal_price = excluded.modal_price
            """.formatted(SAME_SERIES);

    /** The median, so that one market's typing error does not move the typical price. */
    private static final String SUMMARIZE = """
            insert into mandi_daily (commodity, state, price_date, typical_price, markets)
            select s.commodity, coalesce(s.state, ''), p.price_date,
                   round((percentile_cont(0.5) within group (order by p.modal_price))::numeric, 2),
                   count(distinct (s.state, s.district, s.market))
            from mandi_prices p join mandi_series s on s.id = p.series_id
            where p.price_date = any (?::date[])
            group by grouping sets ((s.commodity, p.price_date), (s.commodity, s.state, p.price_date))
            on conflict (commodity, state, price_date) do update
                set typical_price = excluded.typical_price, markets = excluded.markets
            """;

    private final JdbcTemplate jdbc;

    MandiStore(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /** All or nothing, so visitors never see half a day. Saving the same prices again changes nothing. */
    @Transactional
    void save(List<MandiPrice> prices, LocalDate keepFrom) {
        for (int from = 0; from < prices.size(); from += CHUNK) {
            List<MandiPrice> chunk = prices.subList(from, Math.min(from + CHUNK, prices.size()));
            Object[][] names = {
                    column(chunk, p -> p.series().commodity()), column(chunk, p -> p.series().state()),
                    column(chunk, p -> p.series().district()), column(chunk, p -> p.series().market()),
                    column(chunk, p -> p.series().variety()), column(chunk, p -> p.series().grade())};
            update(ADD_SERIES, names);
            update(SAVE_PRICES, names[0], names[1], names[2], names[3], names[4], names[5],
                    column(chunk, p -> p.date().toString()), column(chunk, p -> p.min().toPlainString()),
                    column(chunk, p -> p.max().toPlainString()), column(chunk, p -> p.modal().toPlainString()));
        }
        update(SUMMARIZE, new Object[][] {prices.stream().map(p -> p.date().toString()).distinct().toArray(String[]::new)});
        jdbc.update("delete from mandi_prices where price_date < ?", keepFrom);
    }

    private void update(String sql, Object[]... columns) {
        jdbc.update(sql, statement -> {
            for (int i = 0; i < columns.length; i++) {
                statement.setArray(i + 1, statement.getConnection().createArrayOf("text", columns[i]));
            }
        });
    }

    private static Object[] column(List<MandiPrice> prices, Function<MandiPrice, String> value) {
        return prices.stream().map(value).toArray(String[]::new);
    }

    /** Also closes a fetch that a restart cut off. */
    @Transactional
    long started(Instant now) {
        jdbc.update("update mandi_fetches set status = 'FAILED', finished_at = ?, message = 'the application stopped during the fetch'"
                + " where status = 'RUNNING'", Timestamp.from(now));
        return jdbc.queryForObject("insert into mandi_fetches (status, started_at) values ('RUNNING', ?) returning id", Long.class,
                Timestamp.from(now));
    }

    void completed(long fetchId, Instant now, int received, int saved, int rejected) {
        jdbc.update("update mandi_fetches set status = 'COMPLETED', finished_at = ?, received = ?, saved = ?, rejected = ? where id = ?",
                Timestamp.from(now), received, saved, rejected, fetchId);
    }

    void failed(long fetchId, Instant now, String message) {
        jdbc.update("update mandi_fetches set status = 'FAILED', finished_at = ?, message = ? where id = ?",
                Timestamp.from(now), message, fetchId);
    }

    boolean completedSince(Instant since) {
        return exists("status = 'COMPLETED' and started_at >= ?", since);
    }

    boolean triedSince(Instant since) {
        return exists("started_at > ?", since);
    }

    private boolean exists(String condition, Instant time) {
        return Boolean.TRUE.equals(jdbc.queryForObject("select exists (select 1 from mandi_fetches where " + condition + ")",
                Boolean.class, Timestamp.from(time)));
    }
}
