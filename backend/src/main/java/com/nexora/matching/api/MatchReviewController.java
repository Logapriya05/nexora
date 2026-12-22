package com.nexora.matching.api;

import com.nexora.catalog.domain.CanonicalProduct;
import com.nexora.catalog.domain.CanonicalProductRepository;
import com.nexora.common.api.PageResponse;
import com.nexora.identity.service.CurrentUser;
import com.nexora.matching.domain.MatchDecision;
import com.nexora.matching.domain.MatchDecisionRepository;
import com.nexora.matching.service.MatchingService;
import com.nexora.matching.service.MatchingService.CreatedProduct;
import com.nexora.matching.service.MatchingService.NewProduct;
import com.nexora.matching.service.MatchingService.ReviewAction;
import com.nexora.pricing.domain.Listing;
import com.nexora.pricing.domain.ListingRepository;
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
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.http.HttpStatus;
import org.springframework.transaction.annotation.Transactional;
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

    public record ReviewItemDto(
            Long listingId, String title, String brand, String model, Map<String, String> attributes,
            String storeName, String sourceName, boolean synthetic, BigDecimal price, String currency,
            String matchStatus, Long suggestedProductId, String suggestedProductTitle, BigDecimal score,
            String reasons, Instant decidedAt) {
    }

    public record DecisionRequest(@NotNull ReviewAction action, @Min(1) Long productId, @Size(max = 300) String note) {
    }

    public record DecisionDto(Long id, Long listingId, Long productId, String decision, String ruleVersion,
                              BigDecimal score, String reasons, Long reviewerId, Instant decidedAt) {
    }

    public record CreateProductRequest(@NotNull @Min(1) Long categoryId, @NotBlank @Size(max = 120) String brand,
                                       @NotBlank @Size(max = 120) String model, @NotBlank @Size(max = 300) String title) {
    }

    private final ListingRepository listings;
    private final MatchDecisionRepository decisions;
    private final CanonicalProductRepository products;
    private final MatchingService matching;
    private final CurrentUser currentUser;

    public MatchReviewController(ListingRepository listings, MatchDecisionRepository decisions,
                                 CanonicalProductRepository products, MatchingService matching, CurrentUser currentUser) {
        this.listings = listings;
        this.decisions = decisions;
        this.products = products;
        this.matching = matching;
        this.currentUser = currentUser;
    }

    @GetMapping
    @Transactional(readOnly = true)
    public PageResponse<ReviewItemDto> queue(
            @RequestParam(defaultValue = "NEEDS_REVIEW") MatchStatus status,
            @RequestParam(defaultValue = "0") @Min(0) int page,
            @RequestParam(defaultValue = "20") @Min(1) @Max(50) int size) {
        Specification<Listing> spec = (root, q, cb) -> cb.equal(root.get("matchStatus"), status);
        Page<Listing> result = listings.findAll(spec, PageRequest.of(page, size, Sort.by("id")));
        List<Long> ids = result.map(Listing::getId).getContent();
        Map<Long, MatchDecision> latest = new HashMap<>();
        if (!ids.isEmpty()) {
            decisions.findByListingIdInOrderByDecidedAtDescIdDesc(ids).forEach(d -> latest.putIfAbsent(d.getListingId(), d));
        }
        List<Long> productIds = latest.values().stream().map(MatchDecision::getCanonicalProductId)
                .filter(Objects::nonNull).distinct().toList();
        Map<Long, CanonicalProduct> suggested = productIds.isEmpty() ? Map.of()
                : products.findAllById(productIds).stream()
                        .collect(Collectors.toMap(CanonicalProduct::getId, Function.identity()));
        return PageResponse.from(result, l -> {
            MatchDecision d = latest.get(l.getId());
            CanonicalProduct p = d == null || d.getCanonicalProductId() == null ? null
                    : suggested.get(d.getCanonicalProductId());
            return new ReviewItemDto(l.getId(), l.getTitle(), l.getBrand(), l.getModel(), l.getIdentityAttributes(),
                    l.getStore().getName(), l.getStore().getSource().getName(), l.getStore().getSource().isSynthetic(),
                    l.getCurrentPrice(), l.getCurrency(), l.getMatchStatus().name(),
                    p == null ? null : p.getId(), p == null ? null : p.getNormalizedTitle(),
                    d == null ? null : d.getScore(), d == null ? null : d.getReasons(),
                    d == null ? null : d.getDecidedAt());
        });
    }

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
