-- NEXORA Phase 2: indexes chosen from EXPLAIN ANALYZE on 100,000 listings (docs/performance/README.md).

-- pg_trgm ships with PostgreSQL. It lets LIKE '%term%' use an index (search terms of three or more letters).
CREATE EXTENSION IF NOT EXISTS pg_trgm;

-- One index per table covers "title OR brand OR model contains the term". lower() must match the query.
CREATE INDEX ix_canonical_products_search ON canonical_products
    USING gin (lower(normalized_title) gin_trgm_ops, lower(brand) gin_trgm_ops, lower(model) gin_trgm_ops);
-- fastupdate = off: by default new entries wait in an unsorted list that every search has to scan, and after an
-- import that made listing search about eight times slower.
CREATE INDEX ix_listings_search ON listings
    USING gin (lower(title) gin_trgm_ops, lower(brand) gin_trgm_ops) WITH (fastupdate = off);

-- The default sort orders: a page is read from the index instead of sorting the whole table.
CREATE INDEX ix_canonical_products_sort ON canonical_products (brand, model, id);
CREATE INDEX ix_listings_price ON listings (current_price, id);
