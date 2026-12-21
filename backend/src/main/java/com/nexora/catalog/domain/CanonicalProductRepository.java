package com.nexora.catalog.domain;

import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;

public interface CanonicalProductRepository
        extends JpaRepository<CanonicalProduct, Long>, JpaSpecificationExecutor<CanonicalProduct> {

    /** Detail view: load category and attributes in one round trip instead of lazy N+1 loads. */
    @EntityGraph(attributePaths = {"category", "attributes"})
    Optional<CanonicalProduct> findWithDetailsById(Long id);

    /** Matching candidates: same brand (case-insensitive), attributes loaded in the same query. */
    @EntityGraph(attributePaths = {"attributes"})
    List<CanonicalProduct> findByBrandIgnoreCaseAndStatus(String brand, ProductStatus status);
}
