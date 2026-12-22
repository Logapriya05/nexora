-- NEXORA: sources that are fetched over the network, and ingestion_jobs as the job queue.

-- Which fetcher reads this source. NULL: the source only receives uploaded files.
ALTER TABLE sources ADD COLUMN fetcher VARCHAR(40);

-- FILE: the uploaded file is in ingestion_payloads. FETCH: the worker reads the source itself.
ALTER TABLE ingestion_jobs
    ADD COLUMN kind VARCHAR(10) NOT NULL DEFAULT 'FILE',
    ADD CONSTRAINT ck_ingestion_jobs_kind CHECK (kind IN ('FILE', 'FETCH'));

-- The worker takes the oldest PENDING job.
CREATE INDEX ix_ingestion_jobs_pending ON ingestion_jobs (id) WHERE status = 'PENDING';

-- Fetching one source twice at the same time is only waste, so the database allows one at a time.
CREATE UNIQUE INDEX uq_ingestion_jobs_active_fetch ON ingestion_jobs (source_id)
    WHERE kind = 'FETCH' AND status IN ('PENDING', 'RUNNING');
