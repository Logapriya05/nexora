package com.nexora.ingestion.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.nexora.support.PostgresIntegrationTest;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;

/** The files of failed imports are kept for a retry, but not forever. */
@PostgresIntegrationTest
@Transactional
class FileRetentionIT {

    @Autowired
    IngestionWorker worker;

    @Autowired
    JdbcTemplate jdbc;

    @Test
    void onlyOldFilesOfFinishedJobsAreDeletedAndTheirJobsCannotBeRetried() {
        long old = jobWithFile("FAILED", "31 days");
        long recent = jobWithFile("FAILED", "29 days");
        long waiting = jobWithFile("PENDING", null);

        worker.deleteOldFiles();

        assertThat(hasFile(old)).isFalse();
        assertThat(hasFile(recent)).isTrue();
        assertThat(hasFile(waiting)).isTrue();
        assertThat(jdbc.queryForObject("select retryable from ingestion_jobs where id = ?", Boolean.class, old)).isFalse();
        assertThat(jdbc.queryForObject("select retryable from ingestion_jobs where id = ?", Boolean.class, recent)).isTrue();
    }

    private long jobWithFile(String status, String age) {
        Long job = jdbc.queryForObject("insert into ingestion_jobs (source_id, status, retryable, completed_at)"
                + " values ((select min(id) from sources), ?, ? = 'FAILED', now() - ?::interval) returning id", Long.class, status, status, age);
        jdbc.update("insert into ingestion_payloads (job_id, content) values (?, 'x'::bytea)", job);
        return job;
    }

    private boolean hasFile(long job) {
        return jdbc.queryForObject("select exists (select 1 from ingestion_payloads where job_id = ?)", Boolean.class, job);
    }
}
