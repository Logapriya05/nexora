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

## D6. Day 1 uses a seeded demo user instead of authentication (2026-12-21) (superseded by D20)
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

## D8. Database-backed tests are opt-in until Testcontainers (2026-12-21) (superseded by D19)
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

## D14. Effective-cost model: item shipping per unit, delivery and fees per store order (2026-12-21, Day 3)
- **Context:** The spec defines `effective_cost = item_subtotal + mandatory_shipping + mandatory_fees - eligible_discounts`
  and asks to handle minimum order values and coupon eligibility. Listings already carry `shipping_cost` from the source.
- **Decision:** `listings.shipping_cost` is item shipping per unit (as the source reports it). Order-level rules live in
  `store_cost_rules` (delivery fee, free-delivery threshold on item subtotal, mandatory order fee, minimum order value on item
  subtotal before discounts) and `store_coupons` (FLAT or PERCENT, max discount, min subtotal, validity window, active).
  At most one coupon per order, the best eligible one; a percentage is rounded HALF_UP to paise once; a discount never
  exceeds the subtotal. Optional services are excluded by design and listed in every response's assumptions.
  Stores without rules are priced with zero order-level charges and flagged in warnings.
- **Alternatives:** Per-order shipping only (loses source data); coupon stacking (rarely allowed, much bigger search).
- **Consequences:** `EffectiveCostCalculator` is pure and tested on boundaries (threshold exactly met, 0.01 short, caps,
  expired/future/inactive coupons).

## D15. Three plans, exact bounded multi-store search, cheapest feasible recommended (2026-12-21, Day 3)
- **Context:** The spec asks for a transparent baseline, a single-store plan and, only if stable, a bounded multi-store
  plan verified against exhaustive search. Thresholds and coupons make greedy choices wrong.
- **Decision:** `ShoppingOptimizer` (`plans-v1`) always returns all three plans. Multi-store is a depth-first search over every
  item-to-offer assignment, pruned by `maxStores`, and only run when the assignment count is at most
  `nexora.optimization.max-combinations` (50,000); otherwise it is reported SKIPPED. Recommendation = cheapest feasible plan;
  ties go to fewer stores, then single-store, baseline, multi-store. An item with no valid offer makes the run INFEASIBLE
  (stored, 201) with the item named, rather than silently dropping it.
- **Alternatives:** Integer programming / DP (not justified for lists of 25 items and a handful of stores; harder to explain);
  greedy only (wrong around free-delivery thresholds, shown by a test).
- **Consequences:** A unit test compares the search with an independent odometer brute force on 300 seeded random cases
  (1–4 stores, 1–4 products, 0–2 listings per store, random fees, thresholds, minimums and coupons): all equal, and the
  baseline and single-store totals are never below it. The bound keeps worst-case latency predictable.

## D16. Optimization runs store their full explained response (2026-12-21, Day 3)
- **Context:** "Explain its result" and reproducibility: prices change after a run.
- **Decision:** `optimization_runs.result_json` (JSONB) holds the exact response; `GET /optimization-runs/{id}` replays it.
  The recommended lines are also kept relationally in `optimization_results` for queries.
- **Consequences:** DTO changes must stay backward compatible with stored JSON (or bump `algorithm_version`).

## D17. Observability with what Spring Boot already ships (2026-12-21, Day 3)
- **Decision:** springdoc-openapi (the only new dependency) for `/v3/api-docs` and Swagger UI. Spring Boot structured
  logging (`NEXORA_LOG_FORMAT=logstash|ecs`), SLF4J key/value pairs, and a `RequestIdFilter` that puts `requestId` in the MDC
  and echoes `X-Request-Id` (client ids accepted only if `[A-Za-z0-9-]{1,64}`). Micrometer metrics exposed through
  `/actuator/metrics`: `nexora.optimization.duration{status}`, `nexora.ingestion.duration{status}`, `nexora.ingestion.rows{outcome}`.
- **Alternatives:** logstash-logback-encoder (extra dependency, Boot now does this); Prometheus registry (Phase 2 with CI/deploy).

## D18. No Redis on Day 3 (2026-12-21, Day 3) (changed by D43)
- **Context:** The spec allows Redis cache-aside "only for a demonstrated hot read".
- **Decision:** Not added. No read has been measured as hot: product detail and listings are single indexed queries, and an
  optimization run takes about 0.1 s and depends on the latest prices, so caching it would add staleness for little gain.
- **Consequences:** No cache invalidation or Redis-outage behaviour to reason about yet. Phase 2 measures latency first,
  then adds cache-aside for product detail/comparison summaries with documented key, TTL, invalidation on price update and
  database fallback.

## D19. Testcontainers in `verify`, Docker-free `test`; replaces D8 (2026-12-21, Phase 2)
- **Context:** Opt-in database tests (D8) were easy to forget and ran against the developer's own database.
- **Decision:** Integration tests are `*IT` classes run by Failsafe in `mvn verify` against a `postgres:16-alpine` container.
  One shared Spring context (`@PostgresIntegrationTest`) means one container for all application tests; `MigrationIT` has its
  own. `mvn test` runs only unit and web-layer tests. `NEXORA_IT_DB` is removed.
- **Alternatives:** H2 (does not support this schema: JSONB, partial PostgreSQL behaviour); skip when Docker is missing
  (CI could go green without running them).
- **Consequences:** `verify` fails without Docker, on purpose. Redis is not in the test setup because the app has no Redis (D18).

## D20. Session cookie, not JWT; roles re-read on every request; replaces D6 (2026-12-21, Phase 2)
- **Context:** The spec asks for login, roles and server-side ownership checks. There is one backend and one browser client on
  the same origin. The owner chose session cookies over JWT.
- **Decision:** Spring Security with an HttpOnly, SameSite=Lax session cookie and BCrypt. CSRF uses the cookie-to-header
  pattern (`XSRF-TOKEN` / `X-XSRF-TOKEN`), also on login. The session id changes at login. `AccountRefreshFilter` reloads the
  account per logged-in request, so a removed role or disabled account takes effect immediately. Services take the user id
  only from `CurrentUser`. Another user's list is 404, not 403. Paths without a rule need a login.
