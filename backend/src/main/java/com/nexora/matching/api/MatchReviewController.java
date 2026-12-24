package com.nexora.matching.api;

import com.nexora.common.api.PageResponse;
import com.nexora.identity.service.CurrentUser;
import com.nexora.matching.domain.MatchDecision;
import com.nexora.matching.service.MatchingService;
import com.nexora.matching.service.MatchingService.CreatedProduct;
import com.nexora.matching.service.MatchingService.NewProduct;
import com.nexora.matching.service.MatchingService.ReviewAction;
import com.nexora.matching.service.ReviewQueueService;
import com.nexora.matching.service.ReviewQueueService.ReviewItemDto;
import com.nexora.pricing.domain.MatchStatus;
import io.swagger.v3.oas.annotations.Operation;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.time.Instant;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** Review queue for listings the matcher was not sure about. Needs REVIEWER or ADMIN (SecurityConfig). */
@RestController
@RequestMapping("/api/v1/admin/match-reviews")
public class MatchReviewController {

    public record DecisionRequest(@NotNull ReviewAction action, @Min(1) Long productId, @Size(max = 300) String note) {
    }

    public record DecisionDto(Long id, Long listingId, Long productId, String decision, String ruleVersion,
                              BigDecimal score, String reasons, Long reviewerId, Instant decidedAt) {
    }

    public record CreateProductRequest(@NotNull @Min(1) Long categoryId, @NotBlank @Size(max = 120) String brand,
                                       @NotBlank @Size(max = 120) String model, @NotBlank @Size(max = 300) String title) {
    }

    private final ReviewQueueService queue;
    private final MatchingService matching;
    private final CurrentUser currentUser;

    public MatchReviewController(ReviewQueueService queue, MatchingService matching, CurrentUser currentUser) {
        this.queue = queue;
        this.matching = matching;
        this.currentUser = currentUser;
    }

    @GetMapping
    public PageResponse<ReviewItemDto> queue(
            @RequestParam(defaultValue = "NEEDS_REVIEW") MatchStatus status,
            @RequestParam(defaultValue = "0") @Min(0) @Max(PageResponse.LAST_PAGE) int page,
            @RequestParam(defaultValue = "20") @Min(1) @Max(50) int size) {
        return queue.page(status, page, size);
    }

    @Operation(summary = "Approve, reject, or REASSIGN a listing that is already matched or rejected to another product",
            description = "409 when the listing and the product are different variants, or the action does not fit the listing's state")
    @PostMapping("/{listingId}/decision")
    public DecisionDto decide(@PathVariable @Min(1) Long listingId, @Valid @RequestBody DecisionRequest request) {
        MatchDecision d = matching.review(listingId, request.action(), request.productId(), currentUser.requireId(),
                request.note());
        return toDto(d);
    }

    @Operation(summary = "Create the product this listing has no match for, and link the listing to it",
            description = "Identity attributes come from the listing. Waiting listings of the same brand are matched again. "
                    + "409 if such a product exists already or the listing is decided")
    @PostMapping("/{listingId}/product")
    @ResponseStatus(HttpStatus.CREATED)
    public CreatedProduct createProduct(@PathVariable @Min(1) Long listingId, @Valid @RequestBody CreateProductRequest request) {
        return matching.createProduct(listingId,
                new NewProduct(request.categoryId(), request.brand(), request.model(), request.title()), currentUser.requireId());
    }

    static DecisionDto toDto(MatchDecision d) {
        return new DecisionDto(d.getId(), d.getListingId(), d.getCanonicalProductId(), d.getDecision().name(),
                d.getRuleVersion(), d.getScore(), d.getReasons(), d.getReviewerId(), d.getDecidedAt());
    }
}
