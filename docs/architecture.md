# Architecture

## Overview

```mermaid
flowchart LR
  browser["Browser<br/>React + TypeScript"]
  csv["CSV file<br/>uploaded by an admin"]

  subgraph app["Spring Boot application (one process)"]
    security["identity<br/>session login, roles, CSRF"]
    subgraph write["Price pipeline"]
      ingestion["ingestion<br/>validate, deduplicate, retry"]
      matching["matching<br/>rules + review queue"]
      alerts["alerts<br/>one notification per drop"]
    end
    subgraph read["Shopping"]
      catalog["catalog + pricing<br/>search, offers, history"]
      optimization["lists + optimization<br/>cheapest explained plan"]
    end
    audit["audit"]
  end

  db[("PostgreSQL 16<br/>Flyway schema")]

  csv --> browser
  browser -->|"/api/v1, session cookie"| security
  security --> ingestion
  security --> catalog
  security --> optimization
  ingestion --> matching
  ingestion --> alerts
  matching --> alerts
  matching --> audit
  write -->|"one transaction per row"| db
  read --> db
```

## Components

```text
React + TS (development: Vite on :5173 proxies /api; container: served by Spring Boot itself)
      |
      v
Spring Boot modular monolith (:8080)
  catalog   -> api (CatalogController, DTOs) -> service (CatalogService) -> domain (entities, repositories)
  ingestion -> adapter (SourceRecordAdapter, CsvSourceAdapter; SourceFetcher, MockSellerFetcher) -> IngestionWorker (queue) -> service (IngestionService,
               ListingRecordNormalizer, ObservationPolicy, ListingImportWriter, IngestionJobRecorder) -> domain (jobs, errors)
  matching  -> service (ProductNormalizer, ProductMatcher [pure], MatchingService) -> domain (MatchDecision)
               api (MatchReviewController: review queue + decisions)
  pricing   -> domain (Listing, PriceObservation) -> service (PricingService, FreshnessPolicy, PriceChange,
               PriceHistorySummary) -> api (PricingController)
  source    -> domain (Source, Store, SourceProduct) -> api (SourceController)
  lists     -> domain (ShoppingList, ShoppingListItem) -> service (ShoppingListService) -> api (ShoppingListController)
  optimization -> engine [pure: EffectiveCostCalculator, Coupon, ShoppingOptimizer] -> service (OptimizationService:
               loads offers + store rules, runs the engine, stores the run, metrics, logs) -> api (OptimizationController)
               domain (StoreCostRule, StoreCoupon, OptimizationRun, OptimizationResult)
  identity  -> domain (UserAccount, Role) -> service (AccountService, AccountPrincipal, CurrentUser, DemoAccountInitializer,
               UserAdminService) -> api (AuthController, UserAdminController, ProfileController, SecurityConfig, AccountRefreshFilter)
  audit     -> domain (AuditEvent, AuditAction) -> service (AuditService, joins the caller's transaction) -> api (AuditController)
  alerts    -> domain (PriceAlert, AlertCondition) -> service (AlertEvaluator: called by ingestion and matching; AlertService)
               -> api (AlertController)
  catalog also has CategoryAdminService -> CategoryAdminController; products are created by matching (MatchingService.createProduct)
  follows   -> service (FollowService) -> api (FollowController)
  mockseller -> MockSellerController (synthetic seller API, read by the worker over HTTP)
  mandi     -> MandiUpdater -> MandiFetchService -> MandiClient (data.gov.in) + MandiStore; MandiController reads
  common    -> RateLimitFilter (token buckets in memory, inside the security chain), PageResponse, Problem Details exception handler, RequestIdFilter, Clock
      |
      v
PostgreSQL 16 (schema by Flyway)
```


## Data model