- **Roles:** `user_roles` with a check constraint (USER, REVIEWER, ADMIN) and a Java enum. No separate `roles` table as the spec
  sketches: roles only mean something when code checks them, so rows added at runtime would do nothing.
- **Demo accounts:** seeded without a password, so the repository has no working login. Each has its own variable (`NEXORA_DEMO_PASSWORD`,
  `NEXORA_REVIEWER_PASSWORD`, `NEXORA_PARTNER_PASSWORD`, `NEXORA_ADMIN_PASSWORD`), used only while no password is stored: a restart never resets one.
- **Alternatives:** JWT (no server state, useful with several services or mobile clients; needs expiry, refresh and a
  revocation list to match the immediate logout above, and safe token storage in the browser).
- **Consequences:** One extra primary-key query per logged-in request. Sessions are in memory, so scaling out needs a
  shared session store.

## D21. Audit rows commit with the action; reviewers lock the listing (2026-12-21, Phase 2)
- **Context:** Review decisions, new sources and imports change shared data, so it must be clear who did them.
- **Decision:** `AuditService.record` uses `Propagation.MANDATORY`: the audit row is written in the caller's transaction, so there is
  never an action without its row or a row for an action that failed. `match_decisions` stays the matching history (with
  scores, also automatic); `audit_events` records only what people did. A decision loads the listing with
  `SELECT ... FOR UPDATE`, so of two simultaneous decisions the second waits and then gets 409.
- **Alternatives:** Audit after commit or through an event listener (can lose rows); optimistic `@Version` (every import that
  updates a price would then conflict with a reviewer).
- **Consequences:** If the audit insert fails, the action fails too. Removing the lock makes
  `ReviewAuditIT.onlyOneOfTwoSimultaneousDecisionsWins` fail, which was checked.

## D22. Retry replays the stored file; only temporary failures are retried (2026-12-21, Phase 2)
- **Context:** The spec asks for bounded retries with backoff, no endless retry of permanent errors, and a safe rerun of a failed
  job without duplicating successful work.
- **Decision:** Two levels. Inside a job, `RowRetry` repeats one row's transaction up to 3 times (50 ms, 100 ms, with jitter)
  only for unique-key races, serialization failures, deadlocks and lock timeouts. After a job, an admin can retry it once if at
  least one error is retryable; the file is replayed as a new job and idempotency (D11) skips what is already saved.
  The file is kept only while a retry is possible. Jobs left RUNNING by a crash are failed at startup and become retryable.
- **Alternatives:** Store only the failed rows (smaller, but cannot recover a crash, where the failed rows are unknown);
  Spring Batch restart metadata (more tables and concepts than 5,000 rows need); re-upload by hand (the previous state).
- **Consequences:** A replay also re-reads good rows. Tested by killing the server with `kill -9` during an import: 163 of
  1,500 rows were saved, and the retry added exactly the other 1,337.

## D23. In-app alerts, evaluated in the transaction that changes the price (2026-12-21, Phase 2)
- **Context:** The spec asks for price alerts that do not notify twice when an import is repeated or runs in parallel.
- **Decision:** An alert belongs to a product and compares its best usable price (matched, in stock, not stale) with a target. It
  fires once, and is armed again when the price goes above the target. `AlertEvaluator` runs in the transaction of the import
  row or review approval, so a price and its notification are saved together or not at all. Evaluation, and creating or
  changing an alert, first lock the product row, so an alert created or resumed during an import cannot miss its price.
  `UNIQUE (alert_id, observation_id)` is a second guard in the database.
- **Alternatives:** A scheduled scan (late, and rereads everything); an event after commit or a message broker (needs an outbox to
  not lose events, and there is only in-app delivery); email (outside service and real addresses).
- **Consequences:** Imports of the same product take turns for the length of one row, and each saved price costs a few more
  queries. An alert failure fails its row (changed by D32).

## D24. Trigram and sort indexes, chosen by measurement; still no cache (2026-12-21, Phase 2) (the cache came with D43)
- **Context:** Search used `LIKE '%term%'` without an index, and imports were slow. Measured on 100,000 listings with the same
  PostgreSQL limits as `docker-compose.yml` (64 MB shared buffers, 256 MB memory).
- **Decision:** `pg_trgm` GIN indexes on `lower(...)` for product and listing search, B-tree indexes for the default product and
  price sort orders. The listing search index has `fastupdate = off`. The matching query compares `lower(brand)` so that it uses
  the index that already existed. Numbers and plans: [docs/performance](docs/performance/README.md).
- **Not added:** an index for the listing title sort (about 80 ms, rarely used); Redis (D18): the reads it would cache take about
  7 ms.
- **Alternatives:** PostgreSQL full-text search (ranks words, but does not find part of a model number like `m12`);
  Elasticsearch (another service to run and keep in sync).
- **Consequences:** 19 MB of extra indexes; the listings table and its earlier indexes were 26 MB. Import speed did not change measurably. The database
  user must be allowed to run `CREATE EXTENSION pg_trgm`; the owner of the database is.

## D25. One hardened container serves the API and the page (2026-12-21, Phase 2)
- **Context:** The app should start with one command on an 8 GB laptop, with safe defaults.
- **Decision:** A multi-stage `Dockerfile` builds the React files into the Spring Boot application, which serves them. The browser sees
  one origin, so the session cookie and CSRF header work as in development. The container runs as an unprivileged user with a read-only
  filesystem, no Linux capabilities, `no-new-privileges` and a 512 MB limit. Published ports listen on 127.0.0.1 only. The app is
  in the Compose profile `app`, so `docker compose up -d db` still starts only the database. CI builds and starts the image.
- **Alternatives:** nginx in front (one more container and configuration file; useful later for HTTPS and caching); Spring Boot
  buildpacks (less to maintain, but slower and larger, and no frontend step).
- **Consequences:** A frontend change needs a new application image. Tests do not run in the image build but in CI.

## D26. Offer filters use EXISTS on one offer; seller histories stay separate (2026-12-22)
- **Context:** The spec asks for catalog filters by seller, price, availability and freshness, and for a product price history.
- **Decision:** One matched offer must meet all offer filters, checked with one `EXISTS` subquery. Joining offers would repeat products and
  break paging; separate checks would accept a product because store A is cheap and store B is in stock. Without an availability
  filter only in-stock offers count, because that is the price shown. The product price history returns one series per seller.
