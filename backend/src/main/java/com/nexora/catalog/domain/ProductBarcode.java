package com.nexora.catalog.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/** A barcode that a reviewer's decision tied to a product. Written only by {@link ProductBarcodeRepository}. */
@Entity
@Table(name = "product_barcodes")
public class ProductBarcode {

    @Id
    private String barcode;

    @Column(name = "canonical_product_id", nullable = false)
    private Long productId;

    protected ProductBarcode() {
    }

    public String getBarcode() { return barcode; }
    public Long getProductId() { return productId; }
}
