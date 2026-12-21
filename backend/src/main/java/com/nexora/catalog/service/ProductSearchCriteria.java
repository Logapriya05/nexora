package com.nexora.catalog.service;

/** Optional filters for product search. Blank values mean "no filter". */
public record ProductSearchCriteria(String query, String categorySlug, String brand) {
}
