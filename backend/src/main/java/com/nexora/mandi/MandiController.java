package com.nexora.mandi;

import com.nexora.common.api.PageResponse;
import com.nexora.mandi.MandiQueryService.DayDto;
import com.nexora.mandi.MandiQueryService.MarketPriceDto;
import com.nexora.mandi.MandiQueryService.OverviewDto;
import io.swagger.v3.oas.annotations.Operation;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.util.List;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Real wholesale prices from data.gov.in. Everything else in the application is simulated. */
@RestController
@RequestMapping("/api/v1/mandi-prices")
public class MandiController {

    private final MandiQueryService mandi;

    MandiController(MandiQueryService mandi) {
        this.mandi = mandi;
    }

    @Operation(summary = "The newest day's typical wholesale price of every commodity, for India or one state")
    @GetMapping
    public OverviewDto overview(@RequestParam(defaultValue = "") @Size(max = 120) String state) {
        return mandi.overview(state);
    }

    @Operation(summary = "What each market asked for one commodity on the newest day")
    @GetMapping("/markets")
    public PageResponse<MarketPriceDto> markets(@RequestParam @NotBlank @Size(max = 120) String commodity,
                                                @RequestParam(defaultValue = "") @Size(max = 120) String state,
                                                @RequestParam(defaultValue = "0") @Min(0) @Max(10_000) int page,
                                                @RequestParam(defaultValue = "10") @Min(1) @Max(50) int size) {
        return mandi.markets(commodity, state, page, size);
    }

    @Operation(summary = "Typical price per day of one commodity, newest first")
    @GetMapping("/history")
    public List<DayDto> history(@RequestParam @NotBlank @Size(max = 120) String commodity,
                                @RequestParam(defaultValue = "") @Size(max = 120) String state,
                                @RequestParam(defaultValue = "30") @Min(1) @Max(366) int days) {
        return mandi.history(commodity, state, days);
    }
}