- **Alternatives:** A stored `lowest_price` column on products makes price sorting fast, but every import and review must then keep it
  correct, and freshness changes with time. Not worth it at the current size (about 150 ms with 20,000 products).
- **Consequences:** Sorting by price reads the offers of all matching products; other searches stay near 15 ms.

## D27. The job table is the queue; fetched sources get their own retry policy (2026-12-22) (D44 adds Kafka as an option)
- **Context:** The spec asks for a second source, bounded retries for timeouts and rate limits, and a scheduled worker or job queue.
  Kafka is optional there.
- **Decision:** `ingestion_jobs` rows with status PENDING are the queue. One scheduled worker takes the oldest job of an active source with
  `FOR UPDATE SKIP LOCKED`, so a second instance could help without taking the same job. A partial unique index allows one
  unfinished fetch per source. `SourceFetcher` reads one page; the service repeats a page up to 4 times on timeout, connection
  failure, 429 or 5xx, with doubling jittered delays, and waits for `Retry-After` up to 30 s. Other 4xx answers and unreadable
  JSON fail at once. All pages are read before the first row is saved.
- **The mock seller** is an endpoint of this application, reached over real HTTP. Its prices depend only on the product and the hour,
  so a second fetch within the hour is all duplicates.
- **Alternatives:** Kafka or RabbitMQ (another service on an 8 GB laptop for a few jobs a day); `@Async` threads (queued work is lost on
  restart); saving page by page (a source that fails halfway leaves a mix of new and old prices).
- **Consequences:** Jobs start up to one second late. The scripted CSV import still answers with the finished job unless `async=true`.

## D28. A partner owns sources; someone else's source looks missing (2026-12-22)
- **Context:** The spec has a store or data partner who submits a feed and sees only the partner's own results.
- **Decision:** `sources.owner_id` names one partner. `/api/v1/partner/**` needs the PARTNER role, and every query there also filters by
  owner, so a role alone gives access to nothing. A source or feed of someone else answers 404, not 403, so ids reveal nothing.
  Partner uploads use the same importer and queue as administrators and always run in the background.
- **Roles** are changed by administrators, never for their own account, so the last administrator cannot lock everybody out.
  The rows of all administrators are locked during a change, which covers two administrators demoting each other at the same time.
- **Alternatives:** API keys for partners (needed for automatic uploads, but another secret to issue, store and revoke); a
  many-to-many table of partners and sources (no use for it yet).

## D29. A reviewer creates products; the rules then look at waiting listings again (2026-12-22)
- **Context:** For a listing without a match the spec allows creating a product or holding it for review "according to policy".
- **Decision:** The policy stays: hold, never create automatically, because a wrong product splits the price comparison. A reviewer
  creates it from the listing in one step. The identity attributes are copied from the listing and cannot be typed, so product and
  listing cannot contradict each other. Waiting listings of the same brand are then matched by the normal rules.
- **Duplicates:** the same brand, model and attributes answers 409. Spelling is compared in Java, so a unique constraint cannot
  help; a PostgreSQL advisory lock per brand makes simultaneous requests take turns.
- **Consequences:** Listings already in NEEDS_REVIEW are not matched again; the reviewer picks the new product for them.

## D30. Rate limits are token buckets in the application's memory (2026-12-22)
- **Context:** The spec asks for limits on search, import and alert endpoints; login needs one against guessing passwords.
- **Decision:** A filter inside the security chain keeps one token bucket per caller and group of endpoints. The caller is the user, or
  the address for guests. Login, registration and password change always count per address. Refused requests get 429, a
  `Retry-After` header and the metric `nexora.rate.limited`. Every limit is a setting, and 0 switches it off.
- **Alternatives:** Bucket4j or Redis counters (needed once several instances share a limit; one instance does not need another
  dependency); limits in a reverse proxy (cannot see who is logged in).
- **Consequences:** A restart resets the counters. Behind a proxy `NEXORA_FORWARD_HEADERS=NATIVE` is needed, otherwise all
  guests share one limit. It is off by default because the header could be forged without a proxy.
- **Password change:** the account carries a version number that the session remembers. A new password raises it, which ends every
  other session at its next request.

## D31. Free hosting on Render and Neon, with a class archive in the image (2026-12-22)
- **Context:** The owner wants NEXORA online for free. Render's free plan has 0.1 CPU and 512 MB and sleeps after 15 minutes; its free
  database is deleted after about a month, so the data is on Neon's free plan.
- **Measured** in a container limited to 0.1 CPU and 512 MB, until the health check answered: 265 s as it was, 127 s with only the quick JIT
  compiler (`TieredStopAtLevel=1`), 90 s with a class data sharing archive as well. The finished image took 101 s. Memory was 262 MB
  after a few requests.
- **Decision:** The image build starts the application once without a database and stores the parsed classes (100 MB more in the image).
  Every installation uses that. The compiler setting is only in `render.yaml`, because it makes a busy server slower.
- **Alternatives:** GraalVM native image (starts in under a second, but builds for minutes, needs far more memory to build and extra
  configuration for reflection); a paid plan; a small free virtual machine (needs a payment card and its own maintenance).
- **Visitor addresses:** Render sends `X-Forwarded-For: visitor, Cloudflare, internal`. Tomcat takes the last address that is not internal, which
  is Cloudflare's, so strangers would share the login limit of D30. `render.yaml` reads `CF-Connecting-IP` instead. Render does not document
  this order; two other projects measured it. Confirmed on the live site on 2026-12-22: one address was refused after its limit (429) while others were let
  through, forged `X-Forwarded-For` made no difference, and a forged `CF-Connecting-IP` was refused by Cloudflare (403).
- **Consequences:** The first visit after a quiet spell still waits one to three minutes. Demo data only: no backups.

## D32. A failed alert does not cost the price (2026-12-22)
- **Context:** Under D23 a fault in the alert code rolled back the price that triggered it. A price is a fact; a notification is a convenience.
- **Decision:** The normal path stays one transaction. If only the alert part fails (after the usual retries), the row is written again
  without alerts, the failure is logged and counted in `nexora.alerts.failures`, and the import goes on. The alert keeps its state, so
  the product's next price change delivers it.
