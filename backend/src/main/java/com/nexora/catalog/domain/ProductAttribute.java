package com.nexora.catalog.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

@Entity
@Table(name = "product_attributes")
public class ProductAttribute {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "canonical_product_id", nullable = false)
    private CanonicalProduct product;

    @Column(name = "attribute_key", nullable = false)
    private String attributeKey;

    @Column(name = "normalized_value", nullable = false)
    private String normalizedValue;

    protected ProductAttribute() {
    }

    ProductAttribute(CanonicalProduct product, String attributeKey, String normalizedValue) {
        this.product = product;
        this.attributeKey = attributeKey;
        this.normalizedValue = normalizedValue;
    }

    public Long getId() { return id; }
    public CanonicalProduct getProduct() { return product; }
    public String getAttributeKey() { return attributeKey; }
    public String getNormalizedValue() { return normalizedValue; }
}
