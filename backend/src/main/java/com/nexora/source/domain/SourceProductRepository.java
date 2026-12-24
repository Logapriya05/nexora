package com.nexora.source.domain;

import jakarta.persistence.LockModeType;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface SourceProductRepository extends JpaRepository<SourceProduct, Long> {

    /**
     * The ingestion idempotency key: unique (source_id, external_product_id). SELECT ... FOR UPDATE: a second import of
     * the same listing waits here, then sees what the first one stored.
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select p from SourceProduct p where p.source.id = :sourceId and p.externalProductId = :externalProductId")
    Optional<SourceProduct> findForUpdate(@Param("sourceId") Long sourceId, @Param("externalProductId") String externalProductId);
}