- **Alternatives:** A savepoint inside the transaction (JPA marks the whole transaction as failed, so it cannot continue); alerts in a
  separate transaction after the commit (a crash between the two loses the notification without a trace); a queue table for
  notifications (right for email or push, more than in-app delivery needs).
- **Consequences:** A notification can be late, but never announces a price that was not saved.

## D33. A simulated market and private demo accounts for the live site (2026-12-22)
- **Context:** With 9 products and fixed old prices the live site looked unfinished, and the best part needed an account and some typing. No
  source of real shop prices was found whose terms allow this use.
- **Decision:** `NEXORA_SHOWCASE=true` adds 157 products, 8 stores and a source whose prices are calculated. A price is a pure function of offer and
  day, so a day can be calculated again, or later, with the same result. Today's prices use the same import, matching and alerts as every other source.
- **Past prices** (60 days at first, later the days the application slept through) are written directly into the history, all offers of a day in one
  statement. An old price must not change the current one or notify anybody, and 31,000 single transactions would take too long on a tenth of a processor.
- **Schedule:** the application looks at what is stored instead of trusting a timer, because free hosting may be asleep at 06:00.
- **Demo accounts:** one per visitor instead of a shared one, so visitors cannot disturb each other. They have the USER role, no password, and are deleted
  after a day. Starting one counts towards the login limit.
- **Honesty:** one note at the top of every page replaces a "synthetic" badge on every row.
- **Off by default,** so tests and the walkthrough keep a small data set with fixed numbers.
- **Measured** with 0.1 CPU and 512 MB: start 89 s; first day imported and history filled 104 s after that; start page 0.2 s; starting a
  demo account 2.1 s; comparing 8 items in 4 stores 1.3 to 3.7 s; 264 MB of memory.
- **Consequences:** about 520 new prices a day. The live site allows 300,000 combinations in the multi-store search instead of 50,000.

## D34. Real mandi prices, next to the shop offers instead of among them (2026-12-22)
- **Context:** The site had only simulated prices. data.gov.in publishes the day's wholesale prices of India's agricultural markets under a licence
  that allows this use. The Department of Consumer Affairs also publishes shop prices, but asks for permission first and has no API.
- **Decision:** A module of its own with its own tables and page. The price of 100 kg of loose tomatoes at a market is not an offer for a product in the catalog;
  mixing them would make wholesale look like the cheapest shop and break "never merge different things".
- **Not the normal import:** that one saves a row per transaction and matches it to a product. 17,000 rows a day need neither, so they are written
  in chunks of 2,000 with arrays, in one transaction. A visitor sees the old day or the new one, never half of it.
- **Cleaning:** only impossible rows are rejected. A rule "eight times the median is wrong" was tried on the first day: it found 19 rows, among them
  cashew nuts in Mumbai at a believable price where the other markets were the odd ones. The median makes such a rule unnecessary.
- **Storage:** names once in `mandi_series`, prices with a number of it. The first day took 1.8 MB plus 4.4 MB of names. Single prices are deleted after 30 days
  and the medians stay, because the free database holds 0.5 GB.
- **Schedule:** due when no fetch has succeeded since the last 21:00 in India, checked every minute; half an hour of pause after a failure. A GitHub workflow wakes the
  sleeping site for it.
- **Changed on 2026-12-23:** the first scheduled evening read 16,977 rows of which 1,171 were repeats. The source has no fixed order, so repeats can
  mean that other rows were missed; the feed is then read up to twice more and the results are joined. GitHub had not started the workflow after 40 minutes (the
  morning one came six hours late), so there are four start times now.
- **The key** can only be sent in the address, so exceptions of the HTTP client are replaced by own messages; a test checks that no log line contains it.
- **Alternatives:** scraping agmarknet.gov.in (it answered our request with 403); simulating more (not real).
- **Consequences:** a second kind of price that alerts and shopping lists do not know. The site depends on a personal key in Render.

## D35. Failed alert checks are stored and repeated (2026-12-22)
- **Context:** Under D32 a failed check left only a log line and a counter, and the user waited for the next price change.
- **Decision:** Table `alert_failures`, one open row per product, with the reason, the number of attempts and the job. Every minute the check is repeated through the
  same `AlertEvaluator`; after five attempts it is given up. Checking twice cannot notify twice, because of the unique key on deliveries.
- **The reason is the kind of error only.** Database messages can contain data; the full error is in the log.
- **Alternatives:** a message queue (another server for a rare event); repeating without a limit (a permanent fault would fill the log).
- **Consequences:** if the database is down, the failure cannot be stored either; then D32 still holds.

## D36. A decision can be corrected, not deleted (2026-12-22)
- **Context:** A wrong match, automatic or manual, could only be repaired with SQL.
- **Decision:** `REASSIGN` moves a matched or rejected listing to another product, with the same check against different variants. The old decision stays and a new one is
  added, with an audit entry that names both products. The prices belong to the listing, so they move along. Alerts of both products are checked.
- **Alternatives:** putting the listing back into the queue (it would leave the page until somebody decides again).

## D37. Module borders are tested, without exceptions (2026-12-22, last circle removed 2026-12-23)
- **Context:** `catalog` used the normalizer inside `matching`, `audit` and `identity` used each other, `catalog` and `pricing` used each other, and rules about sources
  were in a controller.
- **Decision:** The normalizer is its own package without dependencies. `audit` stores the id of a person and asks through its interface `AuditActor`, which `identity`
  implements. `SourceService` has the rules. `ArchitectureTest` reads the imports and allows no circle.
- **`storefront`:** the start page and the product pages need both products and prices, so they moved out of `catalog` into a module above both. `catalog` knows nothing about
  prices any more. Addresses and answers of the API are unchanged.
- **Alternatives:** ArchUnit or Spring Modulith (a dependency for a test of 40 lines); separate Maven modules (more build files, same rule).

## D38. Length and generation are identity attributes (2026-12-22)
- **Context:** A 43 inch and a 55 inch television differ only in the model text.
- **Decision:** `length_mm` and `generation`, read only when the title states exactly one. The rules are now `rules-v2`; decisions made before keep `rules-v1`.
- **Existing data:** the simulated catalog adds the new attributes to its products at the start, before the next import. Tried on a copy with the old data: all 14 offers
  concerned were matched again automatically, and none went to review.

