# NEXORA: Price Intelligence & Shopping Optimization

![NEXORA logo](frontend/src/assets/logo.png)

[![CI](https://github.com/Logapriya05/nexora/actions/workflows/ci.yml/badge.svg?branch=main)](https://github.com/Logapriya05/nexora/actions/workflows/ci.yml)

NEXORA tracks the same product across several sellers, keeps a timestamped price history,
and explains the cheapest way to buy a shopping list. The engineering focus is
backend correctness: safe ingestion, product identity that never merges different variants,
decimal-safe money, and explainable results.

> **Status: complete against the build spec, checked point by point in [docs/spec-check.md](docs/spec-check.md).** Catalog, CSV and network ingestion, conservative matching with a review queue,
> price history with freshness, shopping lists and an explainable optimizer (greedy baseline, single-store and bounded
> exhaustive multi-store plans) work end to end. Login with roles, in-app price alerts, partner feeds, rate limits and import retries are built. It runs at **<https://nexora-h4aa.onrender.com>** (free hosting: the first visit after a pause takes one to three minutes). Redis
> (cache) and Kafka (import jobs) are optional and work on a local machine; the free live site runs without them.
> See [docs/known-limitations.md](docs/known-limitations.md).

All brands, stores and shop prices are **simulated**; the site says so. The page **Mandi prices** is **real**: official wholesale prices from data.gov.in, read every evening. Press **Try the demo** there to compare a ready shopping list without signing up.

## What it does

- Imports prices from CSV files, partner feeds and a seller API. Importing the same data again adds nothing twice.
- Links each seller's listing to one product by brand, model and attributes. 128 GB and 256 GB are never merged; unclear cases go to a reviewer.
- Keeps every observed price with its time and source, and marks old prices as aging or stale.
- Compares a shopping list as one store, several stores or cheapest per item, with delivery, fees and coupons, and explains the result.
- Shows today's biggest price drops, measured against what the same store asked over the last 30 days.
- Says on every product page whether it is a good time to buy or better to wait, by comparing today with the last 60 days.
- Shows real wholesale prices of about 1,800 Indian markets, rejects impossible values and keeps their history.
- Notifies inside the app when a price falls below a target.

[docs/demo.md](docs/demo.md) shows all of it in about four minutes.

## Stack

| Layer | Choice |
|---|---|
| Backend | Java 21, Spring Boot 4.2, Maven (wrapper included), Spring Data JPA, Bean Validation, Spring Security (session cookie), Actuator |
| Database | PostgreSQL 16, schema managed by Flyway (`ddl-auto=validate`) |
| Frontend | React 19 + TypeScript, Vite |
| Cache (optional) | Redis 8, cache-aside with a fallback to PostgreSQL |
| Monitoring (optional) | Prometheus and Grafana, with a ready dashboard |
| Messaging (optional) | Kafka 4, hands out import jobs; PostgreSQL stays the source of truth |
| Local infra | Docker Compose: PostgreSQL, and optionally Redis, Kafka and the whole app in one container |
| CI | GitHub Actions: tests on real PostgreSQL, frontend checks, image build and start |

## Architecture

A modular monolith: one Spring Boot process, one database.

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
    mandi["mandi<br/>daily wholesale prices"]
    audit["audit"]
  end

  db[("PostgreSQL 16<br/>Flyway schema")]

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
```

Modules and request flows: [docs/architecture.md](docs/architecture.md). All tables: [docs/data-model.md](docs/data-model.md).

## Prerequisites

- JDK 21
- Node.js 20.19+ or 22.12+ (Vite 8 requirement)
- Docker Desktop (WSL2 backend on Windows), or a local PostgreSQL 16

## Run everything in Docker

Needs only Docker Desktop. The first build downloads its dependencies and takes a few minutes.

```powershell
copy .env.example .env          # set NEXORA_DB_PASSWORD, and NEXORA_DEMO_PASSWORD (8+ characters) for the demo accounts
docker compose --profile app up -d --build --wait
```

Open http://localhost:8080. Stop with `docker compose --profile app stop`. The database keeps the password of its first start, so
changing `NEXORA_DB_PASSWORD` later has no effect on an existing volume.

## Put it online

[docs/backup.md](docs/backup.md): copy and restore the database.
[docs/deployment.md](docs/deployment.md): free hosting on Render with a Neon database, and what to expect from it. Live: <https://nexora-h4aa.onrender.com>.

## Run for development

Commands are shown for Windows PowerShell; on macOS/Linux use `./mvnw` instead of `.\mvnw.cmd`.

```powershell
# 1. Configuration (once)
copy .env.example .env          # then edit NEXORA_DB_PASSWORD if you like

# 2. Database
docker compose up -d db         # wait until `docker compose ps` shows "healthy"

# 3. Backend (http://localhost:8080). Flyway creates the schema and loads the demo seed.
cd backend
$env:NEXORA_DB_PASSWORD="change-me-locally"   # must match .env; default is "nexora"
$env:NEXORA_DEMO_PASSWORD="choose-a-password"  # login for the demo accounts below (at least 8 characters)
.\mvnw.cmd spring-boot:run

# 4. Frontend (http://localhost:5173), in a second terminal
cd frontend
npm install
npm run dev
```

Set `NEXORA_SHOWCASE=true` before starting the backend for the full catalog of the live site: 157 products in 8 simulated stores, 60 days
of history, new prices every day at 06:00 in India, and **Try the demo**. It is off by default, so the walkthrough in
[docs/demo.md](docs/demo.md) keeps its small, fixed numbers. Switching it on marks the offers of the small demo as discontinued.

Different ports (for example when PostgreSQL or something else already uses 5432/8080): set
`NEXORA_DB_PORT=5433` and `NEXORA_DB_URL=jdbc:postgresql://localhost:5433/nexora` for the database and backend,
`NEXORA_SERVER_PORT=8081` for the backend, and `NEXORA_API_URL=http://localhost:8081` before `npm run dev`.

### Accounts

| Account | Roles | Can |
|---|---|---|
| guest | none | read the catalog, listings and price history |
| **Try the demo** (with `NEXORA_SHOWCASE=true`) | USER | a private account with a filled list, deleted after a day |
| `demo@nexora.local`, or anyone who registers | USER | own shopping lists, optimization runs, followed products and price alerts |
| `partner@nexora.local` | USER, PARTNER | upload feeds into the sources assigned to them (**My feeds**) |
| `reviewer@nexora.local` | USER, REVIEWER | match review queue, creating products for listings that have none |
| `admin@nexora.local` | USER, ADMIN | review queue, sources, imports and retries, categories, users and roles, audit trail, metrics |

The four demo accounts use `NEXORA_DEMO_PASSWORD`; until it is set once they cannot log in. An administrator grants roles in the
**Users** tab. Without the demo accounts, the first administrator is made in the database:
`INSERT INTO user_roles (user_id, role) SELECT id, 'ADMIN' FROM users WHERE email = '...';`. Set `NEXORA_COOKIE_SECURE=true`
wherever the site is served over HTTPS.

Import the sample CSV: log in as `admin@nexora.local`, open **Import CSV**, keep the synthetic CSV demo source and choose
`samples/demo-prices.csv`. The curl version is in [docs/api-examples.md](docs/api-examples.md#authentication).

The **Sources** tab has a second source, a synthetic seller API that this application serves itself. **Fetch now** reads it over HTTP
in the background; every third request is answered with 429, so the retry can be seen in the metric `nexora.ingestion.retries`.
Fetched offers add a fourth store, so the example totals below change. Set `NEXORA_FETCH_INTERVAL=PT1H` to fetch every hour.

### With Redis and Kafka
Optional, about 100 MB to download and 200 MB of memory. The application works the same without them, only some answers are slower.
```bash
docker compose --profile extras up -d redis kafka
```
Then start the backend with `NEXORA_REDIS_URL=redis://localhost:6379` and `NEXORA_KAFKA_SERVERS=localhost:9092`. What they do: DECISIONS.md D43 and D44;
what they bring: [docs/performance](docs/performance/README.md#with-redis-and-kafka). Stop them with `docker compose --profile extras stop redis kafka`.

### Dashboards
Optional, about 350 MB to download. Choose any long text as `NEXORA_METRICS_TOKEN`, set it for the backend and in `.env`, then:
```bash
docker compose --profile monitoring up -d prometheus grafana
```
Open http://localhost:3000. The backend's port is taken from `NEXORA_SERVER_PORT`. Stop them with `docker compose --profile monitoring stop prometheus grafana`.

Stop: `Ctrl+C` in the backend and frontend terminals, then `docker compose stop db`.
`docker compose down -v` also deletes the database volume (all data).

## Build and test

```powershell
cd backend
.\mvnw.cmd test                         # unit + web-layer tests (no Docker, no database)
.\mvnw.cmd verify                       # also runs the *IT integration tests (Docker Desktop must be running)

cd ..\frontend
npm run build                           # type-check + production build
npm run lint
```

With the application running and the demo data loaded, this walks through the main journey over HTTP
(import, import again, review, price history, shopping list, comparison):

```powershell
$env:NEXORA_DEMO_PASSWORD="the-password-you-chose"
node scripts/smoke-test.mjs http://localhost:8080
```

Both commands first run Checkstyle ([checkstyle.xml](backend/checkstyle.xml): unused code, missing braces and similar mistakes). `verify` also writes the test
coverage to `backend/target/site/jacoco/index.html`.

Integration tests start their own throwaway PostgreSQL 16 container (Testcontainers) on a random port, so they never touch
the `docker compose` database. GitHub Actions ([ci.yml](.github/workflows/ci.yml)) runs `verify`, the frontend lint and the
frontend build on every pull request and on `main`, then starts the image and runs the smoke test against it.

## API

| Method | Path | Purpose |
|---|---|---|
| GET | `/actuator/health` | Liveness/readiness (includes DB check) |
| GET | `/api/v1/auth/session` | Logged-in user or `null`; sets the CSRF cookie |
| POST | `/api/v1/auth/register`, `/login`, `/logout` | Create a USER account; start and end a session |
| POST | `/api/v1/auth/demo` | Start a private demo account and log in; only with `NEXORA_SHOWCASE=true` |
| GET | `/api/v1/home` | Start page: counts, biggest price drops, categories |
| GET | `/api/v1/mandi-prices?state=` | Real wholesale prices of the newest day: typical price per kg of every product, for India or one state |
| GET | `/api/v1/mandi-prices/markets?commodity=&state=&page=&size=` | The price at each market |
| GET | `/api/v1/mandi-prices/history?commodity=&state=&days=` | Typical price per day, newest first |
| GET | `/api/v1/categories` | Category list (flat, with `parentId`) |
| GET | `/api/v1/products?query=&category=&brand=&attribute=&storeId=&minPrice=&maxPrice=&availability=&freshness=&sort=&page=&size=` | Search with pagination (`size` 1–50). `attribute=storage_gb:128` can be repeated; `sort` is `NAME`, `PRICE_ASC` or `PRICE_DESC`. One offer must meet all offer filters; only in-stock offers count unless `availability` is given |
| GET | `/api/v1/product-attributes` | Common attribute values for the filter |
| GET | `/api/v1/products/{id}` | Product detail, identity attributes, lowest in-stock price |
| GET | `/api/v1/products/{id}/listings` | Matched seller offers, cheapest first, with freshness |
| GET | `/api/v1/products/{id}/price-history?from=&to=` | Price history of every matched offer, one series per seller |
| GET | `/api/v1/products/{id}/buying-advice` | Buy now or wait: the lowest price now compared with the last 60 days |
| GET | `/api/v1/listings?query=&storeId=&productId=&matchStatus=&availability=&freshness=&minPrice=&maxPrice=&sort=&page=&size=` | All listings, matched or not |
| GET | `/api/v1/listings/{id}` | One listing with freshness |
| GET | `/api/v1/products/{id}/price-history.csv?from=&to=` | The same as a file for a spreadsheet |
| GET | `/api/v1/listings/{id}/price-history?from=&to=` | Observations (default last 90 days, max 366 days / 1,000 points), lowest, highest, change, drops |
| GET | `/api/v1/sources`, `/api/v1/stores` | Reference data for filters and imports |
| GET, PATCH | `/api/v1/me` | Own name and saved preferences; change the name |
| PUT | `/api/v1/me/preferences` | `{"maxStores":2,"excludeStale":true}`, used when an optimization request leaves them out |
| POST | `/api/v1/me/password` | Change the password; logs out every other session |
| GET | `/api/v1/me/export` | Everything stored about the caller as a JSON file |
| POST | `/api/v1/me/deletion` | `{"password":"..."}` deletes the own account for good; demo accounts send none; 409 with a role besides USER |
| POST | `/api/v1/admin/sources` | Register a source (`name`, `sourceType`, `termsReference`) |
| POST | `/api/v1/admin/ingestion-jobs` | Import a CSV (multipart `sourceId`, `file`); returns the finished job, or with `async=true` a queued one (202) |
| POST | `/api/v1/admin/ingestion-jobs` | JSON `{"sourceId":4}`: queue reading a source over the network (202) |
| POST | `/api/v1/admin/ingestion-jobs/{id}/cancel` | Take a waiting job out of the queue; 409 once it has started |
| POST | `/api/v1/admin/ingestion-jobs/{id}/retry` | Run a failed job again as a new job (stored file, or a new fetch); 409 if a retry cannot help |
| PUT | `/api/v1/admin/sources/{id}/owner` | `{"userId":4}` lets that partner upload to the source; `null` removes the partner |
| PATCH | `/api/v1/admin/sources/{id}` | Pause or resume imports: `{"status":"PAUSED"}` or `{"status":"ACTIVE"}` |
| GET | `/api/v1/admin/sources/health` | Per source: fresh, aging and stale listings, newest price, last import |
| GET | `/api/v1/admin/ingestion-jobs`, `/{id}`, `/{id}/errors` | Job history, status and row errors |
| GET | `/api/v1/admin/users?query=&role=&page=&size=` | Accounts with roles and status |
| PATCH | `/api/v1/admin/users/{id}` | `{"roles":["PARTNER"]}` or `{"active":false}`; 409 for your own account |
| GET | `/api/v1/partner/sources` | Sources assigned to the logged-in partner |
| POST | `/api/v1/partner/feeds` | Upload a CSV (multipart `sourceId`, `file`); queued (202) |
| GET | `/api/v1/partner/feeds`, `/{id}`, `/{id}/errors` | The partner's own feeds, status and row errors; 404 for anyone else's |
| GET | `/api/v1/admin/match-reviews?status=NEEDS_REVIEW` | Review queue with suggested product, score and reasons |
| POST | `/api/v1/admin/match-reviews/{listingId}/decision` | `{"action":"APPROVE","productId":1}`, `{"action":"REJECT"}`, or `REASSIGN` with a `productId` for a listing that is already decided |
| GET | `/api/v1/admin/alert-failures?limit=` | Alert checks that failed, with the reason and whether repeating them worked |
| POST | `/api/v1/admin/match-reviews/{listingId}/product` | Create the product a listing has no match for (`categoryId`, `brand`, `model`, `title`) |
| POST | `/api/v1/admin/categories` | Add a category (`name`, optional `parentId`) |
| PATCH | `/api/v1/admin/categories/{id}` | Rename it: `{"name":"Phones","version":0}`; 409 if it changed since that version; the slug stays |
| GET | `/api/v1/admin/audit-events?action=&entityType=&entityId=&page=&size=` | Who did what: review decisions, new sources, imports |
| GET, POST | `/api/v1/shopping-lists` | The logged-in user's lists; create `{"name":"Monthly order"}` |
| GET, PATCH, DELETE | `/api/v1/shopping-lists/{id}` | List with items (and lowest in-stock price); rename; delete |
| POST | `/api/v1/shopping-lists/{id}/items` | Add `{"productId":1,"quantity":2}` (canonical product, qty 1–99; 409 if already listed) |
| PATCH, DELETE | `/api/v1/shopping-lists/{id}/items/{itemId}` | Change quantity `{"quantity":3}`; remove |
| POST | `/api/v1/shopping-lists/{id}/optimization-runs` | Compute and store a run; optional `{"maxStores":1-5,"excludeStale":true}` |
| GET | `/api/v1/optimization-runs/{runId}` | Replay a stored run exactly as computed |
| GET | `/api/v1/followed-products` | Products the logged-in user follows, newest first |
| PUT, DELETE | `/api/v1/followed-products/{productId}` | Follow or unfollow; repeating either changes nothing |
| GET, POST | `/api/v1/price-alerts` | The logged-in user's alerts; create `{"productId":1,"conditionType":"PRICE_BELOW","threshold":20000}` or `PERCENT_DROP` |
| PATCH, DELETE | `/api/v1/price-alerts/{id}` | Change `threshold`, pause or resume with `active`; delete |
| GET | `/api/v1/price-alerts/deliveries`, `/deliveries/unread` | Notifications, newest first; unread count |
| POST | `/api/v1/price-alerts/deliveries/read` | Mark as read up to a notification: `{"upToId":7}` |
| GET | `/v3/api-docs`, `/swagger-ui.html` | OpenAPI 3 document and Swagger UI |
| GET | `/actuator/metrics/{name}` | Counts and durations, listed in [docs/api-examples.md](docs/api-examples.md#metrics) |

Login, searches, imports, alerts and optimization runs are limited per minute (429 with `Retry-After`); the limits are in
`.env.example`.

CSV columns and rules: [docs/csv-format.md](docs/csv-format.md). `/admin/match-reviews` needs REVIEWER or ADMIN, `/partner` needs PARTNER; every other `/admin` path and `/actuator/metrics` need ADMIN.

Errors use RFC 7807 Problem Details. Examples: [docs/api-examples.md](docs/api-examples.md).

## How the optimizer decides

`effective cost = item subtotal + item shipping (per unit) + store delivery fee (unless the free-delivery threshold is met)
+ mandatory order fee - best eligible coupon`. A store order below its minimum order value is not allowed. Three plans are
computed and the cheapest feasible one is recommended (ties: fewer stores, then the simpler plan):

1. **Baseline (greedy):** cheapest offer per item, chosen independently, then priced as real store orders.
2. **Single store:** every store that carries the whole list, priced as one order.
3. **Multi-store:** exhaustive search over every item-to-offer assignment using at most `maxStores` stores, skipped
   (and labelled SKIPPED) above `NEXORA_OPTIMIZATION_MAX_COMBINATIONS` (default 50,000). Tests compare it with an
   independent brute force on 300 random small cases.

The multi-store search is exponential in the number of items (the offers of each item multiplied together), which is why it is bounded.
Within the bound the result is exact; above it no claim of a best plan is made.

With the seed data and the list X2 128 GB + Buds Pro + Basmati 5 kg + Sunflower oil, greedy costs INR 28,389.00, the best
single store INR 28,180.00, and the multi-store plan INR 27,831.00, because putting the phone and earbuds together at
DemoMart unlocks its INR 500 coupon. Every run returns its summary, warnings (stale/aging/synthetic prices), per-order cost
breakdown, why each store lost, and the assumptions and excluded costs.

## Logs

Plain text by default, with the request id (`X-Request-Id`, echoed in the response) on every line. For JSON logs with
fields such as `runId`, `listId`, `jobId`, `durationMs`, set `NEXORA_LOG_FORMAT=logstash` (or `ecs`).

## Screenshots

![Start page with today's price drops](docs/screenshots/home.png)
![Product page: every store and the price history](docs/screenshots/product.png)
![Real mandi prices with the markets of one product](docs/screenshots/mandi.png)
![Shopping list comparison with explained multi-store plan](docs/screenshots/optimization.png)
![Catalog](docs/screenshots/catalog.png)
![Review queue: the listing next to the suggested product](docs/screenshots/review.png)
![Importing the same CSV again: every row a duplicate, rejected rows explained](docs/screenshots/import-rerun.png)
![Listings and price history](docs/screenshots/listings-history.png)
![Creating a product from a listing without a match](docs/screenshots/new-product.png)
![Price alerts and notifications](docs/screenshots/alerts.png)
![Partner uploading a feed](docs/screenshots/partner-feeds.png)
![Users and roles](docs/screenshots/users.png)
![Grafana during a load test](docs/screenshots/grafana.png)

## Project documents

- [DAILY_LOG.md](DAILY_LOG.md): what was done each day, with real command results
- [DECISIONS.md](DECISIONS.md): architecture decisions and trade-offs
- [docs/advice-accuracy.md](docs/advice-accuracy.md): whether "buy now or wait" would have saved money on ten years of real prices
- [docs/matching-accuracy.md](docs/matching-accuracy.md): precision and recall of the matching on real product names
- [docs/testing.md](docs/testing.md): what is tested, how, and how much of the code
- [docs/performance/README.md](docs/performance/README.md): index tuning and a load test, with measured results
- [docs/scope.md](docs/scope.md): users, journeys, definitions, and what is out of scope
- [docs/data-sources.md](docs/data-sources.md): where the data comes from and why it may be used
- [docs/demo.md](docs/demo.md): a short demonstration, step by step
- [docs/failure-drills.md](docs/failure-drills.md): what happens when something breaks, and how to recover
- [docs/spec-check.md](docs/spec-check.md): every requirement of the build spec and where to see it
- [docs/known-limitations.md](docs/known-limitations.md)
