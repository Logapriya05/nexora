package com.nexora.mockseller;

import com.nexora.ingestion.adapter.MockSellerProperties;
import io.swagger.v3.oas.annotations.Hidden;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Stands in for another company's product API, so that the network path can be shown without a real seller.
 * SYNTHETIC data. Prices change once an hour and depend only on the product and the hour, so asking twice within an
 * hour gives the same observation.
 */
@Hidden
@RestController
public class MockSellerController {

    private static final int PAGE_SIZE = 4;

    record Item(String sku, String name, String brandName, String modelCode, Map<String, String> variant,
                String priceInr, String deliveryInr, boolean inStock, String asOf, Map<String, String> seller) {
    }

    /** nextPage is null on the last page. */
    record ProductPage(List<Item> items, Integer nextPage) {
    }

    private record Product(String sku, String name, String brand, String model, Map<String, String> variant,
                           String basePrice, String delivery, boolean inStock) {
    }

    private static final Map<String, String> SELLER = Map.of("name", "MockSeller Direct", "city", "Hyderabad");

    private static final List<Product> PRODUCTS = List.of(
            new Product("MS-101", "Novatek X2 5G Smartphone", "Novatek", "X2", Map.of("capacity", "128GB", "colour", "Black"), "23299.00", "0.00", true),
            new Product("MS-102", "Novatek X2 5G Smartphone", "Novatek", "X2", Map.of("capacity", "256GB", "colour", "Black"), "27799.00", "0.00", true),
            new Product("MS-103", "Zentro Z5 Lite", "Zentro", "Z5-Lite", Map.of("capacity", "128GB", "colour", "Blue"), "15399.00", "49.00", true),
            new Product("MS-104", "Auralis Buds Pro TWS White", "Auralis Audio", "Buds Pro", Map.of(), "4549.00", "0.00", true),
            new Product("MS-105", "Auralis Q30 Over-Ear Black", "Auralis", "Q30", Map.of(), "7599.00", "0.00", false),
            new Product("MS-106", "Harvest Gold Basmati Rice", "Harvest Gold", "Basmati Rice 5kg", Map.of("size", "5 kg"), "649.00", "30.00", true),
            new Product("MS-107", "PureLeaf Sunflower Oil", "Pure Leaf", "Sunflower Oil 1L", Map.of("size", "1 L"), "185.00", "30.00", true),
            // No storage size: must wait for a reviewer. 512 GB: must not be linked to a smaller variant.
            new Product("MS-108", "Novatek X2 5G Smartphone", "Novatek", "X2", Map.of("colour", "Black"), "22999.00", "0.00", true),
            new Product("MS-109", "Novatek X2 5G Smartphone", "Novatek", "X2", Map.of("capacity", "512GB", "colour", "Black"), "33999.00", "0.00", true));

    private final AtomicInteger requests = new AtomicInteger();
    private final MockSellerProperties properties;
    private final Clock clock;

    public MockSellerController(MockSellerProperties properties, Clock clock) {
        this.properties = properties;
        this.clock = clock;
    }

    @GetMapping("/mock-seller/v1/products")
    public ResponseEntity<ProductPage> products(@RequestParam(defaultValue = "0") int page) {
        int every = properties.rateLimitEvery();
        if (every > 0 && requests.incrementAndGet() % every == 0) {
            return ResponseEntity.status(HttpStatus.TOO_MANY_REQUESTS).header(HttpHeaders.RETRY_AFTER, "1").build();
        }
        Instant hour = clock.instant().truncatedTo(ChronoUnit.HOURS);
        List<Item> items = PRODUCTS.stream().skip((long) Math.max(page, 0) * PAGE_SIZE).limit(PAGE_SIZE)
                .map(p -> toItem(p, hour)).toList();
        boolean more = (page + 1) * PAGE_SIZE < PRODUCTS.size();
        return ResponseEntity.ok(new ProductPage(items, more ? page + 1 : null));
    }

    private static Item toItem(Product p, Instant hour) {
        // Between 5% below and 5% above the base price.
        int percent = 95 + Math.floorMod((p.sku() + hour).hashCode(), 11);
        BigDecimal price = new BigDecimal(p.basePrice()).multiply(BigDecimal.valueOf(percent))
                .divide(BigDecimal.valueOf(100), 2, RoundingMode.HALF_UP);
        return new Item(p.sku(), p.name(), p.brand(), p.model(), p.variant(), price.toPlainString(), p.delivery(),
                p.inStock(), hour.toString(), SELLER);
    }
}