## D39. "Buy now or wait" compares with the past and does not predict (2026-12-22)
- **Removed again by D59.**
- **Context:** The product page showed 60 days of prices but left the conclusion to the visitor.
- **Decision:** The lowest price now is compared with the median of the daily lowest prices of the last 60 days. At least 3 % below is `BUY_NOW`, at least 3 % above
  is `WAIT`, between them `USUAL_PRICE`. With fewer than 14 days there is no advice. The page shows the numbers behind the verdict.
- **Median, not average:** a few days of a deep offer pull the average down, and an ordinary price would then look dear.
- **Same stores on both sides:** only stores that have the product in stock now, with a price that is not stale. A cheap store that is sold out would make today look dear.
- **Gaps:** a store that was not seen on a day counts with its last price for up to 7 days. A day on which no store was seen does not count at all.
- **One row per store and day** comes from the database, so a source that reports every minute does not fill the memory. No new table or index.
- **Checked** on every product and day of a simulated year (`ShowcaseAdviceTest`): a price at least 3 % lower followed within 14 days in 96 % of the cases after `WAIT`,
  70 % after `USUAL_PRICE` and 39 % after `BUY_NOW` (97 %, 76 % and 44 % since the catalog is groceries only, D58). The simulated offers come back regularly, so this is no evidence for real shops.
- **Alternatives:** a forecast or a trained model (60 simulated days cannot support one, and it could not explain itself); the lowest price ever as the measure (almost every
  day would say wait).

## D40. The start page is shared for a minute, in the application's memory (2026-12-22) (with Redis: D43)
- **Context:** With a million prices the start page took 0.7 to 0.8 s, and over 2 s with ten visitors at once. It is the same for everybody, but was worked out for each one.
- **Decision:** First the query: the unique index of `price_observations` also carries the price (V15), so averages need no visit to the table. Then `HomePage` keeps the
  result for 60 seconds (`NEXORA_HOME_REFRESH`). When it expires, one visitor reads and the others wait for that result.
