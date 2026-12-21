# NEXORA: Price Intelligence & Shopping Optimization

NEXORA tracks the same product across several sellers, keeps a timestamped price history,
and (from Day 3) explains the cheapest way to buy a shopping list. The engineering focus is
backend correctness: safe ingestion, product identity that never merges different variants,
decimal-safe money, and explainable results.

> **Status: Day 2 of a 3-day MVP sprint.** Catalog, CSV ingestion, conservative matching with a review
> API, price history with freshness and listing search work. Shopping lists and the optimizer (Day 3) are not built yet.
> See [docs/known-limitations.md](docs/known-limitations.md).

All brands, stores and prices in the seed data are **synthetic** and labelled as such.

## Stack

| Layer | Choice |
|---|---|
| Backend | Java 21, Spring Boot 3.5, Maven (wrapper included), Spring Data JPA, Bean Validation, Actuator |
| Database | PostgreSQL 16, schema managed by Flyway (`ddl-auto=validate`) |
| Frontend | React 19 + TypeScript, Vite |
| Local infra | Docker Compose (PostgreSQL only) |

Architecture: a modular monolith. See [docs/architecture.md](docs/architecture.md).

## Prerequisites

- JDK 21
- Node.js 20.19+ or 22.12+ (Vite 8 requirement)
- Docker Desktop (WSL2 backend on Windows), or a local PostgreSQL 16

## Run locally

Commands are shown for Windows PowerShell; on macOS/Linux use `./mvnw` instead of `.\mvnw.cmd`.

```powershell
# 1. Configuration (once)
copy .env.example .env          # then edit NEXORA_DB_PASSWORD if you like

# 2. Database
docker compose up -d db         # wait until `docker compose ps` shows "healthy"

# 3. Backend (http://localhost:8080). Flyway creates the schema and loads the demo seed.
cd backend
$env:NEXORA_DB_PASSWORD="change-me-locally"   # must match .env; default is "nexora"
.\mvnw.cmd spring-boot:run

# 4. Frontend (http://localhost:5173), in a second terminal
cd frontend
npm install
npm run dev
```

Different ports (for example when PostgreSQL or something else already uses 5432/8080): set
`NEXORA_DB_PORT=5433` and `NEXORA_DB_URL=jdbc:postgresql://localhost:5433/nexora` for the database and backend,
`NEXORA_SERVER_PORT=8081` for the backend, and `NEXORA_API_URL=http://localhost:8081` before `npm run dev`.

Import the sample CSV (or use the **Import CSV** tab in the UI). Source 2 is the synthetic CSV demo source:

```powershell
curl.exe -F sourceId=2 -F file=@samples/demo-prices.csv http://localhost:8080/api/v1/admin/ingestion-jobs
```

Stop: `Ctrl+C` in the backend and frontend terminals, then `docker compose stop db`.
`docker compose down -v` also deletes the database volume (all data).

## Build and test

```powershell
cd backend
.\mvnw.cmd verify                       # unit + web-layer tests (no database needed)
$env:NEXORA_IT_DB="true"; .\mvnw.cmd verify   # also runs the PostgreSQL integration tests (DB must be up)

cd ..\frontend
npm run build                           # type-check + production build
npm run lint
```

## API

| Method | Path | Purpose |
|---|---|---|
| GET | `/actuator/health` | Liveness/readiness (includes DB check) |
| GET | `/api/v1/categories` | Category list (flat, with `parentId`) |
| GET | `/api/v1/products?query=&category=&brand=&page=&size=` | Search with pagination (`size` 1–50) |
| GET | `/api/v1/products/{id}` | Product detail, identity attributes, lowest in-stock price |
| GET | `/api/v1/products/{id}/listings` | Matched seller offers, cheapest first, with freshness |
| GET | `/api/v1/listings?query=&storeId=&productId=&matchStatus=&availability=&freshness=&minPrice=&maxPrice=&sort=&page=&size=` | All listings, matched or not |
| GET | `/api/v1/listings/{id}` | One listing with freshness |
| GET | `/api/v1/listings/{id}/price-history?from=&to=` | Observations (default last 90 days, max 366 days / 1,000 points), lowest, highest, change, drops |
| GET | `/api/v1/sources`, `/api/v1/stores` | Reference data for filters and imports |
| POST | `/api/v1/admin/sources` | Register a source (`name`, `sourceType`, `termsReference`) |
| POST | `/api/v1/admin/ingestion-jobs` | Import a CSV (multipart `sourceId`, `file`); returns the finished job |
| GET | `/api/v1/admin/ingestion-jobs`, `/{id}`, `/{id}/errors` | Job history, status and row errors |
| GET | `/api/v1/admin/match-reviews?status=NEEDS_REVIEW` | Review queue with suggested product, score and reasons |
| POST | `/api/v1/admin/match-reviews/{listingId}/decision` | `{"action":"APPROVE","productId":1}` or `{"action":"REJECT"}` |

CSV columns and rules: [docs/csv-format.md](docs/csv-format.md). Admin endpoints have no authentication yet (Phase 2).

Errors use RFC 7807 Problem Details. Examples: [docs/api-examples.md](docs/api-examples.md).

## Screenshots

![Listings and price history](docs/screenshots/day2-listings-history.png)
![CSV import re-run: every row a duplicate, rejected rows explained](docs/screenshots/day2-import-rerun.png)
![Catalog](docs/screenshots/day1-catalog.png)

## Project documents

- [DAILY_LOG.md](DAILY_LOG.md): what was done each day, with real command results
- [DECISIONS.md](DECISIONS.md): architecture decisions and trade-offs
- [docs/known-limitations.md](docs/known-limitations.md)
