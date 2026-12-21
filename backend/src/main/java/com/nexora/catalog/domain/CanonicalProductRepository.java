package com.nexora.catalog.domain;

import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface CanonicalProductRepository
        extends JpaRepository<CanonicalProduct, Long>, JpaSpecificationExecutor<CanonicalProduct> {

    /** Detail view: load category and attributes in one round trip instead of lazy N+1 loads. */
    @EntityGraph(attributePaths = {"category", "attributes"})
    Optional<CanonicalProduct> findWithDetailsById(Long id);

    /**
     * Matching candidates: same brand (case-insensitive), attributes loaded in the same query. Written out because
     * a derived "IgnoreCase" query compares upper(brand), which cannot use the index on lower(brand).
     */
    @EntityGraph(attributePaths = {"attributes"})
    @Query("select p from CanonicalProduct p where lower(p.brand) = lower(:brand) and p.status = :status")
    List<CanonicalProduct> findCandidatesByBrand(@Param("brand") String brand, @Param("status") ProductStatus status);
}