- **Why both:** without the index the one who refreshes would wait 0.7 s; without sharing every visitor would still wait 0.3 s. Numbers: [docs/performance](docs/performance/README.md#after-the-fix).
- **Alternatives:** Redis (another server for one value, and there is one instance; D18 and D24 still hold); a second index next to the unique one (the same columns twice);
  a table of daily averages (every import would have to keep it right); clearing the result after each import (a row-by-row import would clear it all the time).
- **Consequences:** new prices appear on the start page up to a minute late; product pages are not affected. The index is about 60 % larger. V15 locks the table while it builds.

## D41. Newer libraries than Spring Boot 3.5.16 brings, and four accepted findings (2026-12-23)
- **Context:** The first run of the vulnerability check found 28 known vulnerabilities, 18 of them high or critical. Open-source support of Spring Boot 3.5
  ended with 3.5.16 (June 2026), so nobody updates the versions it chooses.
- **Decision:** `backend/pom.xml` sets fixed versions of Tomcat, Jackson, the PostgreSQL driver, Log4j API and Commons Lang, each within the same major line. That closes
  every finding outside Spring itself.
- **Accepted:** five findings in Spring are fixed only in Spring Boot 4 or in paid releases. Four are high or critical, and each needs a part that NEXORA does not use:
  `EndpointRequest`/`PathRequest`, `XsltView`, view fragments as server-sent events, and WebFlux on Jetty. `scripts/check-dependencies.mjs` names them with the reason and
  prints them in every run. `ArchitectureTest` fails if the code starts to use one of the classes. The fifth is moderate and concerns forms rendered on the server.
- **Alternatives:** Spring Boot 4 now (the lasting answer, but a new major version of Spring, Jackson and springdoc: a change of its own); ignoring by library instead of by finding
  (would hide the next one).
- **Consequences:** a new finding in Spring 6.2 will probably have no free fix. Then the move to Spring Boot 4 is due.

## D42. Spring Boot 4.2 instead of 3.5 (2026-12-23)
- **Context:** Spring Boot 3.5 gets no free fixes since June 2026, and four high or critical findings in it had to be accepted (D41). The build spec names Spring Boot 3.x;
  it was written for a version that was still supported.
- **Decision:** Spring Boot 4.2.1 with Spring Framework 7.1, Spring Security 7.2, Hibernate 7.4, Tomcat 11, Jackson 3.1 and springdoc 3.3. Free fixes until December 2027.
  The version overrides, the accepted findings and their test from D41 are gone.
- **Kept on purpose:** errors still name the called path (`instance`). Spring 7.1 no longer fills it in, so `ProblemInstanceAdvice` does.
- **Changed for clients:** errors without a type of their own leave out `"type":"about:blank"` (the standard says the same when it is missing); text after the end of a JSON
  body is refused with 400; `/actuator/health/liveness` and `/actuator/health/readiness` answer.
- **Jackson 3:** a missing value for a primitive field is an error, no longer 0 or false. The mock seller's `inStock` is therefore a `Boolean`, so that an incomplete product
  is still reported as one failed record and does not stop the whole import.
- **Alternatives:** 4.0 (free fixes end on 2026-12-31); 4.1 (July 2027); keeping Jackson 2 with the bridge module (already deprecated).

## D43. Redis as an optional shared cache for two measured reads (2026-12-23)
- **Context:** D18, D24 and D40 left Redis out: most pages take 5 to 20 ms, and one server can keep the start page in its own memory. The owner now wants Redis in the
  project. One read was still slow: products sorted by price, about 120 ms alone and 290 ms with ten visitors, because it reads the offers of every matching product.
- **Decision:** `SharedCache` does cache-aside for that list and for the start page, and for nothing else. Without `NEXORA_REDIS_URL` it does not exist and the application works as before;
  the free hosting runs that way.

| Question | Answer |
|---|---|
| Key | `nexora:v1:<cache>:<generation>:<key>`; for a search the key is a SHA-256 of its filters, order and page |
| Value | the API answer as JSON. `v1` is the format and is raised when a cached record changes |
| Longest age | 60 s (`NEXORA_CACHE_TTL`, start page `NEXORA_HOME_REFRESH`) |
| Cleared by | the end of an import that saved prices or failed, a review decision, a new product, a new or renamed category; always after the commit |
| How | the generation is a counter in Redis. Raising it puts all older answers out of use at once; they expire by themselves |
| Redis fails | commands give up after 200 ms, the answer comes from PostgreSQL, and Redis is left alone for 10 s. The health check stays UP |
| Many visitors at once | in one instance the first one reads and the others wait for that result |

- **Why a generation and not deleting keys:** one price can move a product on any page of any filter, so the affected keys are unknown. It also closes a race: a reader that began before the
  import stores its answer under the old generation, where nobody looks.
- **Limits:** while a long import is still running, its first prices can be missing from the list for up to 60 s. If Redis is away at the moment of clearing, the same 60 s apply.
- **Not cached:** product pages, offers and price history (5 to 15 ms) and text searches (too many different ones). Sessions and rate limits stay in memory (D20, D30).
- **Alternatives:** a `lowest_price` column (D26) would make the list fast without a cache, but every import and review must keep it correct. Spring's `@Cacheable` needs
  less code, but the generation, the pause after a failure and the hit ratio per cache would have to be added to it anyway.
- **Result:** 288 to 3 ms (median, ten visitors). The start page did not get faster, because it was already shared in memory; with Redis several instances share it.

## D44. Kafka as an optional way to hand out import jobs (2026-12-23)
- **Removed again by D59.**
- **Context:** D27 chose the job table as the queue, and for a few imports a day that is enough. The owner wants Kafka in the project. The build spec asks for a reason and for
  consumers that can take a message twice.
- **What it is good for here:** the worker looks into the table once a second and runs one job at a time. With Kafka a job starts as soon as it is saved, and up to three sources are
  imported at the same time, by one instance or several. Messages survive a restart of the application. The same could be built with PostgreSQL (`LISTEN/NOTIFY` and more workers), so
  this is a choice of the owner, not a need of the current load.
- **Decision:** After the commit, `KafkaJobQueue` sends the job's id to the topic `nexora.import-jobs` (3 partitions, key = source, so jobs of one source keep their order). The table stays the truth.
  - **A message twice:** the consumer locks the row and runs it only if it is still `PENDING`. The second message finds it taken.
  - **A message lost**, or Kafka down: the worker takes jobs that wait longer than 30 s from the table. No outbox table is needed, because the waiting row is one.
  - **An unreadable message:** logged and skipped. **PostgreSQL away for a moment:** three more tries, then the message is dropped and the row still waits.
  - **A crash during an import:** the job is marked as failed at the next start and can be retried, as before (D22). The repeated message finds it finished.
- **Without compression:** the three compression libraries of the Kafka client are left out. The messages are a few digits long, and `lz4-java` and `snappy-java` had known high vulnerabilities on
  this day. Compressed messages in this topic could not be read.
- **Off by default:** without `NEXORA_KAFKA_SERVERS` nothing connects and the worker does everything, which is how the free hosting runs.
- **Alternatives:** price-change events for the alerts (D23: they are saved together with the price, and an event would only make that weaker); carrying the file in the message (up to 5 MB, and a second truth).
- **Consequences:** a job can wait 30 s when Kafka is down, and an upload up to one second. Imports of the same source can overlap if the worker helps out; that is safe, because rows are
  deduplicated and an older price never replaces a newer one. The broker takes about 180 MB of memory, and `apache/kafka-native` is meant for development, not production.

## D45. Price history as a CSV file, with formulas switched off (2026-12-23)
- **Context:** The price history could only be looked at. A spreadsheet is the usual next step, and store and product names in it come from sellers. A spreadsheet runs a cell that starts with `=`, `+`, `-` or `@`
  as a formula, which can send data to a stranger (CSV injection).
- **Decision:** `GET /products/{id}/price-history.csv` with the same limits as the JSON answer. `CsvWriter` puts an apostrophe in front of a text that starts like a formula, also after spaces, tabs or line breaks,
  and quotes every text. Numbers are written as numbers. Each line says whether the price is simulated.
- **Alternatives:** removing the character (changes names silently); an Excel file (another library).
- **Consequences:** such a name keeps its apostrophe if the file is read by a program. The file is for people, not for importing it again.

## D46. Optimistic locking for categories (2026-12-23)
- **Context:** Two administrators could open the same category, and the second one to save replaced the first one's name without seeing it. Nobody waits in the database here: minutes pass between reading and saving,
  so a row lock (D21) cannot help.
- **Decision:** `categories.version` (V19, `@Version`). The page sends back the version it read; a different one is answered with 409 and the current name. If two saves arrive at the same moment, both see the old version, and
  the condition `where version = ?` in Hibernate's update refuses the second.
- **Not used elsewhere:** listings keep row locks, because imports update them all the time and would collide with reviewers (D21). Lists and alerts have one owner.
- **Consequences:** `version` is required when renaming a category, which is a change for other clients of the API.

## D47. Prometheus and Grafana as an option, read with a token (2026-12-23)
- **Context:** The metrics existed (D17), but only as single numbers that restart at zero.
- **Decision:** the Compose profile `monitoring` starts Prometheus (keeps 7 days) and Grafana with one ready dashboard from `monitoring/`. Prometheus cannot log in with a session, so `/actuator/prometheus` has a filter chain of
  its own that accepts one token, `NEXORA_METRICS_TOKEN`. Without a token it is closed. The token opens nothing else.
- **Request times** are counted at nine limits from 10 ms to 5 s, which is enough for a 95 % line and much smaller than Micrometer's full histogram. Below 10 ms the line is an estimate.
- **Alternatives:** an open endpoint (tells strangers about traffic and errors); a second port for the metrics (the health check of the hosting would move with it).
- **Consequences:** Grafana takes about 160 MB of memory and Prometheus 25 MB, and both images together are a download of about 350 MB. Not used on the live site.

## D48. Delivery of the page: cached files, a content security policy, HEAD (2026-12-23)
- **Context:** A check of the live site found three gaps. Browsers loaded the script, fonts and pictures again on every visit, because Spring Security forbids caching everywhere. Nothing told the browser which scripts may
  run. `HEAD /` was answered with 401, which link previews and uptime checks take for a site that is down.
- **Decision:** `/assets/**` may be kept for a year, because the build puts a hash of the content into every file name; `index.html` and the API stay uncached. The policy allows only files of this address and `data:` pictures.
  `HEAD` is open for the files of the page.
- **Private, not public:** the first answer to a visitor carries the CSRF cookie, which a shared cache in front of the site must not keep.
- **Not open:** `HEAD` on the API, which the rate limits do not count.
- **Consequences:** a script, font or picture from another address needs a change of the policy. Swagger UI works, but one inline style of its own is blocked.

## D50. A maker's code in the title counts in full (2026-12-23)
- **Context:** On 1,092 real listings ([docs/matching-accuracy.md](docs/matching-accuracy.md)) only 4.6 % were linked without a person. Sellers split codes differently (`PS-LX350H`, `PSLX350H`), and a model found only in the
  title could hardly reach the threshold.
- **Decision:** Whole words of the title that together spell the model count as the model. If it is a maker's code (one word, at least 6 letters and digits, 3 of them digits), it counts like a model column, unless `for`, `fits` or
  `compatible` stands before it: a case for a camera is not the camera. The rules are now `rules-v3`; earlier decisions keep their version. All other conditions for an automatic link stay.
- **Names keep 0.7:** behind "iPhone 15" another word can follow that makes it a different product.
- **Alternatives:** a lower threshold (links weak title matches too); guessing the maker behind `LG Electronics`, or ignoring a missing colour (more links, but the matcher would guess).
- **Consequences:** 18.7 % linked automatically instead of 4.6 %, 99.0 % of the links right. Stored listings are not matched again because of the new rules, only when their title or attributes change or a product of the brand is created.

## D51. Users can take their data along and delete their account (2026-12-23)
- **Context:** Visitors can register, but an account could only be disabled, and nobody could see everything stored about them.
- **Decision:** `GET /me/export` gives one JSON file: account, preferences, lists, comparisons, follows, alerts, notifications (the newest 1,000 comparisons and notifications).
  `POST /me/deletion` asks for the password again and deletes the account with all of that in one transaction. Every open session ends at its next request.
- **Work for the site stays:** an audit event or match decision needs its author. Such an account is emptied instead: no name, email, password, lists or alerts; only the id is left.
- **Roles:** an account with a role besides USER is refused, so the last administrator cannot vanish by accident.
- **Own module:** `privacy` reads the tables of other modules with SQL. The alternative, a method in each module, would spread one promise over five places. A new table with personal data must be added there.
- **POST, not DELETE:** the password belongs in a body, and a body of DELETE has no defined meaning.
- **Consequences:** deleted for good; there is no waiting time to change one's mind. Copies made before still hold the account ([docs/backup.md](docs/backup.md)).

## D52. Files of failed imports are kept for 30 days (2026-12-23)
- **Context:** The uploaded file is stored so that a failed job can run again. Nobody deleted it when the retry never came.
- **Decision:** Every six hours the files of jobs that finished more than 30 days ago are deleted, and these jobs can no longer be retried. The job, its counts and row errors stay.
- **Consequences:** After that the file has to be uploaded again, which is safe because saved prices are not duplicated.

## D53. The packages of the image are checked too (2026-12-23)
- **Decision:** The weekly check asks osv.dev about the Alpine packages of the finished image, and the image build installs Alpine's newest fixes first.
- **Alternatives:** Trivy or Grype find more kinds of problems, but are one more tool to trust and update. The data for Alpine is the same.
- **Consequences:** Two builds of the same commit can contain different package versions. The Java runtime is not an Alpine package and is not covered.

## D54. Spellings of one maker have one key (2026-12-23)
- **Context:** 173 of 180 real listings without a product had a maker written differently, such as `LG Electronics` and `LG`, or `Tom Tom` and `TomTom`.
- **Decision:** `ProductNormalizer.brandKey` removes company words at the end (`Inc`, `Ltd`, `Electronics` and so on), spaces and punctuation. The database builds the same key with the function `nexora_brand_key` and an index on it
  (V20); `BrandKeyIT` compares the two. If no product has the key, a shorter name the maker starts with is tried (`Canon` for `Canon Camcorders`), for a suggestion only.
- **Alternatives:** a longer list of aliases (never complete); similar spelling by distance (`Novatek` and `Novotek` can be two makers); a stored column written by Java (seeds and SQL changes would miss it).
- **Consequences:** two makers that differ only in such a word are treated as one. Changing the word list needs a migration.

## D55. A product name in the title is weak evidence (2026-12-23)
- **Context:** In a blind test on groceries 57 of 106 automatic links were wrong ([docs/matching-accuracy.md](docs/matching-accuracy.md)). "Lactose Free Whole Milk" was linked to "Whole Milk", and products without a stated size to each other.
- **Decision:** A name that is only found in the title is linked if both titles use the same words and both state more than a colour. Otherwise the listing goes to review, with the words that differ as the reason. Maker's codes and
  model columns are not affected. The rules are now `rules-v5`.
- **Alternatives:** ignoring harmless words such as "original" (nobody can list them); reading ounces (does not solve the missing words).
- **Consequences:** more work for reviewers. 33 right links less on electronics. A second blind test counted 217 of 291 links as right; the other 74 agree in maker, words and size, which only a barcode could tell apart.

## D56. A barcode decides, but only a person teaches it (2026-12-24)
- **Context:** Products with the same maker, words and size differ only in the barcode (D55). CSV files can now have a `barcode` column.
- **Decision:** Only GTINs with a correct check digit count, stored with 14 digits so that UPC and EAN of one product are equal. Numbers a shop gives itself are ignored. A barcode belongs to one product
  and is learned when a reviewer approves or moves a listing or creates a product. Then every listing with it is linked, unless maker or attributes contradict the product. The rules are now `rules-v6`, migration V21.
- **Alternatives:** learning from automatic links as well (one wrong link would spread to every store and look certain); letting the barcode win over contradictions (sellers copy wrong barcodes); a paid barcode
  database (cost, and terms to check); one barcode column on the product (a new package gets a new barcode).
- **Consequences:** the first listing of a barcode still needs a person, or a clear title. Two products cannot share a barcode; the second reviewer gets 409 with the owner. A wrong barcode is corrected by moving the listing, and
  the other listings with it follow. The accuracy of barcode matching is not measured, because the blind test uses barcodes as its truth.

## D58. Groceries only; what leaves is discontinued, not deleted (2026-12-24)
- **Context:** NEXORA is to be about vegetables and groceries. The live database has shopping lists, follows, alerts and comparisons that may point to electronics.
- **Decision:** Electronics, kitchenware and sports goods leave the simulated catalog. Personal care and cleaning stay, because grocery shops sell them. `V106` sets the products and their offers to `DISCONTINUED`; nothing is
  deleted. Search, start page, filters, matching and the listing search leave them out. In an old list such an item says that it is not compared any more, and its page and past prices can still be opened.
- **A category is hidden** when only discontinued products are left in and below it, a store when all its offers are discontinued. An empty new category stays visible.
- **The small demo** has grocery versions of the same cases: 5 kg and 10 kg, a listing without a size, a 25 kg pack that must not be linked. `V106` is a seed migration, because applied files cannot change.
- **Alternatives:** deleting (cannot be undone, and would change people's lists and old comparisons); a filter in the page only (the API and the matcher would still offer electronics).
- **Consequences:** the rows stay in the database. A list with such an item has no comparison until the item is removed. The matcher keeps its rules for storage size and form factor, because its accuracy is measured on real electronics.

## D59. One story: a list, the stores, the cheapest way, and why (2026-12-24)
- **Context:** A visitor could not say after a short look what NEXORA is for. The start page had seven sections. Two parts could not be defended: "buy now or wait", and Kafka.
- **Decision:** The start page explains one example list with the real optimizer and nothing else. It is the list a demo visitor gets, is calculated again at most once a minute and is not stored. Price drops and
  categories moved to the catalog. The optimizer explains itself without the names of its plans.
- **"Buy now or wait" is removed** (D39). Tested on ten years of real wholesale prices, following it was not shown to save money (pull request 40).
- **Kafka is removed** (D44). It only announced jobs that are in a table anyway, and saved up to a second per import. The table with `FOR UPDATE SKIP LOCKED` already survives restarts and lets no two instances
  take the same job. Redis stays, because it was added for a query measured as slow (D43).
- **Shop prices are labelled "Sample data" on every page**; the real government prices have one page of their own.
- **Consequences:** a queued import waits up to a second again, and the worker runs one import at a time. No table changed.

## D60. The best mix of stores is found by branch and bound (2026-12-24)
- **Context:** An audit (docs/audit) found the main fault of the project. The search tried every combination and was skipped above a limit (D15). With six stores that happened from about 10 items on.
  Of 100 lists with 12 items, 63 got "No feasible plan" although a plan existed. The one-store plan could also miss a coupon when a store lists a product twice.
- **Decision:** `StoreMixSearch` (`plans-v2`) first finds the sets of stores that can supply the whole list. Within a set it chooses offers item by item. After each choice it adds up the least the finished order
  can still cost: chosen items, the cheapest offer for the others, charges that cannot be avoided, minus the largest coupons still in reach. If that is not below the best plan so far, it goes no further there.
  The estimate is never too high, so nothing that could win is left out. The one-store plan uses the same search with one store.
- **The limit stays.** `max-combinations` now counts steps (an offer tried for an item). At the limit the best plan found is shown with the note that a cheaper one may exist. Without any plan the page no longer claims that none exists.
- **Alternatives:** a higher limit (time grows by a factor per item); a heuristic (no longer exact); a solver library (a large dependency, and the thresholds are harder to explain).
- **Consequences:** no difference from an independent calculation on 18,525 small random lists, nor on 800 lists of 5 to 25 items from the live-like catalog. A list of 25 items takes about 1 ms instead of being skipped.
  Stored runs keep their old version number and result.

## D61. Row locks where two requests change the same thing (2026-12-24)
- **Context:** The audit found two races. Two imports could both read a listing, both decide that their price is the newest, and the older one could be written last (15 to 40 of 100 listings in a test). Two clicks on "add"
  could both pass the checks of a shopping list: the second got error 500, and the limit of 25 items could be passed.
- **Decision:** `SELECT ... FOR UPDATE`. An import locks the source's product and its listing until the row is saved. Adding to a list locks the list. The second request waits a moment and then decides on what the first one stored.
- **Alternatives:** a version column (the loser has to repeat its work, and imports of the same feed would collide often; it also needs a migration); one lock for all imports (would stop imports that have nothing in common).
- **Consequences:** in six rounds with 100 listings each, none kept the older price; before, 187 did. New rows and new prices are imported as fast as before. Repeating an unchanged file is slower
  (in one test 1,500 rows took 3.1 s instead of 1.6 s), because taking a lock is a small write. The limit of 20 lists per user is still only checked, not locked: passing it by one does no harm.

## D62. What happens when the database goes away (2026-12-24)
- **Context:** The audit stopped the database while NEXORA was running. Every page waited 30 seconds and then answered 500. An import whose end could not be saved stayed RUNNING, and could not be retried until a restart.
- **Decision:** a request waits at most 5 seconds for a connection (`NEXORA_DB_CONNECTION_TIMEOUT`). The answer is then 503 with `Retry-After` and "please try again in a moment", also at login, where the password was never checked,
  and for logged-in visitors, who keep their session. `StoppedJobs` remembers imports whose end could not be saved and saves it once the database answers.
- **Alternatives:** a circuit breaker (one database and one small pool: a short wait does the same); a regular search for old RUNNING jobs (with two instances it could end a job that the other one is still running).
- **Consequences:** the memory is lost if the application stops too, but then the check at the start (`InterruptedJobRecovery`) ends the job. When all connections are busy for 5 seconds, visitors also get 503, which is true.

## D63. Browser tests with Playwright, few and only for the main journey (2026-12-24)
- **Context:** The tests covered the API, but nothing noticed when a page itself broke.
- **Decision:** 12 tests in `frontend/e2e`, run in CI against the finished image. Playwright is a development tool and is not part of the application. Each test makes its own list, so the order does not matter.
- **Alternatives:** unit tests for every component (many tests that break with every change of the layout, and still no proof that page and server fit together); Cypress (does the same; Playwright was already used for the checks by hand).
- **Consequences:** CI takes a little longer. Rare pages are still checked only by hand.
