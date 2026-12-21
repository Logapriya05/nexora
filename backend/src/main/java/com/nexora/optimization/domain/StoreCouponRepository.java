package com.nexora.optimization.domain;

import java.util.Collection;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface StoreCouponRepository extends JpaRepository<StoreCoupon, Long> {

    List<StoreCoupon> findByStoreIdInOrderByStoreIdAscCodeAsc(Collection<Long> storeIds);
}