```text
categories (self-referencing parent_id)
   └── canonical_products ── product_attributes   (identity: brand, model, storage, colour, pack size...)
             ▲ (nullable until matched)
sources ── stores ── listings ── price_observations ── ingestion_jobs ── ingestion_errors, ingestion_payloads
   └── source_products ─┘ (1:1, unique (source_id, external_product_id) = idempotency key)
                        listings ── match_decisions (append-only audit: score, rule version, reasons, reviewer)

users ── user_roles (USER, PARTNER, REVIEWER, ADMIN)
users ── user_preferences (0 or 1: optimization defaults)
users ── sources (owner_id: the partner who uploads its feeds, or NULL)
users ── audit_events (action, entity type + id, metadata; append-only)
users ── shopping_lists ── shopping_list_items ── canonical_products
     └── optimization_runs (result_json: full explained response) ── optimization_results ── (stores, listings)
users ── price_alerts (product, condition, triggered) ── alert_deliveries ── price_observations
stores ── store_cost_rules (delivery fee, free-delivery threshold, order fee, minimum order)
      └── store_coupons (FLAT / PERCENT, max discount, min subtotal, validity window)
```

Key rules enforced by the database:
- `UNIQUE (source_id, external_product_id)`: the same source record cannot become two products.
- `UNIQUE (listing_id, observed_at)`: the same observation cannot be stored twice; also the index for history queries.
- `UNIQUE (alert_id, observation_id)`: one price observation notifies an alert at most once.
- `CHECK (match_status <> 'MATCHED' OR canonical_product_id IS NOT NULL)`.
- `CHECK` on money columns `>= 0`, quantities `> 0`, and enumerated status values.

## Login and authorization
```text
POST /api/v1/auth/login -> CsrfFilter (cookie value = X-XSRF-TOKEN header) -> AuthController
  AuthenticationManager -> AccountService.loadUserByUsername -> BCrypt check
  new session id + new CSRF token -> AccountPrincipal saved in the HTTP session -> JSESSIONID (HttpOnly, SameSite=Lax)

later requests: session -> AccountRefreshFilter (re-reads status and roles, one PK query) -> URL rules in SecurityConfig
  -> controller -> service uses CurrentUser.requireId() -> findByIdAndUserId -> 404 for someone else's list or run
```
Unlisted paths need a login by default. 401 and 403 are Problem Details from `GlobalExceptionHandler`. See DECISIONS.md D20.

## Request flow: `GET /api/v1/products?category=electronics`
1. `CatalogController` binds and validates params (`size` 1–50, `page` >= 0). Invalid input → 400 Problem Details.
2. `CatalogService` (read-only transaction) expands the category to itself plus descendants,
   builds a `Specification` from the filters present, and loads one page sorted by brand, model, id.
3. One grouped query on `listings` returns in-stock offer count and lowest price for the page's product ids.
4. Entities are mapped to DTOs inside the transaction (`open-in-view` is off) and wrapped in `PageResponse`.

## Data flow: `POST /api/v1/admin/ingestion-jobs` (CSV import)
```text
multipart file
  -> IngestionService: source must exist and be ACTIVE; job row created (RUNNING, own tx)
  -> CsvSourceAdapter: header check, RFC 4180 parse -> SourceRecord(line, key, fields)   [file-level error -> job FAILED]
  -> for each record:
       ListingRecordNormalizer: validate + normalize (money, currency, time, availability, identity attributes)
         invalid -> RowError list (no DB write)
       ListingImportWriter (REQUIRES_NEW, one row = one transaction):
         upsert source_product by (source, external_id) -> find/create store -> find listing
         ObservationPolicy: duplicate | conflict | newer | older
         save listing (current-price projection) + price_observation
         new/changed identity -> MatchingService -> ProductMatcher -> listing status + match_decision
       exception -> RowError (row rolled back, others unaffected)
  -> IngestionJobRecorder.finish: counts + ingestion_errors, status COMPLETED / PARTIALLY_FAILED / FAILED (own tx)
```

