package com.nexora.catalog.domain;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

public interface ProductBarcodeRepository extends Repository<ProductBarcode, String> {

    List<ProductBarcode> findByProductIdIn(Collection<Long> productIds);

    @Query(value = "select canonical_product_id from product_barcodes where barcode = :barcode", nativeQuery = true)
    Optional<Long> findOwner(@Param("barcode") String barcode);

    /** Waits for another transaction that adds the same barcode. Returns 0 if the barcode has an owner already. */
    @Modifying
    @Query(value = """
            insert into product_barcodes (barcode, canonical_product_id) values (:barcode, :productId)
            on conflict (barcode) do nothing
            """, nativeQuery = true)
    int addIfFree(@Param("barcode") String barcode, @Param("productId") Long productId);

    @Modifying
    @Query(value = """
            insert into product_barcodes (barcode, canonical_product_id) values (:barcode, :productId)
            on conflict (barcode) do update set canonical_product_id = excluded.canonical_product_id
            """, nativeQuery = true)
    void moveTo(@Param("barcode") String barcode, @Param("productId") Long productId);
}
