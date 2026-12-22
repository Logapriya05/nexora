package com.nexora.showcase;

import com.nexora.matching.service.ProductNormalizer;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.stream.Collectors;

/** The simulated products, stores and offers. Everything follows from showcase/catalog.txt, so it is the same on every start. */
final class ShowcaseCatalog {

    static final String FILE = "/showcase/catalog.txt";

    record Category(String slug, String name, String parentSlug) {
    }

    /** groups: which kinds of products the store sells, see the last column of the file. */
    record Store(String name, String groups, String deliveryFee, String freeDeliveryFrom, String orderFee) {
    }

    record Coupon(String store, String code, String type, String value, String maxDiscount, String minSubtotal) {
    }

    record Product(String category, String brand, String model, String size, String extra, String image,
                   BigDecimal usualPrice, String group, boolean everywhere) {

        String title() {
            return join(brand, model, size);
        }

        /** The form of canonical_products.normalized_title; also finds the products of the small demo seed. */
        String normalizedTitle() {
            return String.join(" ", ProductNormalizer.titleTokens(title()));
        }

        /** Read from the text a seller would write, by the same rules as an import. */
        Map<String, String> attributes() {
            return ProductNormalizer.extractAttributes(join(title(), extra), brand, null, null, null).attributes();
        }
    }

    /** One product in one store. */
    record Offer(Product product, String store, String externalId, String title) {
    }

    static final List<Category> CATEGORIES = List.of(
            new Category("groceries", "Groceries", null),
            new Category("fruits", "Fruits", "groceries"),
            new Category("vegetables", "Vegetables", "groceries"),
            new Category("staples", "Staples", "groceries"),
            new Category("dairy-bakery", "Dairy & bakery", "groceries"),
            new Category("snacks", "Snacks", "groceries"),
            new Category("beverages", "Beverages", "groceries"),
            new Category("home-care", "Home & care", null),
            new Category("personal-care", "Personal care", "home-care"),
            new Category("cleaning", "Cleaning", "home-care"),
            new Category("kitchen", "Kitchen & lighting", "home-care"),
            new Category("sports", "Sports & travel", "home-care"),
            new Category("electronics", "Electronics", null),
            new Category("smartphones", "Smartphones", "electronics"),
            new Category("headphones", "Headphones & audio", "electronics"),
            new Category("laptops", "Laptops & monitors", "electronics"),
            new Category("accessories", "Accessories", "electronics"),
            new Category("wearables", "Wearables", "electronics"),
            new Category("tv-cameras", "TVs & cameras", "electronics"));

    static final List<Store> STORES = List.of(
            new Store("Basketly", "GH", "29", "199", "5"),
            new Store("Kirana Corner", "G", "20", "300", "0"),
            new Store("GreenCrate", "G", "35", "399", "0"),
            new Store("DailyDrop", "GH", "25", "149", "9"),
            new Store("ShopNest", "H", "40", "599", "0"),
            new Store("BazaarOne", "HE", "49", "499", "0"),
            new Store("GadgetBay", "E", "0", null, "0"),
            new Store("VoltStreet", "E", "79", "5000", "0"));

    static final List<Coupon> COUPONS = List.of(
            new Coupon("Basketly", "BASKET50", "FLAT", "50", null, "799"),
            new Coupon("GreenCrate", "FRESH10", "PERCENT", "10", "60", "400"),
            new Coupon("BazaarOne", "BAZAAR5", "PERCENT", "5", "500", "2000"),
            new Coupon("GadgetBay", "GADGET1000", "FLAT", "1000", null, "30000"));

    private final List<Product> products;
    private final List<Offer> offers;

    private ShowcaseCatalog(List<Product> products) {
        this.products = List.copyOf(products);
        this.offers = products.stream().flatMap(p -> offersOf(p).stream()).toList();
    }

    static ShowcaseCatalog load() {
        try (InputStream in = ShowcaseCatalog.class.getResourceAsStream(FILE)) {
            return new ShowcaseCatalog(new String(in.readAllBytes(), StandardCharsets.UTF_8).lines()
                    .filter(line -> !line.isBlank() && !line.startsWith("#")).map(ShowcaseCatalog::parse).toList());
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    List<Product> products() {
        return products;
    }

    List<Offer> offers() {
        return offers;
    }

    Map<String, Offer> offersByExternalId() {
        return offers.stream().collect(Collectors.toMap(Offer::externalId, o -> o));
    }

    private static Product parse(String line) {
        String[] f = line.split("\\|", -1);
        if (f.length != 8) {
            throw new IllegalStateException(FILE + ": expected 8 fields in: " + line);
        }
        return new Product(f[0], f[1], f[2], f[3], f[4], f[5], new BigDecimal(f[6]), f[7].substring(0, 1),
                f[7].endsWith("*"));
    }

    /** Not every store has everything, but at least two always do, so there is something to compare. */
    private static List<Offer> offersOf(Product product) {
        List<Store> sellers = STORES.stream().filter(s -> s.groups().contains(product.group())).toList();
        List<Offer> result = new ArrayList<>();
        for (int i = 0; i < sellers.size(); i++) {
            Store store = sellers.get(i);
            String slug = product.normalizedTitle().replaceAll("[^a-z0-9]+", "-");
            boolean needed = product.everywhere() || result.size() + sellers.size() - i <= 2;
            if (needed || ShowcaseMarket.random("sells", store.name(), slug) < 0.85) {
                result.add(new Offer(product, store.name(), store.name().toLowerCase(Locale.ROOT).replace(' ', '-') + ":" + slug,
                        sellerTitle(product, store)));
            }
        }
        return result;
    }

    /** Stores write the same product differently, which is what the matcher is for. */
    private static String sellerTitle(Product p, Store store) {
        return switch (STORES.indexOf(store) % 3) {
            case 0 -> join(p.brand(), p.model(), p.extra(), p.size());
            case 1 -> join(p.brand().toUpperCase(Locale.ROOT), p.model(), p.extra(), p.size().isEmpty() ? "" : "(" + p.size() + ")");
            default -> join(p.brand(), p.model(), p.size().isEmpty() ? "" : "- " + p.size(), p.extra());
        };
    }

    private static String join(String... parts) {
        return List.of(parts).stream().filter(s -> !s.isEmpty()).collect(Collectors.joining(" "));
    }
}
