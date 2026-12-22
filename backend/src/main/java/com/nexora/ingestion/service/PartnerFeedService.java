package com.nexora.ingestion.service;

import com.nexora.common.api.ResourceNotFoundException;
import com.nexora.identity.service.CurrentUser;
import com.nexora.ingestion.domain.IngestionError;
import com.nexora.ingestion.domain.IngestionJob;
import com.nexora.ingestion.domain.IngestionJobRepository;
import com.nexora.source.domain.Source;
import com.nexora.source.domain.SourceRepository;
import java.util.List;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Imports by a partner, limited to the sources they own. Someone else's source or job is a 404. */
@Service
public class PartnerFeedService {

    private final SourceRepository sources;
    private final IngestionJobRepository jobs;
    private final IngestionService ingestion;
    private final CurrentUser currentUser;

    public PartnerFeedService(SourceRepository sources, IngestionJobRepository jobs, IngestionService ingestion,
                              CurrentUser currentUser) {
        this.sources = sources;
        this.jobs = jobs;
        this.ingestion = ingestion;
        this.currentUser = currentUser;
    }

    @Transactional(readOnly = true)
    public List<Source> ownSources() {
        return sources.findByOwnerIdOrderByNameAsc(currentUser.requireId());
    }

    /** Always queued, so one partner's large file does not hold a request open. */
    public IngestionJob submit(long sourceId, String fileName, byte[] content) {
        sources.findByIdAndOwnerId(sourceId, currentUser.requireId())
                .orElseThrow(() -> new ResourceNotFoundException("Source", sourceId));
        return ingestion.importCsv(sourceId, fileName, content, true);
    }

    @Transactional(readOnly = true)
    public Page<IngestionJob> ownJobs(int page, int size) {
        return jobs.findByOwner(currentUser.requireId(), PageRequest.of(page, size));
    }

    @Transactional(readOnly = true)
    public IngestionJob ownJob(long jobId) {
        return jobs.findByIdAndOwner(jobId, currentUser.requireId())
                .orElseThrow(() -> new ResourceNotFoundException("Feed", jobId));
    }

    @Transactional(readOnly = true)
    public Page<IngestionError> ownErrors(long jobId, int page, int size) {
        return ingestion.listErrors(ownJob(jobId).getId(), page, size);
    }
}
