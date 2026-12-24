package com.nexora.source.domain;

import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

public interface StoreRepository extends JpaRepository<Store, Long> {

    Optional<Store> findBySourceIdAndName(Long sourceId, String name);

    /** For filters: a store whose offers are all discontinued has nothing to show. */
    @Query("""
            select s from Store s join fetch s.source
            where exists (select 1 from Listing l where l.store = s
                          and l.availability <> com.nexora.pricing.domain.Availability.DISCONTINUED)
            order by s.name asc, s.id asc
            """)
    List<Store> findAllWithSource();
}
