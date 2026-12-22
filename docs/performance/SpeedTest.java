import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

/**
 * One visitor, one request at a time: how long does each page's data take? Then ten visitors open the home page at once.
 * Needs only a JDK: {@code java docs/performance/SpeedTest.java <base url> [requests per page]}. Every run asks for the same
 * rows, so a run before a change can be compared with a run after it. Start the backend with the rate limits switched off
 * (docs/performance/README.md).
 */
public class SpeedTest {

    private static final int WARM_UP = 5;
    private static final int VISITORS = 10;
    private static final int VISITS = 5;

    /** %d is replaced by a different product or listing number for each request. */
    private static final Map<String, String> PAGES = new LinkedHashMap<>();

    static {
        PAGES.put("home page", "/api/v1/home");
        PAGES.put("products, first page", "/api/v1/products?size=10");
        PAGES.put("product search", "/api/v1/products?query=m%d&size=10");
        PAGES.put("all products by price", "/api/v1/products?sort=PRICE_ASC&size=10");
        PAGES.put("product filter values", "/api/v1/product-attributes");
        PAGES.put("product", "/api/v1/products/%d");
        PAGES.put("product offers", "/api/v1/products/%d/listings");
        PAGES.put("product price history", "/api/v1/products/%d/price-history");
        PAGES.put("listings, newest first", "/api/v1/listings?size=10");
        PAGES.put("listings by title", "/api/v1/listings?sort=TITLE_ASC&size=10");
        PAGES.put("listing search", "/api/v1/listings?query=m%d&size=10");
        PAGES.put("listing price history", "/api/v1/listings/%d/price-history");
    }

    public static void main(String[] args) throws Exception {
        String base = args[0];
        int requests = args.length > 1 ? Integer.parseInt(args[1]) : 30;
        HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build();
        System.out.printf("%d requests per page, one at a time%n| Page | Median ms | p95 ms | Slowest ms |%n|---|---|---|---|%n", requests);
        for (Map.Entry<String, String> page : PAGES.entrySet()) {
            long[] nanos = new long[requests];
            for (int i = -WARM_UP; i < requests; i++) {
                int number = 1000 + (i + WARM_UP) * 97;
                long took = time(http, base + page.getValue().replace("%d", String.valueOf(number)));
                if (i >= 0) {
                    nanos[i] = took;
                }
            }
            Arrays.sort(nanos);
            System.out.printf("| %s | %.1f | %.1f | %.1f |%n", page.getKey(), at(nanos, 0.50), at(nanos, 0.95), at(nanos, 1));
        }
        together(http, base + PAGES.get("home page"));
    }

    /** Every visitor opens the page again as soon as it is there. */
    private static void together(HttpClient http, String url) throws Exception {
        ConcurrentLinkedQueue<Long> times = new ConcurrentLinkedQueue<>();
        List<Future<?>> visitors = new ArrayList<>();
        try (ExecutorService pool = Executors.newVirtualThreadPerTaskExecutor()) {
            for (int visitor = 0; visitor < VISITORS; visitor++) {
                visitors.add(pool.submit(() -> {
                    for (int visit = 0; visit < VISITS; visit++) {
                        times.add(time(http, url));
                    }
                    return null;
                }));
            }
        }
        for (Future<?> visitor : visitors) {
            visitor.get(); // a failed request must fail the test
        }
        long[] nanos = times.stream().mapToLong(Long::longValue).sorted().toArray();
        System.out.printf("%n%d visitors on the home page at once: median %.0f ms, p95 %.0f ms%n", VISITORS, at(nanos, 0.50),
                at(nanos, 0.95));
    }

    private static long time(HttpClient http, String url) throws Exception {
        HttpRequest request = HttpRequest.newBuilder(URI.create(url)).timeout(Duration.ofSeconds(60)).build();
        long before = System.nanoTime();
        HttpResponse<String> response = http.send(request, HttpResponse.BodyHandlers.ofString());
        long took = System.nanoTime() - before;
        if (response.statusCode() != 200) {
            throw new IllegalStateException(url + " answered " + response.statusCode() + ": " + response.body());
        }
        return took;
    }

    private static double at(long[] sorted, double quantile) {
        return sorted[Math.min(sorted.length - 1, (int) (sorted.length * quantile))] / 1e6;
    }
}
