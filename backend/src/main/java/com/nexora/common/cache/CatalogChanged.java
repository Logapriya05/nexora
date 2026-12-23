package com.nexora.common.cache;

/** Published inside the transaction that changed products or offers; the cache reacts after the commit. */
public record CatalogChanged() {
}
