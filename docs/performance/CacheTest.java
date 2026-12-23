import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

/**
 * Visitors who only open the pages that Redis caches: a third of the requests is the start page, the others are products
 * sorted by price, on the first five pages, cheapest or dearest first, in one of three selections. That makes 31 different
 * answers. Needs only a JDK: {@code java docs/performance/CacheTest.java <base url> [visitors] [seconds]}.
 */
public class CacheTest {

    private static final String[] SELECTIONS = {"", "&category=smartphones", "&minPrice=5000"};

    public static void main(String[] args) throws Exception {
        String base = args[0];
        int visitors = args.length > 1 ? Integer.parseInt(args[1]) : 10;
        int seconds = args.length > 2 ? Integer.parseInt(args[2]) : 20;
        ConcurrentLinkedQueue<Long> home = new ConcurrentLinkedQueue<>();
        ConcurrentLinkedQueue<Long> byPrice = new ConcurrentLinkedQueue<>();
        HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build();
        run(http, base, visitors, 3, new ConcurrentLinkedQueue<>(), new ConcurrentLinkedQueue<>()); // warm-up
        run(http, base, visitors, seconds, home, byPrice);
        System.out.printf("%d visitors, %d s, %.0f requests/s%n| Page | p50 ms | p95 ms | p99 ms |%n|---|---|---|---|%n",
                visitors, seconds, (home.size() + byPrice.size()) / (double) seconds);
        print("home page", home);
        print("products by price", byPrice);
    }

    private static void run(HttpClient http, String base, int visitors, int seconds, ConcurrentLinkedQueue<Long> home,
                            ConcurrentLinkedQueue<Long> byPrice) throws Exception {
        long end = System.nanoTime() + Duration.ofSeconds(seconds).toNanos();
        List<Future<?>> running = new ArrayList<>();
        try (ExecutorService pool = Executors.newVirtualThreadPerTaskExecutor()) {
            for (int visitor = 0; visitor < visitors; visitor++) {
                Random random = new Random(visitor);
                running.add(pool.submit(() -> {
                    while (System.nanoTime() < end) {
                        if (random.nextInt(3) == 0) {
                            home.add(time(http, base + "/api/v1/home"));
                        } else {
                            byPrice.add(time(http, base + "/api/v1/products?size=20&sort=" + (random.nextBoolean() ? "PRICE_ASC" : "PRICE_DESC")
                                    + "&page=" + random.nextInt(5) + SELECTIONS[random.nextInt(SELECTIONS.length)]));
                        }
                    }
                    return null;
                }));
            }
        }
        for (Future<?> visitor : running) {
            visitor.get(); // a failed request must fail the test
        }
    }

    private static long time(HttpClient http, String url) throws Exception {
        long before = System.nanoTime();
        HttpResponse<String> response = http.send(HttpRequest.newBuilder(URI.create(url)).timeout(Duration.ofSeconds(30)).build(),
                HttpResponse.BodyHandlers.ofString());
        long took = System.nanoTime() - before;
        if (response.statusCode() != 200) {
            throw new IllegalStateException(url + " answered " + response.statusCode() + ": " + response.body());
        }
        return took;
    }

    private static void print(String name, ConcurrentLinkedQueue<Long> times) {
        long[] sorted = times.stream().mapToLong(Long::longValue).sorted().toArray();
        System.out.printf("| %s | %.1f | %.1f | %.1f |%n", name, at(sorted, 0.50), at(sorted, 0.95), at(sorted, 0.99));
    }

    private static double at(long[] sorted, double quantile) {
        return sorted[Math.min(sorted.length - 1, (int) (sorted.length * quantile))] / 1e6;
    }
}
