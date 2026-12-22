package com.nexora.catalog.domain;

import jakarta.persistence.CascadeType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.OneToMany;
import jakarta.persistence.OrderBy;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Seller-independent identity of a product. Listings from stores point at this;
 * two variants (e.g. 128 GB vs 256 GB) are always separate canonical products.
 */
@Entity
@Table(name = "canonical_products")
public class CanonicalProduct {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "category_id", nullable = false)
    private Category category;

    @Column(nullable = false)
    private String brand;

    @Column(nullable = false)
    private String model;

    @Column(name = "normalized_title", nullable = false)
    private String normalizedTitle;

    /** Name of a picture in the frontend, or null. */
    @Column(name = "image_key")
    private String imageKey;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private ProductStatus status;

    @Column(name = "created_at", nullable = false, insertable = false, updatable = false)
    private Instant createdAt;

    @OneToMany(mappedBy = "product", cascade = CascadeType.ALL, orphanRemoval = true)
    @OrderBy("attributeKey ASC")
    private List<ProductAttribute> attributes = new ArrayList<>();

    protected CanonicalProduct() {
    }

    public CanonicalProduct(Category category, String brand, String model, String normalizedTitle,
                            Map<String, String> identityAttributes) {
        this.category = category;
        this.brand = brand;
        this.model = model;
        this.normalizedTitle = normalizedTitle;
        this.status = ProductStatus.ACTIVE;
        identityAttributes.forEach((key, value) -> attributes.add(new ProductAttribute(this, key, value)));
    }

    public Long getId() { return id; }
    public Category getCategory() { return category; }
    public String getBrand() { return brand; }
    public String getModel() { return model; }
    public String getNormalizedTitle() { return normalizedTitle; }
    public String getImageKey() { return imageKey; }
    public ProductStatus getStatus() { return status; }
    public Instant getCreatedAt() { return createdAt; }
    public List<ProductAttribute> getAttributes() { return attributes; }
}
