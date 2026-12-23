package com.nexora.pricing.api;

import com.nexora.pricing.service.BuyingAdvice;
import com.nexora.pricing.service.BuyingAdviceService;
import io.swagger.v3.oas.annotations.Operation;
import jakarta.validation.constraints.Min;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class BuyingAdviceController {

    private final BuyingAdviceService advice;

    public BuyingAdviceController(BuyingAdviceService advice) {
        this.advice = advice;
    }

    @Operation(summary = "Buy now or wait: the lowest price now, compared with the last 60 days")
    @GetMapping("/api/v1/products/{productId}/buying-advice")
    public BuyingAdvice buyingAdvice(@PathVariable @Min(1) Long productId) {
        return advice.advise(productId);
    }
}
