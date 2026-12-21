package com.nexora.source.domain;

import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface SourceRepository extends JpaRepository<Source, Long> {

    List<Source> findAllByOrderByNameAsc();

    Optional<Source> findByNameIgnoreCase(String name);
}
