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
      catalog["storefront: catalog + pricing<br/>search, offers, history"]
      optimization["lists + optimization<br/>cheapest explained plan"]
    end
    mandi["mandi<br/>daily wholesale prices"]
    audit["audit"]
  end

  db[("PostgreSQL 16<br/>Flyway schema")]
  redis[("Redis (optional)<br/>start page, lists by price")]
  kafka[["Kafka (optional)<br/>ids of waiting import jobs"]]

  gov["data.gov.in<br/>official API"]

  csv --> browser
  gov -->|"every evening"| mandi
  security --> mandi
  mandi --> db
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
  read -.-> redis
  ingestion <-.-> kafka
```

## Components

```text
React + TS (development: Vite on :5173 proxies /api; container: served by Spring Boot itself)
      |
      v
Spring Boot modular monolith (:8080)
  storefront -> api (CatalogController, HomeController) -> service (CatalogService, HomeService): product search, product pages, start page
  catalog   -> domain (Category, CanonicalProduct, ProductAttribute); PackSize
  ingestion -> adapter (SourceRecordAdapter, CsvSourceAdapter; SourceFetcher, MockSellerFetcher) -> IngestionWorker (queue) -> service (IngestionService,
               ListingRecordNormalizer, ObservationPolicy, ListingImportWriter, IngestionJobRecorder) -> domain (jobs, errors)
  normalization -> ProductNormalizer [pure]: brand, model and attributes from text; used by matching, ingestion, catalog and showcase
  matching  -> service (ProductMatcher [pure], MatchingService, ReviewQueueService) -> domain (MatchDecision)
               api (MatchReviewController: review queue + decisions)
  pricing   -> domain (Listing, PriceObservation) -> service (PricingService, FreshnessPolicy, PriceChange,
               PriceHistorySummary) -> api (PricingController)
  source    -> domain (Source, Store, SourceProduct) -> service (SourceService) -> api (SourceController)
  lists     -> domain (ShoppingList, ShoppingListItem) -> service (ShoppingListService) -> api (ShoppingListController)
  optimization -> engine [pure: EffectiveCostCalculator, Coupon, ShoppingOptimizer] -> service (OptimizationService:
               loads offers + store rules, runs the engine, stores the run, metrics, logs) -> api (OptimizationController)
               domain (StoreCostRule, StoreCoupon, OptimizationRun, OptimizationResult)
  identity  -> domain (UserAccount, Role) -> service (AccountService, AccountPrincipal, CurrentUser, DemoAccountInitializer,
               UserAdminService) -> api (AuthController, UserAdminController, ProfileController, SecurityConfig, AccountRefreshFilter)
  audit     -> domain (AuditEvent, AuditAction) -> service (AuditService, joins the caller's transaction; AuditTrail reads; AuditActor, implemented by identity) -> api (AuditController)
  alerts    -> domain (PriceAlert, AlertCondition) -> service (AlertEvaluator: called by ingestion and matching; AlertService;
               AlertFailureService: stores and repeats failed checks) -> api (AlertController, AlertFailureController)
  catalog also has CategoryAdminService -> CategoryAdminController; products are created by matching (MatchingService.createProduct)
  follows   -> service (FollowService) -> api (FollowController)
  mockseller -> MockSellerController (synthetic seller API, read by the worker over HTTP)
  mandi     -> MandiUpdater -> MandiFetchService -> MandiClient (data.gov.in) + MandiStore; MandiController reads
  common    -> RateLimitFilter (token buckets in memory, inside the security chain), PageResponse, Problem Details exception handler, RequestIdFilter, Clock
      |
      v
PostgreSQL 16 (schema by Flyway)
```

Modules do not depend on each other in circles; `ArchitectureTest` reads the imports and fails the build otherwise. `privacy` (export and deletion of a user's data) reads the tables of several modules with SQL and
nothing depends on it. `storefront` is on top too: it puts
products (`catalog`) and prices (`pricing`) together for the start page and the product pages, and nothing depends on it.


## Redis and Kafka (optional)
```text
GET /products?sort=PRICE_ASC -> ProductSearch -> SharedCache: generation + stored answer in Redis?
     yes -> answer                    no, or Redis is away -> CatalogService -> PostgreSQL (-> store for 60 s)
import, review or category saved -> CatalogChanged -> after the commit: generation + 1

upload -> ingestion_jobs row PENDING -> commit -> KafkaJobQueue.send(job id, key = source) -> topic nexora.import-jobs
     -> KafkaJobQueue.receive -> lock the row: still PENDING? -> RUNNING -> import
     no message after 30 s, or no Kafka at all -> IngestionWorker takes the row from the table
```
Both are off unless `NEXORA_REDIS_URL` and `NEXORA_KAFKA_SERVERS` are set. PostgreSQL is always the truth. See DECISIONS.md D43 and D44.

## Data model
Diagrams of all tables and the rules the database enforces: [data-model.md](data-model.md).

## Login and authorization
```text
POST /api/v1/auth/login -> CsrfFilter (cookie value = X-XSRF-TOKEN header) -> AuthController
  AuthenticationManager -> AccountService.loadUserByUsername -> BCrypt check
  new session id + new CSRF token -> AccountPrincipal saved in the HTTP session -> JSESSIONID (HttpOnly, SameSite=Lax)

later requests: session -> AccountRefreshFilter (re-reads status and roles, one PK query) -> URL rules in SecurityConfig
  -> controller -> service uses CurrentUser.requireId() -> findByIdAndUserId -> 404 for someone else's list or run
```
Unlisted paths need a login by default. 401 and 403 are Problem Details from `GlobalExceptionHandler`. See DECISIONS.md D20.

## Request flow: `GET /api/v1/products?category=groceries`
1. `CatalogController` (`storefront`) binds and validates params (`size` 1–50, `page` >= 0). Invalid input → 400 Problem Details.
2. `CatalogService` (read-only transaction) expands the category to itself plus descendants,
   builds a `Specification` for active products from the filters present, and loads one page sorted by brand, model, id.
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

## Cancelling a job: `POST /api/v1/admin/ingestion-jobs/{id}/cancel`
Only while it is `PENDING`. The row lock decides against the worker: one of the two gets the job, the other sees that it is gone (409).
The allowed changes of status are in `IngestionStatus.canBecome`; a finished job never changes again.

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
If this fails during an import, the row is rolled back and written once more without alerts, so the price is kept (D32). The failure is stored in
`alert_failures` and the check is repeated every minute, up to five times (D35).
Creating or changing an alert takes the same product lock, then evaluates it once. See DECISIONS.md D23.

## Source freshness
`GET /api/v1/admin/sources/health` is one SQL query: listings per source grouped into fresh, aging and stale with the same
`FreshnessPolicy` windows as the product pages, plus the last job. Two gauges read the database when they are requested.

## Matching (`rules-v6`)
A listing whose barcode belongs to a product is linked to it, even if the title leaves out size or colour. If the maker or an attribute contradicts the product, a
reviewer decides. A listing whose barcode is not among those of the product is not linked to it by text alone. Barcodes are learned only when a reviewer links a
listing or creates a product from it; the other listings with the same barcode are then matched again. A barcode belongs to one product (primary key of
`product_barcodes`), and moving a listing moves its barcode too (D56). Without a barcode the text decides:

Candidates: ACTIVE products with the same maker's key, so that `LG Electronics Inc.` and `LG` are one (one query on an expression index, attributes fetched
with it). A maker that only starts the same (`Canon Camcorders`) gives a suggestion, never a link. Any identity
attribute that differs (storage, weight, volume, colour, pack count, form factor, length, generation) excludes a candidate. Score =
0.30 brand + 0.35 model (exact, or a maker's code such as DSC-W150 in the title; a name there counts in full only if both titles use the same words and state a size, else 0.7 and review) + 0.20 share of the product's
attributes present on the listing + 0.15 title-token Jaccard. Auto-match needs ≥ 0.85, the model, no missing/extra
attribute and no rival within 0.05. See DECISIONS.md D12, D50, D54, D55 and D56, and [matching-accuracy.md](matching-accuracy.md) for measured precision and recall. A reviewer can move a matched or rejected listing to another product later;
the old decision stays and a `REASSIGNED` one is added.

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
  3. store_cost_rules + store_coupons with their products for the stores that appear (two queries)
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
