package com.nexora.audit.domain;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;

public interface AuditEventRepository extends JpaRepository<AuditEvent, Long>, JpaSpecificationExecutor<AuditEvent> {

    /** The actor is fetched with the page (no N+1). */
    @Override
    @EntityGraph(attributePaths = "actor")
    Page<AuditEvent> findAll(Specification<AuditEvent> spec, Pageable pageable);
}
