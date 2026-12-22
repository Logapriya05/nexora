package com.nexora.lists.api;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

/** Requests and responses for shopping lists. */
public final class ListDtos {

    private ListDtos() {
    }

    public record CreateListRequest(@NotBlank @Size(max = 120) String name) {
    }

    public record RenameListRequest(@NotBlank @Size(max = 120) String name) {
    }

    public record AddItemRequest(@NotNull @Min(1) Long productId,
                                 @NotNull @Min(1) @Max(99) Integer quantity) {
    }

    public record UpdateItemRequest(@NotNull @Min(1) @Max(99) Integer quantity) {
    }

    /** lowestPrice is the cheapest in-stock matched offer (item price only), null when there is none. */
    public record ItemDto(Long id, Long productId, String brand, String model, String title, String productStatus,
                          int quantity, long inStockOfferCount, BigDecimal lowestPrice, String currency, String imageKey) {
    }

    public record ListSummaryDto(Long id, String name, int itemCount, Instant createdAt, Instant updatedAt) {
    }

    public record ListDetailDto(Long id, String name, Instant createdAt, Instant updatedAt, List<ItemDto> items) {
    }
}
