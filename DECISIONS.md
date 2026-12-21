# Architecture decisions

Format: context, decision, alternatives, consequences.

## D1. Modular monolith with package-per-module (2026-12-21)
- **Context:** One developer, a 3-day MVP, an 8 GB laptop. The spec lists ten modules.
- **Decision:** One Spring Boot app. Each module is a top-level package
  (`catalog`, `source`, `pricing`, later `ingestion`, `matching`, `lists`, `optimization`),
  each with `domain` (entities, repositories), `service` and `api` (controllers, DTOs) subpackages.
- **Alternatives:** Microservices (network calls, distributed transactions, more RAM; no benefit at this size).
  Maven multi-module (stronger compile-time boundaries, more build overhead).
- **Consequences:** Ingestion can save a listing and its price observation in one database transaction.
  Module boundaries are enforced by convention only; ArchUnit can check them in Phase 2.

## D2. Flyway owns the schema; Hibernate only validates (2026-12-21)
- **Context:** Schema changes must be reviewable and repeatable.
- **Decision:** SQL migrations in `db/migration`; `spring.jpa.hibernate.ddl-auto=validate`.
- **Alternatives:** `ddl-auto=update` (silent, unreviewable, cannot express check constraints well).
- **Consequences:** Startup fails fast if an entity and the table disagree.

## D3. Demo seed is a separate Flyway location (2026-12-21)
- **Context:** Demos need deterministic data, but synthetic prices must not leak into a real database.
- **Decision:** `db/seed/V100__demo_seed.sql`, included by default through `NEXORA_FLYWAY_LOCATIONS`.
  The seed's source has type `MOCK`, and every listing DTO carries `synthetic: true` for it.
- **Alternatives:** A `CommandLineRunner` seeder (Java code, harder to read); seed inside V1 (cannot be turned off).
- **Consequences:** Removing `classpath:db/seed` from the locations gives an empty catalog.
  Real migrations must stay below V100 or be renumbered if this grows.

## D4. Money as NUMERIC(12,2) / BigDecimal (2026-12-21)
- **Context:** Floating point cannot represent 0.10 exactly; price sums would drift.
- **Decision:** `NUMERIC(12,2)` columns, `BigDecimal` in Java, a `currency CHAR(3)` next to every amount.
- **Consequences:** Arithmetic must use `BigDecimal` with explicit rounding (Day 2–3). The frontend only formats.

## D5. Listing.canonical_product_id is nullable, plus an explicit match_status (2026-12-21)
- **Context:** Similar titles are not proof of the same product (128 GB vs 256 GB).
- **Decision:** A listing exists before it is matched. `match_status` is `PENDING`, `MATCHED`,
  `NEEDS_REVIEW` or `REJECTED`; a check constraint requires a product when `MATCHED`.
  Only `MATCHED` listings are shown under a product.
- **Consequences:** Uncertain listings are stored, not dropped and not guessed. The seed includes one
  (`Novatek X2 Smartphone Black`, no storage size) to demonstrate this.

## D6. Day 1 uses a seeded demo user instead of authentication (2026-12-21)
- **Context:** The spec allows "users (or a demo-user approach)" for Day 1; catalog reads are public.
- **Decision:** `users` table with one seeded demo user. No Spring Security yet.
- **Alternatives:** JWT auth now (time taken from the core ingestion/matching work).
- **Consequences:** Shopping lists (Day 3) attach to the demo user. Real authentication, roles and
  ownership checks are listed in known limitations for Phase 2.

## D7. Specifications for search; grouped query for prices (2026-12-21)
- **Context:** Search has optional filters; result rows need the lowest price.
- **Decision:** JPA `Specification`s add a WHERE clause only for filters that are present. The lowest
  in-stock price for a page of products comes from one `GROUP BY` query (no N+1).
- **Alternatives:** `(:p IS NULL OR col = :p)` JPQL (one plan for every combination, PostgreSQL null-type issues);
  full-text search (not needed for a small catalog yet).
- **Consequences:** `LIKE '%term%'` cannot use a B-tree index. Acceptable for the seed size; revisit with
  `pg_trgm` and EXPLAIN ANALYZE in Phase 2.

