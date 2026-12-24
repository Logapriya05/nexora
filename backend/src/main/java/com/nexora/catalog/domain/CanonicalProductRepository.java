package com.nexora.catalog.domain;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Page;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface CanonicalProductRepository
        extends JpaRepository<CanonicalProduct, Long>, JpaSpecificationExecutor<CanonicalProduct> {

    interface AttributeValue {
        String getKey();

        String getValue();
    }

    interface CategoryProducts {
        Long getCategoryId();

        Long getActive();
    }

    /** Categories that have or had products, with how many of them are still active. */
    @Query("""
            select p.category.id as categoryId,
                   sum(case when p.status = com.nexora.catalog.domain.ProductStatus.ACTIVE then 1L else 0L end) as active
            from CanonicalProduct p group by p.category.id
            """)
    List<CategoryProducts> countActiveByCategory();

    /**
     * Held until the transaction ends: people creating products of one brand take turns, so the second one sees the
     * product of the first. There is no unique constraint because spelling differences are resolved in Java.
     */
    @Query(value = "select 1 from (select pg_advisory_xact_lock(hashtext('product-brand:' || :brand))) locked",
            nativeQuery = true)
    int lockBrand(@Param("brand") String brand);

    @Query("""
            select a.attributeKey as key, a.normalizedValue as value from ProductAttribute a
            where a.product.status = com.nexora.catalog.domain.ProductStatus.ACTIVE
            group by a.attributeKey, a.normalizedValue
            order by count(a) desc, a.attributeKey, a.normalizedValue
            """)
    List<AttributeValue> findCommonAttributes(Pageable limit);

    /** Product search: the categories are fetched with the page, not one by one. */
    @Override
    @EntityGraph(attributePaths = "category")
    Page<CanonicalProduct> findAll(Specification<CanonicalProduct> spec, Pageable pageable);

    /** The attributes of one page of products in one query. */
    @Query("select a from ProductAttribute a where a.product.id in :productIds order by a.attributeKey")
    List<ProductAttribute> findAttributes(@Param("productIds") Collection<Long> productIds);

    /** Detail view: load category and attributes in one round trip instead of lazy N+1 loads. */
    @EntityGraph(attributePaths = {"category", "attributes"})
    Optional<CanonicalProduct> findWithDetailsById(Long id);

    /** Several products can have the same title; the oldest comes first. */
    @EntityGraph(attributePaths = "attributes")
    List<CanonicalProduct> findByNormalizedTitleInAndStatusOrderById(Collection<String> titles, ProductStatus status);

    /**
     * Matching candidates: products whose maker has one of these keys (V20__brand_key.sql) or exactly this lower-case name,
     * attributes loaded in the same query. Both comparisons have an index.
     */
    @EntityGraph(attributePaths = {"attributes"})
    @Query("""
            select p from CanonicalProduct p
            where (function('nexora_brand_key', p.brand) in :brandKeys or lower(p.brand) = :brand) and p.status = :status
            """)
    List<CanonicalProduct> findCandidatesByBrand(@Param("brandKeys") Collection<String> brandKeys, @Param("brand") String brand,
                                                 @Param("status") ProductStatus status);
}
