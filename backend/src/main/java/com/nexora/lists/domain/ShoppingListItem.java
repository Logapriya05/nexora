package com.nexora.lists.domain;

import com.nexora.catalog.domain.CanonicalProduct;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

/** A canonical product (never a raw listing) and a quantity. One row per product per list. */
@Entity
@Table(name = "shopping_list_items")
public class ShoppingListItem {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "list_id", nullable = false)
    private ShoppingList list;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "canonical_product_id", nullable = false)
    private CanonicalProduct product;

    @Column(nullable = false)
    private int quantity;

    protected ShoppingListItem() {
    }

    ShoppingListItem(ShoppingList list, CanonicalProduct product, int quantity) {
        this.list = list;
        this.product = product;
        this.quantity = quantity;
    }

    public void changeQuantity(int quantity) {
        this.quantity = quantity;
    }

    public Long getId() { return id; }
    public ShoppingList getList() { return list; }
    public CanonicalProduct getProduct() { return product; }
    public int getQuantity() { return quantity; }
}
