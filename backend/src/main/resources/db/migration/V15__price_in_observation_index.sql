-- NEXORA: the start page averages the last 30 days of every current offer. With a million prices that meant visiting the
-- table about 149,000 times only to read the price. The index now carries the price too, so the table is not needed
-- (docs/performance/README.md). It replaces the old index: still one index and still unique by listing and time.
-- Out of order after V16 to V18, which do not touch this table. The table is locked while the index is built.
ALTER TABLE price_observations
    DROP CONSTRAINT uq_price_observations_listing_time,
    ADD CONSTRAINT uq_price_observations_listing_time UNIQUE (listing_id, observed_at) INCLUDE (price);
