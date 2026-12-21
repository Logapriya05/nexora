# Daily log

## Day 1 — 2026-12-21

**Starting state:** GitHub repository `Logapriya05/nexora` was empty (no commits, no branches).
An empty initial commit was pushed to `main` (with the owner's approval) so the Day 1 work can be
reviewed as a pull request.

**Environment used for verification (cloud dev container):** OpenJDK 21.0.13, Maven 3.9.11,
Node 22.23.5 / npm 10.9.9, PostgreSQL 16.15 (local server, since Docker was not available there).
Docker Compose file validated with `docker compose config -q`, but the container itself was not started.

### Completed
- Spring Boot 3.5.16 backend (Java 21, Maven wrapper), Actuator health endpoint.
- Flyway `V1__core_schema.sql`: users, categories, canonical_products, product_attributes, sources,
  stores, source_products, ingestion_jobs, listings, price_observations, shopping_lists,
  shopping_list_items, optimization_runs, optimization_results. FKs, unique keys, check constraints
  and indexes for the known access paths.
- Synthetic seed `V100__demo_seed.sql`: 5 categories, 8 products (including 128 GB / 256 GB variants),
  3 stores, 18 listings (one `NEEDS_REVIEW`), 36 price observations across 2 seed runs.
- Catalog APIs: categories, product search (query/category incl. sub-categories/brand, pagination),
  product detail, product listings. Problem Details errors for 400/404/500.
- React + TypeScript shell: search, category and brand filters, pagination, product detail with offers;
  loading, empty and error states; synthetic-data notice and badges.
- Docker Compose (PostgreSQL only, 256 MB limit), `.env.example`, README, DECISIONS, docs.

### Commands run and results
| Command | Result |
|---|---|
| `NEXORA_IT_DB=true mvn verify` (backend) | BUILD SUCCESS. 16 tests, 0 failures (3 unit, 6 web-layer, 7 PostgreSQL integration) |
| `mvn verify` (backend, no DB flag) | BUILD SUCCESS. 9 passed, 7 integration tests skipped as designed |
| Migrations applied with `psql -1 -v ON_ERROR_STOP=1` on an empty DB | OK, 18 listings and 36 observations |
| `curl` against the running jar | health UP; search, detail, listings, 404, 400 checked manually |
| `npm run build` (frontend) | OK (tsc + vite build) |
| `npm run lint` (oxlint) | 0 warnings |
| Playwright smoke check against Vite dev server + backend | product list, detail panel and empty state rendered |
| `docker compose config -q` | valid |

### Not yet verified
- Running on the owner's Windows laptop with Docker Desktop (`docker compose up -d db`, `mvnw.cmd`).

### Next task
Day 2, step 1: CSV ingestion with a source adapter boundary, validation, normalization,
ingestion job status, row-level errors and idempotency on (source, external product id).
