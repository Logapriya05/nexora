# Known limitations

Honest list of what is missing or partial. Updated as of Day 2 (2026-12-21).

## Not implemented yet (planned in the 3-day sprint)
- Shopping lists, effective cost and the optimizer (Day 3). Tables exist; there is no code.
- OpenAPI docs and structured logging (Day 3).

## Day 2 scope limits
- Imports run synchronously inside the HTTP request (max 5,000 rows / 5 MB). No background worker, pause/resume or
  automatic retry with backoff: "retry" means re-uploading the file, which is idempotent. A crash leaves a job RUNNING.
- `attempt_count` on ingestion errors is always 1 (no automatic retries yet).
- Only CSV has an adapter. Partner feeds and public APIs would implement `SourceRecordAdapter` (Phase 2).
- Matching is rule-based (`rules-v1`) with a small hard-coded brand alias list. Unmatched listings are never turned
  into new canonical products automatically; creating products is not exposed in the API yet.
- The review queue is API-only; the UI shows match status and lets you filter by it, but has no approve/reject buttons.
- A reviewer's REJECTED listing is matched again only if its title or identity attributes change in a later import.
- Admin endpoints (`/api/v1/admin/**`) are unauthenticated. Reviews are attributed to the seeded demo user.
- Only `INR` prices are accepted.
- The product search "lowest price" still includes AGING/STALE offers; offers carry a freshness badge instead.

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
  (1 and 15 December 2026), so seed offers show as AGING and then STALE. That is intentional.
- `samples/demo-prices.csv` is synthetic too and is meant for source 2 (`Demo CSV Feed (synthetic)`, type MOCK),
  so its listings are labelled synthetic. Its timestamps are 14 to 21 December 2026.
