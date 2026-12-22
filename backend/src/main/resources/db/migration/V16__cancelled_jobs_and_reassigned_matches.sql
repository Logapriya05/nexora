-- A queued import can be cancelled before the worker takes it.
ALTER TABLE ingestion_jobs
    DROP CONSTRAINT ck_ingestion_jobs_status,
    ADD CONSTRAINT ck_ingestion_jobs_status
        CHECK (status IN ('PENDING', 'RUNNING', 'COMPLETED', 'PARTIALLY_FAILED', 'FAILED', 'CANCELLED'));

-- A reviewer can move a decided listing to another product. The earlier decision stays; this adds a row.
ALTER TABLE match_decisions
    DROP CONSTRAINT ck_match_decisions_decision,
    ADD CONSTRAINT ck_match_decisions_decision
        CHECK (decision IN ('AUTO_MATCHED', 'NEEDS_REVIEW', 'NO_CANDIDATE', 'APPROVED', 'REJECTED', 'REASSIGNED')),
    DROP CONSTRAINT ck_match_decisions_reviewer,
    ADD CONSTRAINT ck_match_decisions_reviewer
        CHECK (decision NOT IN ('APPROVED', 'REJECTED', 'REASSIGNED') OR reviewer_id IS NOT NULL);
