package com.nexora.source.domain;

import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface SourceProductRepository extends JpaRepository<SourceProduct, Long> {

    /** The ingestion idempotency key: unique (source_id, external_product_id). */
    Optional<SourceProduct> findBySourceIdAndExternalProductId(Long sourceId, String externalProductId);
}