Transaction boundaries: job start, each row, job finish. Failure scenarios: bad header or unterminated quote → job
FAILED with an `INVALID_FILE` error; invalid row → permanent row error; same key inserted concurrently by another
import → that row's transaction is tried up to 3 times with backoff and jitter (`TransientRetry`); crash mid-file → committed rows
are kept, `InterruptedJobRecovery` marks the job FAILED at the next start.

## Retrying a job: `POST /api/v1/admin/ingestion-jobs/{id}/retry`
The uploaded file is stored in `ingestion_payloads` when the job starts and deleted when it ends without retryable errors.
A retry locks the old job, creates a new one (`retry_of_job_id`, `attempt` + 1), moves the file to it and replays the
whole file: saved rows count as duplicates, missing ones are written. A paused source, a second retry of the same job, or a job
with only permanent errors gets 409. See DECISIONS.md D22.

## Price alerts
```text
import row (ListingImportWriter) or approved review (MatchingService.review)   [same transaction]
  -> AlertEvaluator.offersChanged(products)
       lock the product row (FOR NO KEY UPDATE) -> best matched, in-stock, not stale offer
       price <= target and not yet triggered -> insert alert_deliveries, triggered = true
       price > target or no usable offer     -> triggered = false
```
If this fails during an import, the row is rolled back and written once more without alerts, so the price is kept (D32).
Creating or changing an alert takes the same product lock, then evaluates it once. See DECISIONS.md D23.

## Source freshness
`GET /api/v1/admin/sources/health` is one SQL query: listings per source grouped into fresh, aging and stale with the same
`FreshnessPolicy` windows as the product pages, plus the last job. Two gauges read the database when they are requested.

## Matching (`rules-v1`)
Candidates: ACTIVE products with the same normalized brand (one query, attributes fetched with it). Any identity
attribute that differs (storage, weight, volume, colour, pack count, form factor) excludes a candidate. Score =
0.30 brand + 0.35 model (exact, or 0.7 credit if the model tokens appear in the title) + 0.20 share of the product's
attributes present on the listing + 0.15 title-token Jaccard. Auto-match needs ≥ 0.85, the model, no missing/extra
attribute and no rival within 0.05. See DECISIONS.md D12.

## Request flow: `GET /api/v1/listings/{id}/price-history`
Bounded window (default 90 days, max 366), `count` query first (max 1,000 points, else 400), then one ordered
range query on the `(listing_id, observed_at)` unique index. `PriceHistorySummary` computes lowest, highest,
first→latest `PriceChange` (BigDecimal, percent HALF_UP to 2 decimals) and the number of drops. Freshness comes
from `FreshnessPolicy` with the injected `Clock`.

## Request flow: `POST /api/v1/shopping-lists/{id}/optimization-runs`

```text
OptimizationController (validates maxStores 1-5) -> OptimizationService.optimize   [one DB transaction]
  1. ShoppingListService.requireOwned(listId)       list + items + products, scoped to the user (404 otherwise)
  2. ListingRepository.findMatchedByProductIdIn      one query: MATCHED listings with store and source
     drop OUT_OF_STOCK / non-INR; FreshnessPolicy tags FRESH / AGING / STALE
  3. store_cost_rules + store_coupons for the stores that appear (two queries)
  4. ShoppingOptimizer.optimize (pure, clock passed in)
       BASELINE      cheapest offer per item -> group by store -> EffectiveCostCalculator per order
       SINGLE_STORE  each store carrying every item, priced as one order; reasons for the rest
       MULTI_STORE   DFS over all assignments (<= maxStores stores, <= maxCombinations leaves), exact minimum
       recommend cheapest feasible (ties: fewer stores, then simpler plan); summary + warnings
  5. save optimization_runs + optimization_results (recommended lines), then result_json with the run id
  6. Timer nexora.optimization.duration{status}; log line with runId, listId, status, combinations, durationMs
<- 201 Created, Location: /api/v1/optimization-runs/{runId}
```

`GET /api/v1/optimization-runs/{id}` deserializes `result_json`, so a run is reproducible even after prices change.
