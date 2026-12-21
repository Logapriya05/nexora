-- NEXORA Phase 2: re-running a failed import without uploading the file again.
ALTER TABLE ingestion_jobs
    ADD COLUMN retry_of_job_id BIGINT REFERENCES ingestion_jobs (id),
    ADD COLUMN attempt         INT     NOT NULL DEFAULT 1,
    ADD COLUMN retryable       BOOLEAN NOT NULL DEFAULT FALSE,
    ADD CONSTRAINT ck_ingestion_jobs_attempt CHECK (attempt >= 1),
    -- A job can be retried once; the retry is then the one to retry again.
    ADD CONSTRAINT uq_ingestion_jobs_retry_of UNIQUE (retry_of_job_id);

-- The uploaded file, kept only while its job is running or can still be retried.
CREATE TABLE ingestion_payloads (
    job_id  BIGINT PRIMARY KEY REFERENCES ingestion_jobs (id) ON DELETE CASCADE,
    content BYTEA NOT NULL
);