## D8. Database-backed tests are opt-in until Testcontainers (2026-12-21)
- **Context:** The spec puts Testcontainers in Phase 2; `mvn verify` should pass on a fresh clone.
- **Decision:** `@EnabledIfEnvironmentVariable(NEXORA_IT_DB=true)` on the PostgreSQL integration test.
- **Consequences:** CI or a reviewer must set the flag (with a database running) to run them.

## D9. Flyway `out-of-order: true` so V2 can follow the V100 seed (2026-12-21, Day 2)
- **Context:** Databases created on Day 1 already ran V100 (seed). Flyway refuses a new V2 below the highest applied version.
- **Decision:** `spring.flyway.out-of-order=true`. Real migrations never depend on seed rows, and the seed only uses Day 1 columns.
- **Alternatives:** Ask everyone to drop the database (loses local data); renumber the seed (changes checksums of applied migrations).
- **Consequences:** On an existing DB the order is V1, V100, V2, V101; on a fresh DB V1, V2, V100, V101. Both were run and verified.
  Rule kept: migrations must not depend on seed data.

## D10. One transaction per CSV row, job bookkeeping in separate transactions (2026-12-21, Day 2)
- **Context:** The spec requires per-record failures to be recorded "without silently losing the whole batch".
- **Decision:** `ListingImportWriter.write` is `REQUIRES_NEW` per row: source product, listing, price observation and
  match decision commit together or not at all. `IngestionService` itself is not transactional. The job row is created
  first (RUNNING) and finished at the end with counts and errors.
- **Alternatives:** One transaction per file (a single bad row rolls back everything); Spring Batch (chunking and restart
  are not needed at 5,000 rows; Phase 2 if ever).
- **Consequences:** A crash mid-file leaves a RUNNING job and the rows already committed. Re-running the file is safe
  because every write is idempotent (D11), so "retry" is "upload again".

## D11. Idempotency key = (source, external id) for listings and (listing, observed_at) for prices (2026-12-21, Day 2)
- **Context:** Re-importing must not duplicate listings or observations; rows may arrive out of order.
- **Decision:** `observed_at` is a required CSV column (never the upload time, which would make every rerun a new
  observation). `ObservationPolicy` decides: duplicate (skip), conflict (same instant, different price: reject),
  newer (store + move current price), older (history only). The database unique keys back this up.
- **Consequences:** Replaying a file reports every row as a duplicate and writes nothing (verified: 11/11 duplicates).

## D12. Rule-based matching with hard variant safeguards; no automatic product creation (2026-12-21, Day 2)
- **Context:** "A 256 GB product and a 512 GB product must not be merged. Never silently merge uncertain listings."
- **Decision:** `ProductMatcher` (pure, `rules-v1`): candidates share the normalized brand; any differing identity
  attribute excludes a candidate outright; score = 0.30 brand + 0.35 model + 0.20 attributes + 0.15 title Jaccard.
  Auto-match needs score ≥ 0.85, model found, no missing or extra identity attribute and no rival within 0.05.
  Otherwise NEEDS_REVIEW (with a suggested product) or PENDING (no compatible product). Every decision, automatic or
  manual, is appended to `match_decisions` with score, rule version and reasons. A reviewer cannot approve a match
  that contradicts an identity attribute (409).
- **Alternatives:** Fuzzy title similarity alone (merges variants); ML matching (out of scope, not explainable);
  auto-creating canonical products for unmatched listings (pollutes the catalog with duplicates).
- **Consequences:** Some true matches wait for review. Unmatched listings are visible in the Listings view and the
  review queue API, never on product pages. Thresholds are configurable (`nexora.matching.*`).

## D13. Freshness is computed at read time from `last_observed_at` (2026-12-21, Day 2)
- **Context:** "Do not imply a price is current if the last observation is old."
- **Decision:** FRESH ≤ 24 h, AGING ≤ 7 days, STALE beyond (`nexora.pricing.*`), from an injected `Clock`.
  Returned on every listing; listing search can filter by it.
- **Consequences:** No background job is needed to mark staleness. A listing that disappears from a feed simply ages
  into STALE; `DISCONTINUED` availability is used when the source says so explicitly.
