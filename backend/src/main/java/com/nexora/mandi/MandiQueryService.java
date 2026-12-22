package com.nexora.mandi;

import com.nexora.common.api.PageResponse;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Mandi prices for the page. Stored per quintal, shown per kilogram. */
@Service
public class MandiQueryService {

    /**
     * priceDate is null while there are no prices.
     *
     * @param enabled whether this installation has a key and fetches prices
     */
    public record OverviewDto(boolean enabled, LocalDate priceDate, FetchDto lastFetch, List<String> states,
                              List<CommodityDto> commodities) {
    }

    public record FetchDto(Instant finishedAt, int received, int saved, int rejected) {
    }

    /** pricePerKg is the middle one of all markets; previousPricePerKg that of the day before, null when unknown. */
    public record CommodityDto(String name, BigDecimal pricePerKg, BigDecimal previousPricePerKg, int markets) {
    }

    public record MarketPriceDto(String market, String district, String state, String variety, String grade,
                                 BigDecimal lowestPerKg, BigDecimal highestPerKg, BigDecimal usualPerKg) {
    }

    public record DayDto(LocalDate date, BigDecimal pricePerKg, int markets) {
    }

    /** The newest day on which most markets have reported. Just after midnight a new day has only a few prices. */
    private static final String SHOWN_DATE = """
            with days as (select price_date, sum(markets) as markets from mandi_daily
                          where state = '' and price_date > (select max(price_date) from mandi_daily) - 7
                          group by price_date)
            select max(price_date) from days where markets * 4 >= (select max(markets) from days)
            """;

    private static final String COMMODITIES = """
            select d.commodity, round(d.typical_price / 100, 2) as price, round(y.typical_price / 100, 2) as previous, d.markets
            from mandi_daily d
            left join mandi_daily y on y.commodity = d.commodity and y.state = d.state and y.price_date = d.price_date - 1
            where d.price_date = ? and d.state = ?
            order by d.markets desc, d.commodity
            """;

    private static final String MARKETS = """
            from mandi_prices p join mandi_series s on s.id = p.series_id
            where p.price_date = ? and s.commodity = ? and (? = '' or s.state = ?)
            """;

    private final JdbcTemplate jdbc;
    private final MandiProperties properties;

    MandiQueryService(JdbcTemplate jdbc, MandiProperties properties) {
        this.jdbc = jdbc;
        this.properties = properties;
    }

    /** @param state empty for the whole country */
    @Transactional(readOnly = true)
    public OverviewDto overview(String state) {
        LocalDate date = shownDate();
        FetchDto lastFetch = jdbc.query("""
                        select finished_at, received, saved, rejected from mandi_fetches
                        where status = 'COMPLETED' order by started_at desc limit 1
                        """,
                (rs, i) -> new FetchDto(rs.getTimestamp("finished_at").toInstant(), rs.getInt("received"), rs.getInt("saved"),
                        rs.getInt("rejected"))).stream().findFirst().orElse(null);
        if (date == null) {
            return new OverviewDto(properties.enabled(), null, lastFetch, List.of(), List.of());
        }
        List<String> states = jdbc.queryForList(
                "select distinct state from mandi_daily where price_date = ? and state <> '' order by state", String.class, date);
        List<CommodityDto> commodities = jdbc.query(COMMODITIES, (rs, i) -> new CommodityDto(rs.getString("commodity"),
                rs.getBigDecimal("price"), rs.getBigDecimal("previous"), rs.getInt("markets")), date, state);
        return new OverviewDto(properties.enabled(), date, lastFetch, states, commodities);
    }

    @Transactional(readOnly = true)
    public PageResponse<MarketPriceDto> markets(String commodity, String state, int page, int size) {
        LocalDate date = shownDate();
        long total = jdbc.queryForObject("select count(*) " + MARKETS, Long.class, date, commodity, state, state);
        List<MarketPriceDto> prices = jdbc.query("""
                        select s.market, s.district, s.state, s.variety, s.grade, round(p.min_price / 100, 2) as lowest,
                               round(p.max_price / 100, 2) as highest, round(p.modal_price / 100, 2) as usual
                        """ + MARKETS + " order by s.state, s.district, s.market, s.id limit ? offset ?",
                (rs, i) -> new MarketPriceDto(rs.getString("market"), rs.getString("district"), rs.getString("state"),
                        rs.getString("variety"), rs.getString("grade"), rs.getBigDecimal("lowest"), rs.getBigDecimal("highest"),
                        rs.getBigDecimal("usual")),
                date, commodity, state, state, size, (long) page * size);
        return new PageResponse<>(prices, page, size, total, (int) ((total + size - 1) / size));
    }

    /** Newest day first. */
    @Transactional(readOnly = true)
    public List<DayDto> history(String commodity, String state, int days) {
        return jdbc.query("""
                        select price_date, round(typical_price / 100, 2) as price, markets from mandi_daily
                        where commodity = ? and state = ? and price_date <= ? order by price_date desc limit ?
                        """,
                (rs, i) -> new DayDto(rs.getObject("price_date", LocalDate.class), rs.getBigDecimal("price"), rs.getInt("markets")),
                commodity, state, shownDate(), days);
    }

    private LocalDate shownDate() {
        return jdbc.queryForObject(SHOWN_DATE, LocalDate.class);
    }
}
