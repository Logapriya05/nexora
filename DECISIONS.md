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
