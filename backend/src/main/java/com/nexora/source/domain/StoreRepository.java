package com.nexora.source.domain;

import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

public interface StoreRepository extends JpaRepository<Store, Long> {

    Optional<Store> findBySourceIdAndName(Long sourceId, String name);

    @Query("select s from Store s join fetch s.source order by s.name asc, s.id asc")
    List<Store> findAllWithSource();
}
