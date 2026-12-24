# Day 3 handoff (end of the 3-day MVP sprint)

All results below were produced in the cloud dev container on 2026-12-21 (OpenJDK 21.0.13, Maven 3.9.11,
Node 22, PostgreSQL 16.15). They have not yet been repeated on the owner's Windows laptop.

## 1. Implementation summary

NEXORA ingests seller prices from CSV (idempotent, row-level errors), matches listings to canonical products without
ever merging variants (uncertain matches go to review), keeps a timestamped price history with freshness, and turns a
shopping list into three explained purchase plans: a greedy baseline, the best single store and an exact, bounded
multi-store split. Effective cost covers item price, per-unit item shipping, store delivery fees with free-delivery
thresholds, mandatory order fees, minimum order values and the best eligible coupon, all in `BigDecimal`. Every run is
stored with its full explanation and can be replayed. One Spring Boot modular monolith, PostgreSQL, React + TypeScript.

## 2. Start and stop (Windows PowerShell, laptop ports 5433 / 8081)

```powershell
# Database (Docker Desktop running; docker.exe may need the full path, see README)
cd C:\Users\logap\Documents\nexora
$env:NEXORA_DB_PORT="5433"; docker compose up -d db

# Backend, terminal 1
cd backend
$env:NEXORA_DB_URL="jdbc:postgresql://localhost:5433/nexora"
$env:NEXORA_SERVER_PORT="8081"
$env:NEXORA_DB_PASSWORD="change-me-locally"     # same as .env
.\mvnw.cmd spring-boot:run

# Frontend, terminal 2  -> http://localhost:5173
cd frontend
$env:NEXORA_API_URL="http://localhost:8081"
npm install
npm run dev

# Optional: sample import
curl.exe -F sourceId=2 -F file=@samples/demo-prices.csv http://localhost:8081/api/v1/admin/ingestion-jobs
```

Stop: `Ctrl+C` in both terminals, then `docker compose stop db` (`docker compose down -v` also deletes the data).

## 3. Build and test commands with real results

| Command (in `backend/` unless noted) | Result |
|---|---|
| `mvn clean verify` with `NEXORA_IT_DB=true` and a fresh database | BUILD SUCCESS, 382 tests, 0 failures, 0 skipped |
| `mvn verify` | BUILD SUCCESS, 382 tests, 14 PostgreSQL tests skipped by design |
| `npm run build` (frontend) | OK |
| `npm run lint` (frontend) | 0 warnings |

On the laptop: `.\mvnw.cmd verify`, and with the DB running
`$env:NEXORA_IT_DB="true"; $env:NEXORA_DB_URL="jdbc:postgresql://localhost:5433/nexora"; .\mvnw.cmd verify`.

## 4. APIs

Full table in [api-reference.md](api-reference.md), request/response examples in [api-examples.md](api-examples.md),
live contract at `http://localhost:8081/swagger-ui.html`.

```bash
curl -s localhost:8081/api/v1/products?query=rice
curl -s -F sourceId=2 -F file=@samples/demo-prices.csv localhost:8081/api/v1/admin/ingestion-jobs
curl -s localhost:8081/api/v1/listings/1/price-history
curl -s localhost:8081/api/v1/admin/match-reviews
curl -s -H 'Content-Type: application/json' -d '{"name":"Monthly order"}' localhost:8081/api/v1/shopping-lists
curl -s -H 'Content-Type: application/json' -d '{"productId":1,"quantity":1}' localhost:8081/api/v1/shopping-lists/1/items
curl -s -H 'Content-Type: application/json' -d '{"maxStores":3}' localhost:8081/api/v1/shopping-lists/1/optimization-runs
curl -s localhost:8081/api/v1/optimization-runs/1
curl -s localhost:8081/actuator/metrics/nexora.optimization.duration
```

## 5. Database tables and migrations

| Migration | Contents |
|---|---|
| `V1__core_schema` | users, categories, canonical_products, product_attributes, sources, stores, source_products, ingestion_jobs, listings, price_observations, shopping_lists, shopping_list_items, optimization_runs, optimization_results |
| `V2__ingestion_matching` | ingestion_errors, match_decisions, job counters and provenance columns, listing identity attributes |
| `V3__lists_optimization` | store_cost_rules, store_coupons, optimization run plan/duration/result_json, shopping_lists.updated_at |
| `V100__demo_seed` (seed) | synthetic catalog, 3 stores, 18 listings, 36 observations, demo user |
| `V101__demo_csv_source` (seed) | synthetic CSV source (id 2) |
| `V102__demo_store_costs` (seed) | delivery/fee/minimum rules and coupons for the 3 demo stores |

## 6. Environment variables (safe example values)

