package com.nexora.ingestion.domain;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

public interface IngestionErrorRepository extends JpaRepository<IngestionError, Long> {

    Page<IngestionError> findByJobId(Long jobId, Pageable pageable);
}
