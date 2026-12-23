package com.nexora.storefront.api;

import com.nexora.storefront.service.HomePage;
import com.nexora.storefront.service.HomeService.HomeDto;
import io.swagger.v3.oas.annotations.Operation;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class HomeController {

    private final HomePage home;

    public HomeController(HomePage home) {
        this.home = home;
    }

    @Operation(summary = "Start page: totals, the biggest price drops and the categories")
    @GetMapping("/api/v1/home")
    public HomeDto home() {
        return home.get();
    }
}
