package com.nexora.storefront.api;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.nexora.common.api.PageResponse;
import com.nexora.common.api.ResourceNotFoundException;
import com.nexora.common.ratelimit.RateLimitProperties;
import com.nexora.identity.api.SecurityConfig;
import com.nexora.identity.service.AccountService;
import com.nexora.storefront.api.StorefrontDtos.ProductSummaryDto;
import com.nexora.storefront.service.CatalogService;
import com.nexora.storefront.service.ProductSearch;
import com.nexora.storefront.service.ProductSearchCriteria;
import com.nexora.storefront.service.ProductSort;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

/** Web-layer slice: request binding, validation and the Problem Details error contract. No database. */
@WebMvcTest(CatalogController.class)
@Import({SecurityConfig.class, SimpleMeterRegistry.class})
@EnableConfigurationProperties(RateLimitProperties.class)
class CatalogControllerTest {

    @Autowired
    MockMvc mvc;

    @MockitoBean
    CatalogService catalog;

    @MockitoBean
    ProductSearch search;

    @MockitoBean
    AccountService accounts;

    @Test
    void searchReturnsPageEnvelope() throws Exception {
        var row = new ProductSummaryDto(1L, "Novatek", "X2", "novatek x2 128gb black", "smartphones",
                "ACTIVE", 2, new BigDecimal("22999.00"), new BigDecimal("23499.00"), "INR",
                "128 GB, black", "phone", null);
        when(search.search(any(), eq(ProductSort.NAME), eq(0), eq(20)))
                .thenReturn(new PageResponse<>(List.of(row), 0, 20, 1, 1));

        mvc.perform(get("/api/v1/products").param("query", "x2"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[0].brand").value("Novatek"))
                .andExpect(jsonPath("$.content[0].lowestPrice").value(22999.00))
                .andExpect(jsonPath("$.totalElements").value(1));

        verify(search).search(new ProductSearchCriteria("x2", null, null, Map.of(),
                null, null, null, null, null), ProductSort.NAME, 0, 20);
    }

    @Test
    void oversizedPageIsRejectedWithProblemDetails() throws Exception {
        mvc.perform(get("/api/v1/products").param("size", "500"))
                .andExpect(status().isBadRequest())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.title").value("Invalid request"))
                .andExpect(jsonPath("$.instance").value("/api/v1/products"))
                .andExpect(jsonPath("$.errors[0]").value(org.hamcrest.Matchers.startsWith("size:")));

        verifyNoInteractions(catalog, search);
    }

    @Test
    void malformedAttributeFiltersAreRejected() throws Exception {
        for (String[] attributes : new String[][] {{"color"}, {"color:"}, {":black"}, {"color:black", "Color:white"}}) {
            mvc.perform(get("/api/v1/products").param("attribute", attributes)).andExpect(status().isBadRequest());
        }
        verifyNoInteractions(catalog, search);
    }

    @Test
    void negativePageIsRejected() throws Exception {
        mvc.perform(get("/api/v1/products").param("page", "-1"))
                .andExpect(status().isBadRequest());
        verifyNoInteractions(catalog, search);
    }

    @Test
    void nonNumericIdIsBadRequest() throws Exception {
        mvc.perform(get("/api/v1/products/abc"))
                .andExpect(status().isBadRequest())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON));
    }

    @Test
    void missingProductIsNotFoundProblem() throws Exception {
        when(catalog.getProduct(999L)).thenThrow(new ResourceNotFoundException("Product", 999L));

        mvc.perform(get("/api/v1/products/999"))
                .andExpect(status().isNotFound())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.status").value(404))
                .andExpect(jsonPath("$.detail").value("Product 999 was not found"));
    }

    @Test
    void unexpectedErrorDoesNotLeakInternals() throws Exception {
        when(search.search(any(), any(), anyInt(), anyInt())).thenThrow(new IllegalStateException("SQL secret"));

        mvc.perform(get("/api/v1/products"))
                .andExpect(status().isInternalServerError())
                .andExpect(jsonPath("$.detail").value("An unexpected error occurred."));
    }
}
