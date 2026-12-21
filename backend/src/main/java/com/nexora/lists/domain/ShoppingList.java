package com.nexora.lists.domain;

import com.nexora.catalog.domain.CanonicalProduct;
import jakarta.persistence.CascadeType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.OneToMany;
import jakarta.persistence.OrderBy;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/** A user's shopping list. Items are owned by the list and deleted with it. */
@Entity
@Table(name = "shopping_lists")
public class ShoppingList {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "user_id", nullable = false)
    private Long userId;

    @Column(nullable = false)
    private String name;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    @OneToMany(mappedBy = "list", cascade = CascadeType.ALL, orphanRemoval = true)
    @OrderBy("id ASC")
    private List<ShoppingListItem> items = new ArrayList<>();

    protected ShoppingList() {
    }

    public ShoppingList(long userId, String name, Instant now) {
        this.userId = userId;
        this.name = name;
        this.createdAt = now;
        this.updatedAt = now;
    }

    public void rename(String name, Instant now) {
        this.name = name;
        this.updatedAt = now;
    }

    public Optional<ShoppingListItem> findItem(long itemId) {
        return items.stream().filter(i -> i.getId() != null && i.getId() == itemId).findFirst();
    }

    public boolean containsProduct(long productId) {
        return items.stream().anyMatch(i -> i.getProduct().getId() == productId);
    }

    public ShoppingListItem addItem(CanonicalProduct product, int quantity, Instant now) {
        ShoppingListItem item = new ShoppingListItem(this, product, quantity);
        items.add(item);
        this.updatedAt = now;
        return item;
    }

    public void removeItem(ShoppingListItem item, Instant now) {
        items.remove(item);
        this.updatedAt = now;
    }

    public void touch(Instant now) {
        this.updatedAt = now;
    }

    public Long getId() { return id; }
    public Long getUserId() { return userId; }
    public String getName() { return name; }
    public Instant getCreatedAt() { return createdAt; }
    public Instant getUpdatedAt() { return updatedAt; }
    public List<ShoppingListItem> getItems() { return items; }
}
