package com.nexora.lists.service;

import com.nexora.catalog.domain.CanonicalProduct;
import com.nexora.catalog.domain.CanonicalProductRepository;
import com.nexora.catalog.domain.ProductStatus;
import com.nexora.common.api.ConflictException;
import com.nexora.common.api.ResourceNotFoundException;
import com.nexora.identity.service.CurrentUser;
import com.nexora.lists.api.ListDtos.ItemDto;
import com.nexora.lists.api.ListDtos.ListDetailDto;
import com.nexora.lists.api.ListDtos.ListSummaryDto;
import com.nexora.lists.domain.ShoppingList;
import com.nexora.lists.domain.ShoppingListItem;
import com.nexora.lists.domain.ShoppingListRepository;
import com.nexora.pricing.domain.ListingRepository;
import com.nexora.pricing.domain.OfferSummary;
import java.time.Clock;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Shopping lists of the logged-in user.
 * Every read and write is scoped to the owner.
 */
@Service
public class ShoppingListService {

    private static final Logger log = LoggerFactory.getLogger(ShoppingListService.class);

    private final ShoppingListRepository lists;
    private final CanonicalProductRepository products;
    private final ListingRepository listings;
    private final CurrentUser currentUser;
    private final ListProperties properties;
    private final Clock clock;

    public ShoppingListService(ShoppingListRepository lists, CanonicalProductRepository products,
                               ListingRepository listings, CurrentUser currentUser, ListProperties properties, Clock clock) {
        this.lists = lists;
        this.products = products;
        this.listings = listings;
        this.currentUser = currentUser;
        this.properties = properties;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public List<ListSummaryDto> listLists() {
        return lists.findByUserIdOrderByUpdatedAtDescIdDesc(currentUser.requireId()).stream()
                .map(l -> new ListSummaryDto(l.getId(), l.getName(), l.getItems().size(), l.getCreatedAt(),
                        l.getUpdatedAt()))
                .toList();
    }

    @Transactional(readOnly = true)
    public ListDetailDto getList(long listId) {
        return toDetail(requireOwned(listId));
    }

    @Transactional
    public ListDetailDto create(String name) {
        long userId = currentUser.requireId();
        if (lists.countByUserId(userId) >= properties.maxListsPerUser()) {
            throw new ConflictException("A user can have at most " + properties.maxListsPerUser() + " lists");
        }
        ShoppingList list = lists.save(new ShoppingList(userId, name.strip(), clock.instant()));
        log.atInfo().addKeyValue("listId", list.getId()).log("Shopping list {} created", list.getId());
        return toDetail(list);
    }

    @Transactional
    public ListDetailDto rename(long listId, String name) {
        ShoppingList list = requireOwned(listId);
        list.rename(name.strip(), clock.instant());
        return toDetail(list);
    }

    @Transactional
    public void delete(long listId) {
        lists.delete(requireOwned(listId));
        log.atInfo().addKeyValue("listId", listId).log("Shopping list {} deleted", listId);
    }

    @Transactional
    public ListDetailDto addItem(long listId, long productId, int quantity) {
        // Locked, so that two requests at once cannot both pass the checks below.
        ShoppingList list = lists.findByIdAndUserIdForUpdate(listId, currentUser.requireId())
                .orElseThrow(() -> new ResourceNotFoundException("Shopping list", listId));
        CanonicalProduct product = products.findById(productId)
                .orElseThrow(() -> new ResourceNotFoundException("Product", productId));
        if (product.getStatus() != ProductStatus.ACTIVE) {
            throw new ConflictException("Product " + productId + " is " + product.getStatus()
                    + " and cannot be added to a list");
        }
        if (list.containsProduct(productId)) {
            throw new ConflictException("Product " + productId + " is already in this list; change its quantity instead");
        }
        if (list.getItems().size() >= properties.maxItemsPerList()) {
            throw new ConflictException("A list can have at most " + properties.maxItemsPerList() + " items");
        }
        list.addItem(product, quantity, clock.instant());
        lists.flush(); // assigns the item id before the response is built
        log.atInfo().addKeyValue("listId", listId).addKeyValue("productId", productId)
                .addKeyValue("quantity", quantity).log("Product {} added to list {}", productId, listId);
        return toDetail(list);
    }

    @Transactional
    public ListDetailDto updateItem(long listId, long itemId, int quantity) {
        ShoppingList list = requireOwned(listId);
        ShoppingListItem item = list.findItem(itemId)
                .orElseThrow(() -> new ResourceNotFoundException("List item", itemId));
        item.changeQuantity(quantity);
        list.touch(clock.instant());
        return toDetail(list);
    }

    @Transactional
    public ListDetailDto removeItem(long listId, long itemId) {
        ShoppingList list = requireOwned(listId);
        ShoppingListItem item = list.findItem(itemId)
                .orElseThrow(() -> new ResourceNotFoundException("List item", itemId));
        list.removeItem(item, clock.instant());
        return toDetail(list);
    }

    /** For the optimizer: the owned list with items and products loaded. */
    @Transactional(readOnly = true)
    public ShoppingList requireOwned(long listId) {
        return lists.findByIdAndUserId(listId, currentUser.requireId())
                .orElseThrow(() -> new ResourceNotFoundException("Shopping list", listId));
    }

    private ListDetailDto toDetail(ShoppingList list) {
        List<Long> productIds = list.getItems().stream().map(i -> i.getProduct().getId()).toList();
        Map<Long, OfferSummary> offers = productIds.isEmpty() ? Map.of()
                : listings.summarizeInStockOffers(productIds).stream()
                        .collect(Collectors.toMap(OfferSummary::productId, Function.identity()));
        List<ItemDto> items = list.getItems().stream().map(item -> {
            CanonicalProduct p = item.getProduct();
            OfferSummary o = offers.get(p.getId());
            return new ItemDto(item.getId(), p.getId(), p.getBrand(), p.getModel(), p.getNormalizedTitle(),
                    p.getStatus().name(), item.getQuantity(), o == null ? 0 : o.inStockOfferCount(),
                    o == null ? null : o.lowestPrice(), o == null ? null : o.currency(), p.getImageKey());
        }).toList();
        return new ListDetailDto(list.getId(), list.getName(), list.getCreatedAt(), list.getUpdatedAt(), items);
    }
}
