package com.nexora.ingestion.service;

/** Published inside the transaction that saved a waiting job. */
record JobQueued(long jobId, long sourceId) {
}
