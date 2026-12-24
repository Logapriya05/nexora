import java.net.CookieManager;
import java.net.CookiePolicy;
import java.net.HttpCookie;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.TreeMap;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Many users at once, each sending the next request as soon as the last one is answered. Needs only a JDK:
 * {@code java docs/performance/LoadTest.java <base url> <users> <seconds> [demo password]}. With the demo password a tenth of
 * the requests are optimization runs. Start the backend with the rate limits switched off (docs/performance/README.md).
 */
public class LoadTest {

    private record Kind(String name, int weight, String path) {
    }

    /** %d is replaced by a random product number, so the runs do not read the same rows again and again. */
    private static final List<Kind> KINDS = List.of(
            new Kind("product search", 30, "/api/v1/products?query=m%d&size=10"),
            new Kind("products, one brand", 15, "/api/v1/products?brand=brand0%d&size=10"),
            new Kind("products by price", 5, "/api/v1/products?query=m%d&sort=PRICE_ASC&size=10"),
            new Kind("listing search", 15, "/api/v1/listings?query=m%d&size=10"),
            new Kind("product", 15, "/api/v1/products/%d"),
            new Kind("product offers", 10, "/api/v1/products/%d/listings"),
            new Kind("price history", 10, "/api/v1/products/%d/price-history"));

    private static final Kind OPTIMIZE = new Kind("optimization run", 0, null);

    public static void main(String[] args) throws Exception {
        String base = args[0];
        int users = Integer.parseInt(args[1]);
        int seconds = Integer.parseInt(args[2]);
        CookieManager cookies = new CookieManager(null, CookiePolicy.ACCEPT_ALL);
        HttpClient http = HttpClient.newBuilder().cookieHandler(cookies).connectTimeout(Duration.ofSeconds(5)).build();
        String optimizePath = args.length > 3 ? prepareList(http, cookies, base, args[3]) : null;

        run(http, cookies, base, optimizePath, Math.min(users, 5), 5, false); // warm-up: the JIT compiler and caches
        run(http, cookies, base, optimizePath, users, seconds, true);
    }

    private static void run(HttpClient http, CookieManager cookies, String base, String optimizePath, int users, int seconds,
                            boolean report) throws Exception {
        Map<String, ConcurrentLinkedQueue<Long>> times = new ConcurrentHashMap<>();
        Map<String, AtomicInteger> failures = new ConcurrentHashMap<>();
        long end = System.nanoTime() + seconds * 1_000_000_000L;
        long started = System.nanoTime();
        try (ExecutorService pool = Executors.newVirtualThreadPerTaskExecutor()) {
            for (int user = 0; user < users; user++) {
                Random random = new Random(user);
                pool.submit(() -> {
                    while (System.nanoTime() < end) {
                        Kind kind = optimizePath != null && random.nextInt(10) == 0 ? OPTIMIZE : pick(random);
                        HttpRequest request = kind == OPTIMIZE ? post(cookies, base + optimizePath, "{}")
                                : HttpRequest.newBuilder(URI.create(base + kind.path().replace("%d",
                                        String.valueOf(kind.path().contains("brand0") ? 10 + random.nextInt(90)
                                                : 100 + random.nextInt(19_000))))).timeout(Duration.ofSeconds(30)).build();
                        long before = System.nanoTime();
                        String problem = null;
                        try {
                            int status = http.send(request, HttpResponse.BodyHandlers.discarding()).statusCode();
                            problem = status < 400 ? null : "HTTP " + status;
                        } catch (Exception e) {
                            problem = e.getClass().getSimpleName();
                        }
                        times.computeIfAbsent(kind.name(), k -> new ConcurrentLinkedQueue<>()).add(System.nanoTime() - before);
                        if (problem != null) {
                            failures.computeIfAbsent(kind.name() + ": " + problem, k -> new AtomicInteger()).incrementAndGet();
                        }
                    }
                });
            }
        }
        if (!report) {
            return;
        }
        double wall = (System.nanoTime() - started) / 1e9;
        List<Long> all = new ArrayList<>();
        System.out.printf("%d users, %.0f s%n| Request | Count | p50 ms | p95 ms | p99 ms | Slowest ms |%n|---|---|---|---|---|---|%n",
                users, wall);
        new TreeMap<>(times).forEach((name, values) -> {
            all.addAll(values);
            print(name, new ArrayList<>(values));
        });
        print("**all**", all);
        System.out.printf("%.0f requests/s, failures: %s%n%n", all.size() / wall, failures.isEmpty() ? "none" : failures);
    }

    private static Kind pick(Random random) {
        int at = random.nextInt(KINDS.stream().mapToInt(Kind::weight).sum());
        for (Kind kind : KINDS) {
            at -= kind.weight();
            if (at < 0) {
                return kind;
            }
        }
        throw new IllegalStateException();
    }

    private static void print(String name, List<Long> nanos) {
        long[] sorted = nanos.stream().mapToLong(Long::longValue).sorted().toArray();
        System.out.printf("| %s | %d | %.0f | %.0f | %.0f | %.0f |%n", name, sorted.length, at(sorted, 0.50), at(sorted, 0.95),
                at(sorted, 0.99), at(sorted, 1));
    }

    private static double at(long[] sorted, double quantile) {
        return sorted[Math.min(sorted.length - 1, (int) (sorted.length * quantile))] / 1e6;
    }

    /** Logs in as the demo user and makes a list of four products. All optimizing users share it. */
    private static String prepareList(HttpClient http, CookieManager cookies, String base, String password) throws Exception {
        http.send(HttpRequest.newBuilder(URI.create(base + "/api/v1/auth/session")).build(), HttpResponse.BodyHandlers.discarding());
        send(http, post(cookies, base + "/api/v1/auth/login",
                "{\"email\":\"demo@nexora.local\",\"password\":\"" + password + "\"}"));
        String list = send(http, post(cookies, base + "/api/v1/shopping-lists", "{\"name\":\"Load test\"}"));
        Matcher id = Pattern.compile("\"id\":(\\d+)").matcher(list);
        if (!id.find()) {
            throw new IllegalStateException("No list id in " + list);
        }
        for (int product : new int[] {6, 8, 9, 11}) {
            send(http, post(cookies, base + "/api/v1/shopping-lists/" + id.group(1) + "/items",
                    "{\"productId\":" + product + ",\"quantity\":1}"));
        }
        return "/api/v1/shopping-lists/" + id.group(1) + "/optimization-runs";
    }

    private static HttpRequest post(CookieManager cookies, String url, String body) {
        String csrf = cookies.getCookieStore().getCookies().stream().filter(c -> c.getName().equals("XSRF-TOKEN"))
                .map(HttpCookie::getValue).findFirst().orElse("");
        return HttpRequest.newBuilder(URI.create(url)).timeout(Duration.ofSeconds(30))
                .header("Content-Type", "application/json").header("X-XSRF-TOKEN", csrf)
                .POST(HttpRequest.BodyPublishers.ofString(body, StandardCharsets.UTF_8)).build();
    }

    private static String send(HttpClient http, HttpRequest request) throws Exception {
        HttpResponse<String> response = http.send(request, HttpResponse.BodyHandlers.ofString());
        if (response.statusCode() >= 400) {
            throw new IllegalStateException(request.uri() + " answered " + response.statusCode() + ": " + response.body());
        }
        return response.body();
    }
}
