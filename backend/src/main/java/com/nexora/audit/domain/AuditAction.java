package com.nexora.audit.domain;

/** Stored by name; the entity type says what entity_id points to. */
public enum AuditAction {
    MATCH_APPROVED(EntityType.LISTING),
    MATCH_REJECTED(EntityType.LISTING),
    SOURCE_CREATED(EntityType.SOURCE),
    SOURCE_PAUSED(EntityType.SOURCE),
    SOURCE_RESUMED(EntityType.SOURCE),
    IMPORT_STARTED(EntityType.INGESTION_JOB),
    IMPORT_RETRIED(EntityType.INGESTION_JOB);

    public enum EntityType { LISTING, SOURCE, INGESTION_JOB }

    private final EntityType entityType;

    AuditAction(EntityType entityType) {
        this.entityType = entityType;
    }

    public EntityType entityType() {
        return entityType;
    }
}
