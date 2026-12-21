# Known limitations

Honest list of what is missing or partial. Updated as of Day 1 (2026-12-21).

## Not implemented yet (planned in the 3-day sprint)
- CSV ingestion, validation, normalization, ingestion errors and job status APIs (Day 2).
- Product matching and the review queue; the `match_decisions` and `ingestion_errors` tables do not exist yet (Day 2).
- Price history API, freshness indicator and price-change calculation (Day 2). Observations are stored but not exposed.
- Shopping lists, effective cost and the optimizer (Day 3). Tables exist; there is no code.
- OpenAPI docs and structured logging (Day 3).

## Deferred to Phase 2
- Authentication, roles and ownership checks. Day 1 uses a single seeded demo user.
- Testcontainers. PostgreSQL integration tests are opt-in with `NEXORA_IT_DB=true`.
- Redis caching (Day 3 only if a measured hot read justifies it).
- Text search uses `LIKE '%term%'`, which cannot use an index. Fine for the seed size; needs `pg_trgm` or
  full-text search and measured query plans at scale.
- Multi-currency. Prices are stored with a currency code, but the lowest-price summary assumes one currency.
- CI (GitHub Actions), deployment, rate limiting.

## Data
- All seed brands, stores, URLs (`example.invalid`) and prices are synthetic. Seed timestamps are fixed
  (1 and 15 December 2026), so they will look stale once freshness is implemented. That is intentional.
