package com.nexora.pricing.domain;

import jakarta.persistence.LockModeType;
import jakarta.persistence.QueryHint;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.jpa.repository.QueryHints;
import org.springframework.data.repository.query.Param;

public interface ListingRepository extends JpaRepository<Listing, Long>, JpaSpecificationExecutor<Listing> {

    /** SELECT ... FOR UPDATE: an import and a reviewer's decision about the same listing cannot overwrite each other. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select l from Listing l where l.sourceProduct.id = :sourceProductId")
    Optional<Listing> findBySourceProductIdForUpdate(@Param("sourceProductId") Long sourceProductId);

    /** SELECT ... FOR UPDATE: a second reviewer waits here, then sees the first one's decision. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select l from Listing l where l.id = :id")
    Optional<Listing> findByIdForUpdate(@Param("id") Long id);

    /** Listings of a brand that had no product, locked in id order so that two transactions cannot wait for each other. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("""
            select l from Listing l
            where l.matchStatus = com.nexora.pricing.domain.MatchStatus.PENDING
              and (lower(l.brand) = lower(:brand) or function('nexora_brand_key', l.brand) = :brandKey)
            order by l.id
            """)
    List<Listing> findPendingByBrandForUpdate(@Param("brand") String brand, @Param("brandKey") String brandKey, Pageable limit);

    /**
     * Other listings with a barcode whose product was just decided: undecided ones, and those of the product that lost the
     * barcode. Listings another transaction is deciding on are skipped, so nobody waits for each other.
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @QueryHints(@QueryHint(name = "jakarta.persistence.lock.timeout", value = "-2")) // SKIP LOCKED
    @Query("""
            select l from Listing l
            where l.barcode = :barcode and l.id <> :exceptId
              and (l.matchStatus in (com.nexora.pricing.domain.MatchStatus.PENDING, com.nexora.pricing.domain.MatchStatus.NEEDS_REVIEW)
                   or l.canonicalProduct.id = :previousProductId)
            order by l.id
            """)
    List<Listing> findByBarcodeForUpdate(@Param("barcode") String barcode, @Param("exceptId") Long exceptId,
                                         @Param("previousProductId") Long previousProductId, Pageable limit);

    /** Listing search: store and source are fetched with the page (no N+1). */
    @Override
    @EntityGraph(attributePaths = {"store", "store.source"})
    Page<Listing> findAll(Specification<Listing> spec, Pageable pageable);

    @Query("""
            select l from Listing l
              join fetch l.store s
              join fetch s.source
            where l.id = :id
            """)
    Optional<Listing> findWithStoreById(@Param("id") Long id);

    /** Matched listings for one product, with store and source fetched in the same query. */
    @Query("""
            select l from Listing l
              join fetch l.store s
              join fetch s.source
            where l.canonicalProduct.id = :productId
              and l.matchStatus = com.nexora.pricing.domain.MatchStatus.MATCHED
            order by l.currentPrice asc, l.id asc
            """)
    List<Listing> findMatchedByProductId(@Param("productId") Long productId);

    /**
     * One grouped query for a whole page of products, so the search endpoint does not
     * issue one price query per product (N+1). Only in-stock matched offers count.
     */
    @Query("""
            select new com.nexora.pricing.domain.OfferSummary(
                     l.canonicalProduct.id, count(l), min(l.currentPrice), max(l.currentPrice), max(l.currency))
            from Listing l
            where l.canonicalProduct.id in :productIds
              and l.matchStatus = com.nexora.pricing.domain.MatchStatus.MATCHED
              and l.availability = com.nexora.pricing.domain.Availability.IN_STOCK
            group by l.canonicalProduct.id
            """)
    List<OfferSummary> summarizeInStockOffers(@Param("productIds") Collection<Long> productIds);

    /** Matched listings for a set of products (the optimizer's input), with store and source in one query. */
    @Query("""
            select l from Listing l
              join fetch l.store s
              join fetch s.source
            where l.canonicalProduct.id in :productIds
              and l.matchStatus = com.nexora.pricing.domain.MatchStatus.MATCHED
            """)
    List<Listing> findMatchedByProductIdIn(@Param("productIds") Collection<Long> productIds);
}
