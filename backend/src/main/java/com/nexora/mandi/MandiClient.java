package com.nexora.mandi;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;
import java.net.http.HttpClient;
import java.util.List;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.HttpServerErrorException;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

/**
 * Reads the mandi dataset of data.gov.in. The service takes the key only as part of the address, so no exception of the
 * HTTP client is passed on: its message or cause could carry the address into a log.
 */
@Component
class MandiClient {

    /** One row as sent. Prices are text here, because the source also sends values that are no numbers. */
    @JsonIgnoreProperties(ignoreUnknown = true)
    record Row(String state, String district, String market, String commodity, String variety, String grade,
               @JsonProperty("arrival_date") String arrivalDate, @JsonProperty("min_price") String minPrice,
               @JsonProperty("max_price") String maxPrice, @JsonProperty("modal_price") String modalPrice) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    record Page(int total, List<Row> records) {
    }

    private static final int ATTEMPTS = 4;

    private final RestClient http;
    private final MandiProperties properties;

    MandiClient(MandiProperties properties) {
        this.properties = properties;
        var factory = new JdkClientHttpRequestFactory(
                HttpClient.newBuilder().connectTimeout(properties.timeout()).build());
        factory.setReadTimeout(properties.timeout());
        this.http = RestClient.builder().requestFactory(factory).build();
    }

    /** Repeats a page after a timeout, 429 or 5xx, with doubling delays. */
    Page fetch(int offset) {
        for (int attempt = 1; ; attempt++) {
            String problem;
            try {
                Page page = http.get()
                        .uri(properties.baseUrl() + "?format=json&limit={limit}&offset={offset}&api-key={key}",
                                properties.pageSize(), offset, properties.apiKey())
                        .retrieve().body(Page.class);
                if (page == null || page.records() == null) {
                    throw new MandiFetchException("data.gov.in sent an answer without prices");
                }
                return page;
            } catch (HttpClientErrorException.TooManyRequests e) {
                problem = "data.gov.in limits our requests (429)";
            } catch (HttpServerErrorException e) {
                problem = "data.gov.in answered " + e.getStatusCode().value();
            } catch (HttpClientErrorException e) {
                throw new MandiFetchException("data.gov.in refused the request (" + e.getStatusCode().value()
                        + "); check NEXORA_MANDI_API_KEY");
            } catch (ResourceAccessException e) {
                problem = "data.gov.in could not be reached or did not answer in time";
            } catch (RestClientException e) {
                throw new MandiFetchException("data.gov.in sent an answer that is not the expected JSON");
            }
            if (attempt == ATTEMPTS) {
                throw new MandiFetchException(problem);
            }
            pause(properties.retryDelay().toMillis() << (attempt - 1));
        }
    }

    private static void pause(long millis) {
        try {
            Thread.sleep(millis);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new MandiFetchException("the fetch was interrupted");
        }
    }
}
