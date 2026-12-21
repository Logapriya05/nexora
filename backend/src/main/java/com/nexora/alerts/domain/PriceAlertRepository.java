package com.nexora.alerts.domain;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface PriceAlertRepository extends JpaRepository<PriceAlert, Long> {

    /** The product's cheapest offer that a buyer could use now, and the observation that set its price. */
    interface BestOffer {
        Long getObservationId();

        BigDecimal getPrice();
    }

    @EntityGraph(attributePaths = "product")
    List<PriceAlert> findByUserIdOrderByIdDesc(Long userId);

    @EntityGraph(attributePaths = "product")
    Optional<PriceAlert> findByIdAndUserId(Long id, Long userId);

    boolean existsByUserIdAndProductIdAndConditionType(Long userId, Long productId, AlertCondition conditionType);

    long countByUserId(Long userId);

    /**
     * Price changes and alert changes of one product take turns until commit. Locking the alerts would not be
     * enough: an alert being created or resumed is not among them, and would miss the price being saved.
     * NO KEY UPDATE does not block listings or list items that only reference the product.
     */
    @Query(nativeQuery = true, value = "select id from canonical_products where id = :productId for no key update")
    Long lockProduct(@Param("productId") Long productId);

    @Query("select a.product.id from PriceAlert a where a.id = :id and a.userId = :userId")
    Optional<Long> findProductId(@Param("id") Long id, @Param("userId") Long userId);

    @Query("select a from PriceAlert a where a.product.id = :productId and a.active = true order by a.id")
    List<PriceAlert> findActiveByProductId(@Param("productId") Long productId);

    /** Matched, in stock and not stale. A stale price must not be announced as current. */
    @Query(nativeQuery = true, value = """
            select o.id as "observationId", l.current_price as "price"
            from listings l
            join price_observations o on o.listing_id = l.id and o.observed_at = l.last_observed_at
            where l.canonical_product_id = :productId
              and l.match_status = 'MATCHED'
              and l.availability = 'IN_STOCK'
              and l.currency = :currency
              and l.last_observed_at >= :notBefore
            order by l.current_price, l.id
            limit 1
            """)
    Optional<BestOffer> findBestOffer(@Param("productId") Long productId, @Param("currency") String currency,
                                      @Param("notBefore") Instant notBefore);

    /** Returns 0 if this observation was already delivered for this alert. */
    @Modifying
    @Query(nativeQuery = true, value = """
            insert into alert_deliveries (alert_id, observation_id, target_price, delivered_at)
            values (:alertId, :observationId, :targetPrice, :now)
            on conflict (alert_id, observation_id) do nothing
            """)
    int deliver(@Param("alertId") Long alertId, @Param("observationId") Long observationId,
                @Param("targetPrice") BigDecimal targetPrice, @Param("now") Instant now);
}
