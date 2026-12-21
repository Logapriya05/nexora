package com.nexora.lists.api;

import com.nexora.lists.api.ListDtos.AddItemRequest;
import com.nexora.lists.api.ListDtos.CreateListRequest;
import com.nexora.lists.api.ListDtos.ListDetailDto;
import com.nexora.lists.api.ListDtos.ListSummaryDto;
import com.nexora.lists.api.ListDtos.RenameListRequest;
import com.nexora.lists.api.ListDtos.UpdateItemRequest;
import com.nexora.lists.service.ShoppingListService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Min;
import java.net.URI;
import java.util.List;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@Tag(name = "Shopping lists", description = "Lists of canonical products for the current (demo) user")
@RestController
@RequestMapping("/api/v1/shopping-lists")
public class ShoppingListController {

    private final ShoppingListService service;

    public ShoppingListController(ShoppingListService service) {
        this.service = service;
    }

    @GetMapping
    public List<ListSummaryDto> list() {
        return service.listLists();
    }

    @PostMapping
    public ResponseEntity<ListDetailDto> create(@Valid @RequestBody CreateListRequest request) {
        ListDetailDto created = service.create(request.name());
        return ResponseEntity.created(URI.create("/api/v1/shopping-lists/" + created.id())).body(created);
    }

    @GetMapping("/{listId}")
    public ListDetailDto get(@PathVariable @Min(1) Long listId) {
        return service.getList(listId);
    }

    @PatchMapping("/{listId}")
    public ListDetailDto rename(@PathVariable @Min(1) Long listId, @Valid @RequestBody RenameListRequest request) {
        return service.rename(listId, request.name());
    }

    @DeleteMapping("/{listId}")
    public ResponseEntity<Void> delete(@PathVariable @Min(1) Long listId) {
        service.delete(listId);
        return ResponseEntity.noContent().build();
    }

    @Operation(summary = "Add a canonical product; 409 if it is already in the list")
    @PostMapping("/{listId}/items")
    public ResponseEntity<ListDetailDto> addItem(@PathVariable @Min(1) Long listId,
                                                 @Valid @RequestBody AddItemRequest request) {
        ListDetailDto list = service.addItem(listId, request.productId(), request.quantity());
        return ResponseEntity.status(201).body(list);
    }

    @PatchMapping("/{listId}/items/{itemId}")
    public ListDetailDto updateItem(@PathVariable @Min(1) Long listId, @PathVariable @Min(1) Long itemId,
                                    @Valid @RequestBody UpdateItemRequest request) {
        return service.updateItem(listId, itemId, request.quantity());
    }

    @DeleteMapping("/{listId}/items/{itemId}")
    public ListDetailDto removeItem(@PathVariable @Min(1) Long listId, @PathVariable @Min(1) Long itemId) {
        return service.removeItem(listId, itemId);
    }
}