| Variable | Example | Purpose |
|---|---|---|
| `NEXORA_DB_NAME` / `NEXORA_DB_USER` / `NEXORA_DB_PASSWORD` | `nexora` / `nexora` / `change-me-locally` | docker compose database |
| `NEXORA_DB_PORT` | `5433` | host port of the database container |
| `NEXORA_DB_URL` | `jdbc:postgresql://localhost:5433/nexora` | backend JDBC URL |
| `NEXORA_DB_POOL_SIZE` | `5` | Hikari pool size |
| `NEXORA_SERVER_PORT` | `8081` | backend port |
| `NEXORA_FLYWAY_LOCATIONS` | `classpath:db/migration,classpath:db/seed` | drop the seed location for an empty catalog |
| `NEXORA_INGESTION_MAX_ROWS` / `NEXORA_MAX_UPLOAD_SIZE` | `5000` / `5MB` | import limits |
| `NEXORA_OPTIMIZATION_MAX_COMBINATIONS` | `50000` | most steps of the multi-store search |
| `NEXORA_LOG_FORMAT` | empty, or `logstash` | plain text or JSON logs |
| `NEXORA_IT_DB` | `false` | `true` runs PostgreSQL integration tests |
| `NEXORA_API_URL` | `http://localhost:8081` | Vite dev proxy target |

## 7. Deferred to Phase 2

Authentication and roles (lists and admin endpoints use the demo user), Testcontainers, Redis cache-aside after measuring
(D18), price alerts and follow/unfollow, store-rule maintenance API, stock quantities, delivery-date constraints, heuristic
optimizer for lists above the search bound, partner feed/API adapters and retry controls, rate limiting, `pg_trgm` search
with EXPLAIN ANALYZE, CI, deployment, measured throughput and API benchmarks. Details: [known-limitations.md](known-limitations.md).

## 8. Walkthrough of the key classes

1. **Ingestion** `IngestionController` → `IngestionService.importCsv`: `CsvSourceAdapter` parses rows,
   `ListingRecordNormalizer` validates and normalizes (money never rounded), `ListingImportWriter.write` commits one row per
   transaction (`REQUIRES_NEW`): source product, listing, observation (`ObservationPolicy` decides duplicate / newer / older /
   conflict) and matching. `IngestionJobRecorder` keeps the job and row errors in their own transactions.
2. **Matching** `ProductMatcher` (pure, `rules-v1`) excludes any candidate whose identity attributes differ, scores the rest,
   and auto-matches only above 0.85 with no close rival; everything else is NEEDS_REVIEW or PENDING. `MatchingService`
   writes every decision to `match_decisions`.
3. **Pricing** `PricingService` serves listing search (JPA Specifications), bounded price history and `PriceChange`;
   `FreshnessPolicy` labels FRESH / AGING / STALE from an injected `Clock`.
4. **Lists** `ShoppingListService` loads lists with `findByIdAndUserId` (entity graph for items and products), so another
   user's list is a 404, and enforces size limits and duplicate-product conflicts.
5. **Optimization** `OptimizationService` loads matched listings for the list's products in one query, drops out-of-stock
   and non-INR offers, loads store rules and coupons, and calls `ShoppingOptimizer` (pure). The optimizer builds the greedy
   baseline, the single-store candidates and the DFS multi-store search, each order priced by `EffectiveCostCalculator`.
   The service stores `OptimizationRun` (+ `OptimizationResult` lines and `result_json`), records the timer and logs the run.
6. **Cross-cutting** `GlobalExceptionHandler` (RFC 7807, field-level `errors`), `RequestIdFilter` (MDC + header),
   springdoc OpenAPI, Actuator health and metrics.

## 9. Interview questions

1. **Why is the multi-store result exact, and how do you know?** It leaves out a half-finished plan only when even its best
   possible ending costs more than a plan it already has (DECISIONS.md D60), so nothing that could win is lost. A test
   compares it with an independent brute-force odometer on 300 seeded random cases including thresholds, minimum orders
   and coupons; all match, and the greedy and single-store totals are never lower.
2. **Why not just pick the cheapest offer per item?** Order-level rules interact. In the seed data greedy costs INR 28,389:
   the phone alone at DemoMart misses the INR 25,000 coupon threshold and ValueBazaar charges delivery. Buying the phone
   and earbuds together at DemoMart unlocks INR 500 off, giving INR 27,831.
3. **How do you keep money correct?** `NUMERIC(12,2)` columns and `BigDecimal` everywhere; multiplication by integer
   quantities is exact; the only division (percentage coupons) uses `HALF_UP` to two decimals exactly once, then caps;
   `setScale(2, UNNECESSARY)` asserts no hidden rounding. The frontend only formats numbers.
4. **How does the search stay bounded?** Changed since Day 3 (DECISIONS.md D60): branch and bound leaves out what cannot win. After
   `max-combinations` (50,000) steps it stops and says that a cheaper split may exist; the simpler plans are always
   shown. Lists are capped at 25 items. A run with the seed takes about 0.1 s including database reads.
5. **Why no Redis?** The spec asks for a demonstrated hot read. None was measured: reads are single indexed queries and an
   optimization must reflect the latest prices, so caching would add staleness and an outage mode without measured
   benefit. The plan is to measure first, then add cache-aside with TTL, invalidation on price updates and DB fallback.

## 10. Day-3 acceptance smoke test

**Passed** (cloud container, backend jar on port 8081, Vite dev server, Playwright): import `samples/demo-prices.csv`
(15 rows: 11 ok, 4 rejected with reasons) → listings normalized and matched → price history shown → list created with four
products → comparison calculated (recommended multi-store INR 27,819.00 vs single store INR 28,180.00 vs greedy
INR 28,286.00) → explanation, cost breakdown and warnings displayed; `GET` replay identical; no browser console errors.
Not yet repeated on the Windows laptop.
