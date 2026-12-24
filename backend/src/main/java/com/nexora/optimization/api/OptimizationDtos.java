package com.nexora.optimization.api;

import com.nexora.optimization.engine.StoreCandidate;
import com.nexora.pricing.service.Freshness;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

/**
 * The optimization contract. A run response is also stored as JSON (optimization_runs.result_json),
 * so field changes must stay backward compatible with stored runs. A new field must not be a primitive:
 * Jackson 3 refuses to read a run that lacks it.
 */
public final class OptimizationDtos {

    private OptimizationDtos() {
    }

    /** Both fields are optional: the user's saved preferences apply, then maxStores 3 and excludeStale false. */
    public record OptimizeRequest(@Min(1) @Max(5) Integer maxStores, Boolean excludeStale) {
    }

    public record ConstraintsDto(int maxStores, boolean excludeStale, long maxCombinations) {
    }

    public record LineDto(Long productId, String productName, int quantity, Long listingId, String listingTitle,
                          BigDecimal unitPrice, BigDecimal unitShipping, BigDecimal lineItemCost,
                          Freshness freshness, Instant observedAt, boolean synthetic) {
    }

    public record OrderDto(Long storeId, String storeName, List<LineDto> lines, BigDecimal itemSubtotal,
                           BigDecimal itemShipping, BigDecimal deliveryFee, BigDecimal orderFee, BigDecimal discount,
                           String couponCode, BigDecimal total, boolean meetsMinimum, List<String> notes) {
    }

    public record PlanDto(String type, String status, BigDecimal total, int storeCount, List<OrderDto> orders,
                          List<String> explanation) {
    }

    public record StatsDto(int offersConsidered, int outOfStockExcluded, int otherCurrencyExcluded,
                           int staleExcluded, long combinationsEvaluated) {
    }

    public record OptimizationRunDto(Long runId, Long listId, String listName, String status, String algorithmVersion,
                                     Instant createdAt, int durationMs, String currency, String recommendedPlan,
                                     BigDecimal recommendedTotal, List<String> summary, List<String> warnings,
                                     List<String> assumptions, ConstraintsDto constraints, PlanDto baseline,
                                     PlanDto singleStore, PlanDto multiStore, List<StoreCandidate> storeCandidates,
                                     List<String> unavailableItems, StatsDto stats) {

        public OptimizationRunDto of(Long run, Long list, String name) {
            return new OptimizationRunDto(run, list, name, status, algorithmVersion, createdAt, durationMs,
                    currency, recommendedPlan, recommendedTotal, summary, warnings, assumptions, constraints, baseline,
                    singleStore, multiStore, storeCandidates, unavailableItems, stats);
        }
    }
}
