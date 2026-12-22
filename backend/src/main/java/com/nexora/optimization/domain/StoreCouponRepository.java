package com.nexora.optimization.domain;

import java.util.Collection;
import java.util.List;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;

public interface StoreCouponRepository extends JpaRepository<StoreCoupon, Long> {

    /** The products of limited coupons come with the same query. */
    @EntityGraph(attributePaths = "productIds")
    List<StoreCoupon> findByStoreIdInOrderByStoreIdAscCodeAsc(Collection<Long> storeIds);
}
