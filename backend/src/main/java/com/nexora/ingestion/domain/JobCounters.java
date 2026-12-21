package com.nexora.ingestion.domain;

/** Running totals for one import, kept in memory and written once when the job finishes. */
public final class JobCounters {

    private int seen;
    private int succeeded;
    private int failed;
    private int duplicate;
    private int listingsCreated;
    private int observationsCreated;

    public void success(boolean listingCreated, boolean observationCreated) {
        seen++;
        succeeded++;
        if (listingCreated) {
            listingsCreated++;
        }
        if (observationCreated) {
            observationsCreated++;
        } else {
            duplicate++;
        }
    }

    public void failure() {
        seen++;
        failed++;
    }

    public int seen() { return seen; }
    public int succeeded() { return succeeded; }
    public int failed() { return failed; }
    public int duplicate() { return duplicate; }
    public int listingsCreated() { return listingsCreated; }
    public int observationsCreated() { return observationsCreated; }
}
