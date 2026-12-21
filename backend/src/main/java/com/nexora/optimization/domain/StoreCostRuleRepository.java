package com.nexora.optimization.domain;

import java.util.Collection;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface StoreCostRuleRepository extends JpaRepository<StoreCostRule, Long> {

    List<StoreCostRule> findByStoreIdIn(Collection<Long> storeIds);
}
