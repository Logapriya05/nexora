package com.nexora.pricing.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.data.Offset.offset;

import com.nexora.pricing.service.BuyingAdvice.DayPrice;
import com.nexora.pricing.service.BuyingAdvice.Verdict;
import java.io.IOException;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;

/**
 * Would a shopper who followed the advice have paid less? Method and results: docs/advice-accuracy.md. The prices are too
 * large for the repository, so the measurement runs only with {@code -Dnexora.past-prices=<file from past-prices.sql>}.
 */
class PastMandiPricesTest {

    private static final int AHEAD = 14;
    private static final int FIRST_YEAR = 2016;

    private record Day(LocalDate date, double price, Verdict verdict) {
    }

    /** What happened after one verdict. Money is per 100 rupees. */
    private static final class Tally {
        long given;
        long cheaperSoon;
        long paidLess;
        long paidMore;
        double saved;
        double savedByAlwaysWaiting;
        double sumOfPrices;
        double sumPaid;

        void add(double price, double lowestAhead, double paid, double lastAhead) {
            given++;
            cheaperSoon += lowestAhead <= price * 0.97 ? 1 : 0;
            paidLess += paid < price ? 1 : 0;
            paidMore += paid > price ? 1 : 0;
            saved += 100 * (1 - paid / price);
            savedByAlwaysWaiting += 100 * (1 - lastAhead / price);
            sumOfPrices += price;
            sumPaid += paid;
        }

        @Override
        public String toString() {
            return "%,d given | 3%% cheaper within 14 days %.1f%% | paid less %.1f%%, more %.1f%% | saved %.2f | always waiting saves %.2f | same kilos each time: saved %.2f"
                    .formatted(given, 100.0 * cheaperSoon / given, 100.0 * paidLess / given, 100.0 * paidMore / given,
                            saved / given, savedByAlwaysWaiting / given,
                            100 * (1 - sumPaid / sumOfPrices));
        }
    }

    private final Map<String, Tally> tallies = new TreeMap<>();
    private long withoutLaterPrice;
    private long typingErrors;

    @Test
    void waitingSavesWhatWasSavedAndNothingElseIsCounted() {
        List<Day> days = new ArrayList<>();
        LocalDate start = LocalDate.of(2020, 1, 1);
        for (int i = 0; i < 20; i++) {
            days.add(new Day(start.plusDays(i), 100, Verdict.USUAL_PRICE));
        }
        days.add(new Day(start.plusDays(20), 125, Verdict.WAIT));
        days.add(new Day(start.plusDays(21), 150, Verdict.WAIT));
        days.add(new Day(start.plusDays(22), 100, Verdict.USUAL_PRICE));
        judge("Onion", days, false);

        Tally wait = tallies.get("now   all WAIT");
        assertThat(wait.given).isEqualTo(2);
        assertThat(wait.saved).isCloseTo(20 + 100 / 3.0, offset(1e-9));
        assertThat(withoutLaterPrice).isEqualTo(1);
    }

    @Test
    @EnabledIfSystemProperty(named = "nexora.past-prices", matches = ".+")
    void measure() throws IOException {
        boolean keepErrors = Boolean.getBoolean("nexora.keep-typing-errors");
        List<DayPrice> series = new ArrayList<>();
        String current = null;
        String food = null;
        // Lines: series id, food, day, price; sorted by series and day.
        try (var lines = Files.newBufferedReader(Path.of(System.getProperty("nexora.past-prices")))) {
            for (String line = lines.readLine(); line != null; line = lines.readLine()) {
                String[] cells = line.split(",");
                if (!cells[0].equals(current)) {
                    judge(food, advise(keepErrors ? series : withoutTypingErrors(series)));
                    series.clear();
                    current = cells[0];
                    food = cells[1];
                }
                series.add(new DayPrice(LocalDate.parse(cells[2]), new BigDecimal(cells[3]).setScale(2, RoundingMode.HALF_UP)));
            }
        }
        judge(food, advise(keepErrors ? series : withoutTypingErrors(series)));
        List<String> report = new ArrayList<>();
        tallies.forEach((name, tally) -> report.add(name + " | " + tally));
        report.add("Not counted, no later price: %,d. Left out as typing errors: %,d".formatted(withoutLaterPrice, typingErrors));
        Files.write(Path.of("target", "past-prices.txt"), report);
        assertThat(tallies).isNotEmpty();
    }

    private void judge(String food, List<Day> days) {
        judge(food, days, false);
        judge(food, days, true);
    }

    private void judge(String food, List<Day> days, boolean adviceOfDayBefore) {
        for (int i = 1; i < days.size(); i++) {
            Day today = days.get(i);
            Verdict verdict = days.get(adviceOfDayBefore ? i - 1 : i).verdict();
            if (today.date().getYear() < FIRST_YEAR || verdict == Verdict.NOT_ENOUGH_HISTORY) {
                continue;
            }
            LocalDate deadline = today.date().plusDays(AHEAD);
            double lowest = Double.MAX_VALUE;
            double last = 0;
            double paid = verdict == Verdict.WAIT ? 0 : today.price();
            for (int j = i + 1; j < days.size() && !days.get(j).date().isAfter(deadline); j++) {
                last = days.get(j).price();
                lowest = Math.min(lowest, last);
                if (paid == 0 && days.get(adviceOfDayBefore ? j - 1 : j).verdict() != Verdict.WAIT) {
                    paid = last;
                }
            }
            if (last == 0) {
                withoutLaterPrice++;
                continue;
            }
            String kind = adviceOfDayBefore ? "later " : "now   ";
            for (String group : List.of("all " + verdict, "all together", "food " + food + " " + verdict,
                    "year " + today.date().getYear() + " " + verdict)) {
                tallies.computeIfAbsent(kind + group, g -> new Tally()).add(today.price(), lowest, paid == 0 ? last : paid, last);
            }
        }
    }

    /** The verdict of every day, from the prices of the 60 days before it only. */
    private static List<Day> advise(List<DayPrice> series) {
        List<Day> days = new ArrayList<>(series.size());
        int from = 0;
        for (int i = 0; i < series.size(); i++) {
            DayPrice today = series.get(i);
            while (series.get(from).day().isBefore(today.day().minusDays(BuyingAdviceService.WINDOW_DAYS))) {
                from++;
            }
            days.add(new Day(today.day(), today.price().doubleValue(), BuyingAdvice.of(today.price(), series.subList(from, i)).verdict()));
        }
        return days;
    }

    private List<DayPrice> withoutTypingErrors(List<DayPrice> series) {
        List<DayPrice> kept = new ArrayList<>(series.size());
        for (int i = 0; i < series.size(); i++) {
            List<DayPrice> around = new ArrayList<>(series.subList(Math.max(0, i - 3), i));
            around.addAll(series.subList(i + 1, Math.min(series.size(), i + 4)));
            double[] prices = around.stream().mapToDouble(d -> d.price().doubleValue()).sorted().toArray();
            double price = series.get(i).price().doubleValue();
            double median = prices.length == 0 ? price : (prices[(prices.length - 1) / 2] + prices[prices.length / 2]) / 2;
            if (price > 2 * median || price < median / 2) {
                typingErrors++;
            } else {
                kept.add(series.get(i));
            }
        }
        return kept;
    }
}
