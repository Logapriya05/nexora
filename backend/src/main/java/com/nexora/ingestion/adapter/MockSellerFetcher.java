package com.nexora.ingestion.adapter;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import java.net.http.HttpClient;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.http.HttpHeaders;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.HttpServerErrorException;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

/** Client of the mock seller's product API, whose field names differ from ours on purpose. */
@Component
public class MockSellerFetcher implements SourceFetcher {

    @JsonIgnoreProperties(ignoreUnknown = true)
    record ProductPage(List<Item> items, Integer nextPage) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    record Item(String sku, String name, String brandName, String modelCode, Map<String, String> variant,
                String priceInr, String deliveryInr, Boolean inStock, String asOf, Seller seller) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    record Seller(String name, String city) {
    }

    private final RestClient http;
    private final MockSellerProperties properties;

    public MockSellerFetcher(MockSellerProperties properties) {
        this.properties = properties;
        var factory = new JdkClientHttpRequestFactory(
                HttpClient.newBuilder().connectTimeout(properties.timeout()).build());
        factory.setReadTimeout(properties.timeout());
        this.http = RestClient.builder().requestFactory(factory).build();
    }

    @Override
    public String key() {
        return "mock-seller";
    }

    @Override
    public Page fetch(int page) throws SourceFormatException {
        ProductPage body;
        try {
            body = http.get().uri(properties.baseUrl() + "/products?page={page}", page).retrieve().body(ProductPage.class);
        } catch (HttpClientErrorException.TooManyRequests e) {
            throw new SourceUnavailableException("the source's rate limit was reached (429)", retryAfterMillis(e), e);
        } catch (HttpServerErrorException e) {
            throw new SourceUnavailableException("the source answered " + e.getStatusCode().value(), 0, e);
        } catch (HttpClientErrorException e) {
            throw new SourceFormatException("The source refused the request (" + e.getStatusCode().value() + ")");
        } catch (ResourceAccessException e) {
            throw new SourceUnavailableException("the source could not be reached or did not answer in time", 0, e);
        } catch (RestClientException e) {
            throw new SourceFormatException("The source's answer is not the expected JSON");
        }
        if (body == null || body.items() == null) {
            throw new SourceFormatException("The source's answer has no items");
        }
        List<SourceRecord> records = new ArrayList<>();
        for (Item item : body.items()) {
            records.add(toRecord(item, records.size() + 1));
        }
        return new Page(records, body.nextPage() == null);
    }

    private static SourceRecord toRecord(Item item, int number) {
        Map<String, String> variant = item.variant() == null ? Map.of() : item.variant();
        Map<String, String> fields = new LinkedHashMap<>();
        fields.put("external_id", item.sku());
        fields.put("store_name", item.seller() == null ? null : item.seller().name());
        fields.put("store_region", item.seller() == null ? null : item.seller().city());
        fields.put("title", item.name());
        fields.put("brand", item.brandName());
        fields.put("model", item.modelCode());
        fields.put("storage", variant.get("capacity"));
        fields.put("color", variant.get("colour"));
        fields.put("size", variant.get("size"));
        fields.put("price", item.priceInr());
        fields.put("shipping_cost", item.deliveryInr());
        fields.put("currency", "INR");
        fields.put("availability", Boolean.TRUE.equals(item.inStock()) ? "IN_STOCK" : "OUT_OF_STOCK");
        fields.put("observed_at", item.asOf());
        return new SourceRecord(number, item.sku(), fields, null);
    }

    /** Only the seconds form of Retry-After; anything else falls back to the normal backoff. */
    private static long retryAfterMillis(HttpClientErrorException e) {
        HttpHeaders headers = e.getResponseHeaders();
        String value = headers == null ? null : headers.getFirst(HttpHeaders.RETRY_AFTER);
        return value != null && value.matches("\\d{1,6}") ? Long.parseLong(value) * 1000 : 0;
    }
}
