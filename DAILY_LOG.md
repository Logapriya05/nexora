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

## Day 2 — 2026-12-21

**Starting state:** `main` at the Day 1 merge (PR #1). Branch `claude/project-thread-ccldv0`.
Same cloud container setup as Day 1 (OpenJDK 21, Maven 3.9, Node 22, local PostgreSQL 16; no Docker).

### Completed
- Flyway `V2__ingestion_matching.sql`: `ingestion_errors`, `match_decisions`, job counters/file hash/failure reason,
  source-record provenance, listing brand/model/`identity_attributes` (JSONB), indexes on match status and
  `last_observed_at`. Seed `V101`: a second synthetic source for CSV demos. `out-of-order: true` (D9).
- Ingestion: `SourceRecordAdapter` boundary + `CsvSourceAdapter` (RFC 4180, header check, row limit),
  `ListingRecordNormalizer` (all row problems reported, money never rounded, INR only, ISO-8601 timestamps,
  identity attributes from title and columns), one transaction per row, row errors with code/line/key/retryable,
  job status COMPLETED / PARTIALLY_FAILED / FAILED. Idempotent on (source, external id) and (listing, observed_at).
- Matching: `ProductNormalizer` + pure `ProductMatcher` (`rules-v1`), variant exclusion, review/pending outcomes,
  `match_decisions` audit, review queue and approve/reject API (approval refused on attribute conflict).
- Pricing: `PriceObservation`, current-price projection (late rows go to history only), freshness
  (FRESH/AGING/STALE via injected `Clock`), price history API with bounded window, `PriceChange` (BigDecimal,
  HALF_UP once), drop count, listing search with filters, sort and pagination.
- Frontend: tabs for Catalog, Listings (filters, match status, freshness, price-history panel with SVG trend)
  and Import CSV (upload, job counts, rejected rows, recent jobs). Freshness badges and a History link on product offers.
- Docs: `docs/csv-format.md`, DECISIONS D9–D13, API examples, architecture flows, limitations, README.

### Commands run and results
| Command | Result |
|---|---|
| Day 1 jar (`e88296c`) started on an empty DB, then the Day 2 jar on the same DB | V1, V100 applied by Day 1; Day 2 applied V2 `[out of order]` and V101; Hibernate validation passed |
| `mvn test` (backend, no DB flag) | BUILD SUCCESS. 64 tests: 53 passed, 11 PostgreSQL tests skipped as designed |
| `NEXORA_IT_DB=true mvn verify` on a freshly created DB | BUILD SUCCESS. 64 tests, 0 failures, 0 skipped (incl. 4 new ingestion integration tests) |
| `curl` import of `samples/demo-prices.csv`, twice | 1st: 15 rows, 11 ok, 4 failed, 9 listings, 11 observations. 2nd: 11 duplicates, 0 new rows. Counts in DB unchanged |
| `curl` review, history, search, 400/404/409 cases | As in docs/api-examples.md |
| `npm run build`, `npm run lint` (frontend) | OK, 0 warnings |
| Playwright smoke test (Vite dev server → backend on 8081) | Import, listings, review filter, price history and catalog history rendered; no console errors |

New unit tests: CSV parsing (8), normalization (11 + 6 record validation), matching/variant safeguards (8),
idempotency policy (5), money/freshness calculations (6). Integration: partial import + rerun idempotency,
conservative variant matching + reviewer conflict, price-change decimals, bounded history window.

### Not yet verified
- Running on the owner's Windows laptop (ports 5433/8081). The Day 1 database there will receive V2 out of order,
  which was reproduced and verified here.

### Next task
Day 3, step 1: shopping lists and items, effective cost (subtotal + shipping/fees − eligible discounts) and a
transparent single-store baseline optimizer.

## Day 3 — 2026-12-21

**Starting state:** `main` at the Day 2 merge (PR #2). Branch `claude/project-thread-4qsz67`.
Same cloud container setup (OpenJDK 21, Maven 3.9, Node 22, local PostgreSQL 16; no Docker).

### Completed
- Flyway `V3__lists_optimization.sql`: `store_cost_rules`, `store_coupons`, optimization run columns
  (`recommended_plan`, `duration_ms`, `result_json`), `shopping_lists.updated_at`. Seed `V102`: rules and coupons for the
  three demo stores (one expired coupon to show ineligibility).
- Lists: create/rename/delete lists, add/update/remove items (canonical products only, qty 1–99, 25 items, 20 lists,
  409 on duplicates), lowest in-stock price per item. Every query is scoped to the owner (demo user, D6).
- Optimization (pure `engine` package): `EffectiveCostCalculator`, `Coupon` eligibility, `ShoppingOptimizer` with
  BASELINE / SINGLE_STORE / bounded exhaustive MULTI_STORE plans, recommendation, summary, warnings (stale, aging,
  synthetic, unknown store rules), store candidates with reasons, assumptions. Runs stored with the full response (D14–D16).
- Error contract: request-body validation now returns `errors: ["field: message"]` (also when path params are validated).
- OpenAPI (`/v3/api-docs`, `/swagger-ui.html`), request id filter + `X-Request-Id`, structured logging switch
  (`NEXORA_LOG_FORMAT`), metrics `nexora.optimization.duration`, `nexora.ingestion.duration`, `nexora.ingestion.rows` (D17).
- Redis deliberately not added (D18).
- Frontend: Shopping lists tab (create/delete lists, product search and add, quantity edit, remove, plan comparison with
  max-stores and exclude-stale controls, three plan cards, per-order cost breakdown with coupon/fees/notes, store
  candidates, assumptions). Loading, empty and error states on every request; API validation messages shown.
- Docs: README (optimizer, API table, logs), architecture flow, API examples, known limitations, DECISIONS D14–D18,
  [docs/day3-handoff.md](docs/day3-handoff.md).

### Commands run and results
| Command | Result |
|---|---|
| `NEXORA_IT_DB=true mvn clean verify` on a freshly created DB | BUILD SUCCESS. 382 tests, 0 failures, 0 skipped |
| `mvn verify` (no DB flag) | BUILD SUCCESS. 382 tests: 368 passed, 14 PostgreSQL tests skipped as designed |
| Day 2 jar (`main`) on an empty DB, then the Day 3 jar on the same DB | Day 3 applied V3 `[out of order]` and V102; started, health UP |
| Day 3 jar on an empty DB | V1, V2, V3, V100, V101, V102 applied; started in ~7 s |
| `curl` smoke test (port 8081) | import CSV (15 rows: 11 ok, 4 failed) → listings → price history → create list → 4 items → optimization run 201 → GET run identical → 400/404 errors → OpenAPI 21 paths → metrics |
| `NEXORA_LOG_FORMAT=logstash` | JSON log line with `requestId`, `runId`, `listId`, `status`, `combinations`, `durationMs` |
| `npm run build`, `npm run lint` (frontend) | OK, 0 warnings |
| Playwright smoke test (Vite → backend on 8081) | create list, empty state, search + add, compare, delete; existing list comparison rendered; no console errors |

New tests: effective cost and coupons (9), optimizer scenarios (6), optimizer vs independent brute force (300 seeded random
cases), lists/optimization PostgreSQL integration (3: seeded totals 28,389 / 28,180 / 27,831, store limit, CRUD + errors).

### Day-3 acceptance smoke test
**Passed** in the cloud container: import CSV → normalize/match → view listings and price history → create list →
calculate comparison → explanation displayed (API and UI).

### Not yet verified
- Running on the owner's Windows laptop (ports 5433/8081). The Day 2 database there will receive V3 out of order and V102,
  which was reproduced and verified here.

### Next task
Phase 2, step 1: Testcontainers for PostgreSQL so the integration tests run in every build, then measure API latency
(EXPLAIN ANALYZE + a small benchmark) before deciding on Redis.

## Phase 2 — 2026-12-21

| Work package | Status | Evidence / remaining issue |
|---|---|---|
| 1. Testcontainers integration tests, GitHub Actions CI | Verified locally | see below; CI result is on the pull request |
| 2. Login, roles, ownership checks | Verified locally | see slice 2 below |
| 3. Admin review queue actions, audit trail | Verified locally | see slice 3 below |
| 4. Ingestion retry controls, freshness monitoring | Verified locally | see slice 4 below |
| 5. Price alerts with duplicate-safe delivery | Verified locally | see slice 5 below |
| 6. Index tuning with EXPLAIN ANALYZE | Verified locally | see slice 6 below and docs/performance |
| 7. Docker hardening, architecture diagram, docs | Verified locally | see slice 7 below |

### Slice 1 completed
- PostgreSQL tests moved to Testcontainers (`*IT`, run by `verify`); `NEXORA_IT_DB` removed (D19).
- New integration tests: migrations without seed, Day 1 database upgraded out of order, full rollback of a failed row then
  retry, three concurrent imports of one file, approve + audit + second decision refused, infeasible optimization run.
- CI workflow: backend `verify`, frontend lint and build.

| Command | Result |
|---|---|
| `mvn clean verify` (backend) | BUILD SUCCESS. 388 tests (368 unit/web, 20 PostgreSQL), 0 failures, 0 skipped, 27 s |
| `npm run lint`, `npm run build` (frontend) | OK |

### Slice 2 completed
- Session-cookie login, registration, logout, CSRF protection, roles USER / REVIEWER / ADMIN, ownership of lists and runs
  (D20). V4 migration, V103 demo accounts without passwords (`NEXORA_DEMO_PASSWORD`).
- Frontend: log in / create account screen, log out, Import CSV tab only for admins, login form when a session expires.
- 18 new integration tests through the real filter chain: access matrix per role, another user's list and runs, CSRF, session
  change at login, identical failed-login answers, role removal and disabling on an open session.

| Command | Result |
|---|---|
| `mvn clean verify` (backend) | BUILD SUCCESS. 406 tests (368 unit/web, 38 PostgreSQL), 0 failures, 0 skipped, 40 s |
| `npm run lint`, `npm run build` (frontend) | OK |
| Playwright against the running jar and Vite | register, list kept after reload, log out, wrong password, admin import, expired session: all as expected |

### Slice 3 completed
- Review queue screen for reviewers and admins (reasons, product search, approve, reject, note), audit trail screen and API for
  admins, V5 migration, row lock against simultaneous decisions (D21).

| Command | Result |
|---|---|
| `mvn clean verify` (backend) | BUILD SUCCESS. 411 tests (368 unit/web, 43 PostgreSQL), 0 failures, 0 skipped, 36 s |
| `npm run lint`, `npm run build` (frontend) | OK |
| Playwright against the running jar and Vite | reviewer approves one listing, is refused a 512 GB / 128 GB match, rejects it; admin sees all three actions |

### Slice 4 completed
- Automatic row retry with backoff and jitter, retry of a failed job from its stored file, recovery of interrupted jobs,
  pause/resume of sources (audited), source health API and screen, stale-listing and review-backlog metrics (D22, V6).

| Command | Result |
|---|---|
| `mvn clean verify` (backend) | BUILD SUCCESS. 420 tests (372 unit/web, 48 PostgreSQL), 0 failures, 0 skipped, 41 s |
| `npm run lint`, `npm run build` (frontend) | OK |
| `kill -9` during a 1,500-row import, restart, retry in the UI (Playwright) | 163 rows saved before the kill; retry: 163 duplicates, 1,337 new, 0 failed, 19.5 s; 1,500 distinct listings |

### Slice 5 completed
- Price alerts (target price or percent drop) with in-app notifications, evaluated with each saved price and each approved
  match (D23, V7). Alert form on the product panel, Price alerts tab with an unread count.
- Integration tests: repeated import, parallel imports, stale and out-of-stock offers, alert created or resumed while an
  import is uncommitted, another user's alerts.

| Command | Result |
|---|---|
| `mvn clean verify` (backend) | BUILD SUCCESS. 433 tests (376 unit/web, 57 PostgreSQL), 0 failures, 0 skipped, 50 s |
| `npm run lint`, `npm run build` (frontend) | OK |
| Playwright against the running jar and Vite | two alerts set, two price drops imported: one notification per alert; read, change, pause and delete work |

### Slice 6 completed
- Measured on 100,000 synthetic listings and 1,000,000 observations: `docs/performance` (dataset, queries, results).
- Matching looked products up by `upper(brand)` while the index is on `lower(brand)`; fixed. V8 adds trigram search indexes and
  two sort indexes (D24). Redis is still not needed: product offers and price history answer in about 7 ms.

| Command | Result |
|---|---|
| `mvn clean verify` (backend) | 433 tests (376 unit/web, 57 PostgreSQL): 432 passed, 1 failed (`MigrationIT` put two schemas in one database, which cannot share an extension). Test setup fixed, then `MigrationIT` passed on its own |
| Import of 1,500 new rows | 30.4 s before, 19.5 s after |
| Listing title search (median of 30) | 146.8 ms before, 7.3 ms after |

### Slice 7 completed
- `Dockerfile` for the whole app, Compose profile `app`, CI job that builds and starts the image (D25).
- Architecture diagram, README and limitations brought up to date.

| Check (cloud container) | Result |
|---|---|
| `mvn clean verify` (backend) | BUILD SUCCESS. 433 tests (376 unit/web, 57 PostgreSQL), 0 failures, 0 skipped, 46 s |
| `docker compose --profile app up --wait` | database and app healthy |
| Process and filesystem | user `nexora`, `CapEff` 0, writing to `/app` refused, ports on 127.0.0.1 only |
| Memory after a 1,500-row import | app 333 of 512 MB, database 55 of 256 MB |
| Playwright against the container | log in, open a product, set an alert: no console errors |

## 2026-12-22: closing the remaining spec gaps

### Gap 1: follow products, full catalog filters
- Follow and unfollow (V9), Following tab, catalog filters by seller, price, availability, freshness and attribute, price sorting,
  price history per product (D26).

| Command | Result |
|---|---|
| `mvn verify` (backend) | BUILD SUCCESS. 454 tests (377 unit/web, 77 PostgreSQL), 0 failures, 0 skipped, 31 s |
| `npm run lint`, `npm run build` (frontend) | OK |
| Playwright against the running jar and Vite | filter, sort, follow, unfollow: as expected, no console errors |
| New queries on 100,000 listings (median of 20) | filters 15 to 17 ms, price sort 154 ms, product price history 10 ms |

### Gap 2: second source, network retries, background jobs
- Mock seller API and its fetcher, job queue and worker, optional schedule, queued uploads in the UI, retry metric (V10, V104, D27).

| Command | Result |
|---|---|
| `mvn verify` (backend) | 471 tests (385 unit/web, 86 PostgreSQL). 7 failed because of mistakes in the new test code; fixed and those two classes passed on a second and third run |
| `npm run lint`, `npm run build` (frontend) | OK |
| Playwright against the running jar and Vite | Fetch now: 9 listings (a repeat of the run shows 1 in the retry metric, from the 429); queued CSV import: 11 rows saved, 4 rejected; no console errors |

### Gap 3: partner feeds, users and roles
- PARTNER role, sources assigned to partners, My feeds tab, Users tab, adding sources in the UI (V11, V105, D28).

| Command | Result |
|---|---|
| `mvn verify` (backend) | BUILD SUCCESS. 483 tests (385 unit/web, 98 PostgreSQL), 0 failures |
| `npm run lint`, `npm run build` (frontend) | OK |
| Playwright against the running jar and Vite | grant and remove a role, add a source, assign a partner, upload as the partner (11 saved, 4 rejected): no console errors |

### Gap 4: categories, products from unmatched listings
- Categories tab, "Not in the catalog?" form in the review queue (D29).

| Command | Result |
|---|---|
| `mvn verify` (backend) | BUILD SUCCESS. 488 tests (385 unit/web, 103 PostgreSQL), 0 failures |
| `npm run lint`, `npm run build` (frontend) | OK |
| Playwright against the running jar and Vite | add and rename a category; create a product, 3 listings linked: no console errors |

### Gap 5: rate limits, profile and saved preferences
- Limits on login, search, import, alert and optimization endpoints; account page with name, preferences and password (V12, D30).

| Command | Result |
|---|---|
| `mvn verify` (backend) | 495 tests (388 unit/web, 107 PostgreSQL). The first run stopped at 7 web tests that lacked the new settings bean; after the fix those and all PostgreSQL tests passed |
| `npm run lint`, `npm run build` (frontend) | OK |
| Playwright against the running jar and Vite | rename, save preferences, change password, log in again, list starts with the saved choice, login answers 429 after repeated failures: no console errors |

### Gap 6: metrics, load test, check against the spec
- New metrics for matcher scores, new prices and waiting jobs; `LoadTest.java`; offers show the price with shipping; `docs/spec-check.md`.

| Command | Result |
|---|---|
| `mvn verify` (backend) | BUILD SUCCESS. 502 tests (394 unit/web, 108 PostgreSQL), 0 failures |
| `npm run lint`, `npm run build` (frontend) | OK |
| `java docs/performance/LoadTest.java`, 50 users, 100,000 listings | 525 requests/s, 95% within 204 ms, no failures ([details](docs/performance/README.md#load-test)) |

### Free hosting
- `render.yaml`, `docs/deployment.md`, faster start of the container (D31).

| Check | Result |
|---|---|
| Start with 0.1 CPU and 512 MB | 265 s before, 90 s after; 101 s in the finished image |
| Last stage of the image, built and started here read-only and without root | healthy, class archive in use |

### Completion checklist of the owner
- Went through 434 points. Fixed: a failing alert no longer loses the price (D32); files that are not UTF-8 are refused; price history has a period
  and dates; the review shows listing and product side by side; the offers table fits its panel; badge contrast.
- New: `scripts/smoke-test.mjs` (also in CI), scope, data sources, demo, failure drills, how to take the site down, new screenshots.

| Command or check | Result |
|---|---|
| `mvn verify` (backend) | BUILD SUCCESS. 504 tests (395 unit/web, 109 PostgreSQL), 0 failures |
| `npm run lint`, `npm run build` (frontend) | OK |
| `node scripts/smoke-test.mjs` on a fresh database, then again | 13 of 13 checks, both times |
| axe-core (WCAG 2 A and AA) on 9 views | one contrast fault found and fixed; then none |
| Expired session, server unreachable, empty result, keyboard order (Playwright) | login form, error message, "no products" message, all controls reachable with a visible focus |
| 60 API operations in the generated OpenAPI document against the README | all listed |
| Search for keys and passwords in the whole Git history | none |
| Optimization time by list size, queries per request | [docs/performance](docs/performance/README.md#optimization-run-by-list-size) |

### Rehearsal of the hosting settings
| Check | Result |
|---|---|
| Application in a container with the settings of `render.yaml` and Render's headers imitated; one visitor uses up the login limit, then another logs in | the other one was refused (429). With `CF-Connecting-IP` it is not |
| Smoke test against the same container with 0.1 CPU and 512 MB | 13 of 13 checks in 27 s |
| Memory under load (30 users, 25 s), 512 MB limit | 343 MB at most, no restart |

### Next task
Done, see below.

### Online
The owner created the Neon database (PostgreSQL 16, Singapore) and the Render service from `render.yaml`: <https://nexora-h4aa.onrender.com>.

| Check on the live site | Result |
|---|---|
| First start | 18 migrations applied, started in 56 s, health UP |
| Catalog, product page, listings, health as a guest | 200, in 0.4 to 1.1 s; catalog and product also opened in a browser |
| Admin area and `/actuator/metrics` as a guest | 401 |
| Login limit | one address refused after 11 quick attempts (429); other addresses let through; forged headers do not help |
| Sample import twice, matching, price history and shopping list comparison as administrator | as in the smoke test: 11 rows saved and 4 explained, then 11 duplicates; best plan INR 27819.00 |
| All 11 pages as administrator | no errors |

### Next task
None open.

### New look
- The owner's logo sets the colours: violet for actions, dark navy for the menu. The 11 tabs became a menu on the left in two groups; every page has a title.
- Search is one row with the filters below it. On a phone the menu scrolls sideways above the page. The font (Plus Jakarta Sans, OFL) is served by the application itself.
- No change to the backend or to what the pages do.

| Command or check | Result |
|---|---|
| `npm run lint`, `npm run build` (frontend) | OK |
| axe-core (WCAG 2 A and AA) on 14 views | no violations |
| Every page at 1440 and 390 pixels wide (Playwright) | no console errors; the page never scrolls sideways, wide tables scroll inside their panel |

### A finished look for the live site
- Start page with today's biggest price drops, product pages with a large price chart, product cards with pictures, and **Try the demo**.
- 157 products in 8 simulated stores with 60 days of history and new prices every day (DECISIONS.md D33).

| Command or check | Result |
|---|---|
| `./mvnw verify` | all tests pass; new: PackSizeTest, ShowcaseMarketTest, ShowcaseIT |
| `npm run lint`, `npm run build` (frontend) | OK |
| axe-core (WCAG 2 A and AA) on 26 views, at 1440 and 390 pixels | no violations, no sideways scrolling |
| Smoke test with the showcase switched on | 13 of 13 checks |
| Showcase switched on over a database that already had the demo data | all 515 offers matched, the old demo offers discontinued |

### Real mandi prices
- Page **Mandi prices** and a row on the start page: official wholesale prices from data.gov.in, read every evening (DECISIONS.md D34).
- Off until `NEXORA_MANDI_API_KEY` is set. A GitHub workflow wakes the live site at 21:07 in India.

| Command or check | Result |
|---|---|
| `./mvnw verify` | all tests pass; new: MandiPriceTest, MandiIT |
| `npm run lint`, `npm run build` (frontend) | OK |
| The 17,289 real rows of 22 December, downloaded once and served by a local server | 17,234 saved, 55 rejected, 1.6 s |
| axe-core (WCAG 2 A and AA) on the start page and two mandi views, at 1440 and 390 pixels | no violations, no sideways scrolling |
| The workflow's script against new prices, prices of the day before and an unreachable site | passes, fails, fails |

Not checked yet: reading data.gov.in from Render, which needs the key there.

### Gaps found with the implementation checklist
- Checked against a list of 242 points; 25 were only partly done. Built since: cancelling a waiting import, correcting a decided match, stored and repeated alert checks,
  coupons for certain products, length and generation as attributes, "Try again" on pages that could not load, and an honest text when the best price is not from today.
- Structure: no circles between modules except `catalog` and `pricing` (DECISIONS.md D37). Checkstyle and test coverage in the build. New: docs/data-model.md, docs/testing.md.
- `QueryCountIT` found a real fault: the product search loaded the categories of a page one by one. They now come with the page.
- Not changed: the slow query of the start page with a million prices, which has its own task. Redis stays out.

| Command or check | Result |
|---|---|
| `./mvnw verify` | 555 tests pass (424 + 131); 94 % of lines, 84 % of branches |
| `npm run lint`, `npm run build` (frontend) | OK |
| New version started over a database of the version before, then a day of new prices imported | 4 migrations applied; 515 offers imported, none went to review |
| axe-core (WCAG 2 A and AA) on 26 views, at 1440 and 390 pixels | no violations, no sideways scrolling |

### Buy now or wait
- The product page says whether today's lowest price is good, usual or dear compared with the last 60 days, with the numbers behind it (DECISIONS.md D39). No migration.

| Command or check | Result |
|---|---|
| `./mvnw verify` | 577 tests pass (439 + 138); new: BuyingAdviceTest, ShowcaseAdviceTest, BuyingAdviceIT |
| `npm run lint`, `npm run build` (frontend) | OK |
| The 157 products of the simulated market | 50 buy now, 77 usual price, 30 wait; about 6 ms per request |
| axe-core (WCAG 2 A and AA) on the three verdicts, at 1440 and 390 pixels | no violations, no sideways scrolling |
| The advice request fails | one line says so, the rest of the page works |

### Start page with a million prices
- The index of the price history also carries the price (V15), and all visitors share one start page for a minute (DECISIONS.md D40).

| Command or check | Result |
|---|---|
| `./mvnw verify` | all tests pass; new: HomePageTest |
| SpeedTest on 1,000,000 prices, home page | 691 and 813 ms before, 277 and 308 ms with the index, 8 and 5 ms when shared |
| The same, ten visitors at once | 2.4 and 2.1 s before, 12 and 11 ms after |

### The last circle between modules, and a check for known vulnerabilities
- The start page and the product pages moved into the module `storefront`, above `catalog` and `pricing` (DECISIONS.md D37). `ArchitectureTest` has no exception any more.
- A workflow compares the Java and npm libraries with public lists of known vulnerabilities, on changes and every Monday.
- The first run found 28 known vulnerabilities. Newer Tomcat, Jackson, PostgreSQL driver, Log4j API and Commons Lang close all but five in Spring, of which four are
  high or critical and do not apply here (DECISIONS.md D41).

| Command or check | Result |
|---|---|
| `./mvnw verify` | 584 tests pass (445 + 139); 95 % of lines, 84 % of branches |
| Guest and customer on `/actuator/metrics/`, with a slash at the end | 401 and 403 |

### Spring Boot 4.2
- From Spring Boot 3.5.16 to 4.2.1, with Spring 7.1, Hibernate 7.4, Tomcat 11 and Jackson 3 (DECISIONS.md D42). No migration, no change in the frontend.

| Command or check | Result |
|---|---|
| All tests of `./mvnw verify` | 583 tests pass (444 + 139). One fewer than before: the test that guarded the accepted findings of D41 |
| The same 144 requests to the old and the new version over the same database | the same answers, apart from the differences listed in D42 |
| `scripts/smoke-test.mjs` on a database created by the old version | 13 of 13 checks pass; a comparison stored by the old version opens |
| Start on one core with the class archive, two runs each | 14.4 and 18.7 s before, 16.0 and 14.6 s after; about 400 MB of memory both |

### Redis and Kafka, both optional
- Redis caches the product lists sorted by price and the start page (DECISIONS.md D43). Kafka hands out import jobs (D44). Without their addresses nothing changes, and the live site runs without them.

| Command or check | Result |
|---|---|
| `./mvnw verify` | 603 tests pass (454 + 149); new: SharedCacheTest, RedisCacheIT, KafkaImportIT with real Redis and Kafka containers |
| Ten visitors, products by price, 1,000,000 prices | median 291 and 288 ms before, 2.7 and 2.9 ms with Redis |
| One-row upload until finished | 0.9 s before, 0.04 to 0.07 s with Kafka |
| Redis and Kafka stopped while the application runs | `scripts/smoke-test.mjs` passes 13 of 13 checks |
| Start with both addresses set but nothing there | starts in 12 s instead of 6 s, pages work |

### CSV export, optimistic locking, dashboards
- Price history as a CSV file (DECISIONS.md D45), versions for categories (D46, migration V19), Prometheus and Grafana as an option (D47).

| Command or check | Result |
|---|---|
| `./mvnw verify` | 616 tests pass (463 + 153) |
| Dashboard in a browser during a load test | all 12 panels show data; Prometheus reads the backend with the token |
| Download link on a product page | saves `nexora-prices-48.csv` |

### Final check of the whole project
- Files of the page are kept by browsers, a content security policy limits scripts to this address, and `HEAD /` answers 200 (DECISIONS.md D48). Test numbers in docs/testing.md brought up to date.

| Command or check | Result |
|---|---|
| `./mvnw test` and the integration tests, side by side | 619 tests pass (463 + 156); new: PageFilesIT |
| `npm run lint`, `npm run build`, `npm audit` (frontend) | OK, 0 known vulnerabilities |
| All pages as guest, demo visitor and administrator in a browser, with the policy | no blocked script, font or picture; Swagger UI shows its operations |

### First automatic evening of the mandi prices
- 15,748 prices of 23 December saved, but 1,171 of the 16,977 rows were repeats, which can hide missing rows. The feed is now read again in that case (DECISIONS.md D34).
- GitHub had not started the 21:07 workflow by 21:47; opening the site by hand did. There are four start times now.

| Command or check | Result |
|---|---|
| `./mvnw verify` with MandiPriceTest, ArchitectureTest and MandiIT | 28 tests pass, 2 of them new |

### Accuracy of the matching on real names
- First measurement with labelled real product names (Abt-Buy), and `rules-v3` for the main weakness it showed (DECISIONS.md D50). Numbers and limits: docs/matching-accuracy.md.

| Command or check | Result |
|---|---|
| MatchingAccuracyTest with `rules-v2` | 50 of 51 automatic links right, 4.6 % of the listings linked |
| MatchingAccuracyTest with `rules-v3` | 203 of 205 automatic links right, 18.7 % linked; right product linked or suggested for 72.8 % |
| `./mvnw verify` | 627 tests pass (469 + 158), 6 of them new |

### After an outside review of the project
- Most points of the review were done already. New: users can download their data and delete their account (DECISIONS.md D51), files of failed imports are deleted after 30 days (D52),
  the Alpine packages of the image are checked for known vulnerabilities (D53), a tested way to back up and restore ([docs/backup.md](docs/backup.md)), and tests exactly at the limits of the price age.

| Command or check | Result |
|---|---|
| `./mvnw test` and the integration tests, side by side | 634 tests pass (469 + 165), 7 of them new |
| Account page in a browser as demo visitor and with a password | the file downloads, the demo account is gone afterwards, a wrong password is refused |
| Database copied and restored into a new one | every table, constraint, index and id counter the same; the application starts on it |

### Makers written differently, and two blind tests
- One key for the spellings of a maker (DECISIONS.md D54, migration V20), stricter rules for product names (D55). Numbers and plans: docs/matching-accuracy.md.

| Command or check | Result |
|---|---|
| First blind test, groceries, `rules-v4` | 49 of 106 automatic links right; the rules were too loose for names without a code |
| Second blind test, 420,762 unused grocery names, `rules-v5` | 217 of 291 automatic links right, 0.4 % of the listings linked |
| Electronics, `rules-v5` | 172 of 174 automatic links right, right product linked or suggested for 81.3 % |
| `./mvnw verify` | 641 tests pass (474 + 167), 7 of them new |

## 2026-12-24
### Barcodes
- Imported files can have a `barcode` column. It is checked, stored and used for matching (`rules-v6`, migration V21, DECISIONS.md D56), and shown on the review page.

| Command or check | Result |
|---|---|
| `BarcodeIT` | one approval links the listing of another store with the same barcode; a contradicting size goes to review; two reviewers at once: one succeeds, one gets 409 |
| `./mvnw verify` | 660 tests pass (488 + 172), 19 of them new |

### Groceries only
- Electronics, kitchenware and sports goods are discontinued and hidden (seed migration V106, DECISIONS.md D58); 105 products stay. Demo data, sample file, mock seller, tests, documents and screenshots use groceries.

| Command or check | Result |
|---|---|
| Old version started with the full catalog, then the new one on the same database | 157 products, 542 listings, 31,462 prices, list items, follows, alerts and accounts: the same number before and after; 52 products discontinued |
| `scripts/smoke-test.mjs` on the small demo, a new full catalog and the upgraded database | all 13 checks pass on each |
| Unit and integration tests | 663 tests pass (488 + 175), 3 of them new |

### One clear story
- The start page shows one example: the list, the total at each store, the cheapest way and why. "Buy now or wait" and Kafka are removed, government prices have one side page, shop prices are labelled as sample
  data, and the README is rewritten; its setup and API parts moved to docs/running.md and docs/api-reference.md (DECISIONS.md D59).

| Command or check | Result |
|---|---|
| Unit tests, and the integration tests in two parts side by side | 637 tests pass (473 + 164), 2 of them new; 28 tested the removed parts |
| `npm run lint`, `npm run build` | OK |
| `scripts/smoke-test.mjs` on the small demo | all 13 checks pass |
| Start page, catalog, lists, product and government prices in a browser, start page also at phone width | no errors in the console |

### Long shopping lists (first repair after the audit)
- The search for the best mix of stores is now branch and bound (`plans-v2`, DECISIONS.md D60). Before, it was skipped from about 10 items on, and the page could say "No feasible plan" although one existed. The one-store plan no
  longer misses a coupon when a store lists a product twice. The audit itself is in docs/audit.

| Command or check | Result |
|---|---|
| Unit tests, and the integration tests in two parts side by side | 660 tests pass (496 + 164), 23 of them new |
| Independent calculation on 20,000 random lists, 18,525 of them possible | no difference, best mix and one store |
| Independent calculation on 800 lists of 5 to 25 items from the live-like catalog | no difference |
| Running application, 24 lists of 9, 12 and 25 items | all get a plan, 31 to 90 ms per request |
| `npm run lint`, `npm run build` | OK |

### Two changes at the same time (second repair after the audit)
- An import locks the listing it changes, and adding an item locks the shopping list (DECISIONS.md D61). An older price can no longer replace a newer one, and a double click no longer gives an error.

| Command or check | Result |
|---|---|
| The three new tests without the repair | the older price won, the second click got error 500, and the list passed its limit |
| Unit tests, and the integration tests in two parts side by side | 663 tests pass (496 + 167), 3 of them new |
| Running application: two imports at once, 6 rounds of 100 listings | before 187 listings with the older price, after 0 |

### The database goes away (third repair after the audit)
- Pages answer 503 "please try again" after at most 5 seconds, instead of 500 after 30, and nobody is logged out. An import that broke off gets its result once the database is back (DECISIONS.md D62).

| Command or check | Result |
|---|---|
| Unit tests, and the integration tests in two parts side by side | 665 tests pass (496 + 169), 2 of them new |
| PostgreSQL stopped for 30 s during an import, in the running application | products, login and lists: 503 after 5.0 s; pages back 4.7 s after the database; the import ended by itself and could be retried |

### Small faults (fourth repair after the audit)
- A page number of two billion, a price like 1e999999 and an invisible NUL character now get 400 instead of 500. A quantity of 1.5 is refused instead of saved as 1.
- The load test uses products that are still sold, the documents name six invented stores, and the page's "cannot reach" message no longer names a setting.

| Command or check | Result |
|---|---|
| Unit tests, and the integration tests in two parts side by side | 673 tests pass (496 + 177), 8 of them new; one new test expected the wrong status for the product search, was corrected and run again |
| `LoadTest.java` with 10 users for 5 s and the demo password | runs to the end again. On the small demo catalog it reports 404 for random product numbers; they exist only in the speed-test data it is made for |
| `npm run lint`, `npm run build` | OK |

### Browser tests
- 12 tests go through the main journey in Chromium, also in CI (DECISIONS.md D63).

| Command or check | Result |
|---|---|
| `npm run e2e` against the application on this branch, twice | 12 of 12 pass, 11 s |
| `npm run lint`, `npm run build` (now also checks the types of the tests) | OK |

## 2027-01-01

### The evening's government prices no longer depend on luck
- The job that wakes the sleeping site runs on GitHub's macOS machines. On Ubuntu, Render answered 502 without starting the site in most runs, and 26 December was lost.

| Command or check | Result |
|---|---|
| 7 rounds with the site asleep, Ubuntu first, then macOS | Ubuntu 0 of 7, macOS 7 of 7 ([deployment.md](docs/deployment.md#waking-the-site)) |
