package com.nexora.ingestion.domain;

import jakarta.persistence.LockModeType;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface IngestionJobRepository extends JpaRepository<IngestionJob, Long> {

    List<IngestionJob> findByStatusAndStartedAtBefore(IngestionStatus status, Instant before);

    /** Oldest queued job of an active source; jobs another worker is taking are skipped, not waited for. */
    @Query(nativeQuery = true, value = """
            select j.* from ingestion_jobs j join sources s on s.id = j.source_id
            where j.status = 'PENDING' and s.status = 'ACTIVE'
            order by j.id
            limit 1
            for update of j skip locked
            """)
    Optional<IngestionJob> lockNextPending();

    /** SELECT ... FOR UPDATE, so two retry clicks cannot both start a job. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select j from IngestionJob j where j.id = :id")
    Optional<IngestionJob> findByIdForUpdate(@Param("id") Long id);
}
