# Running NEXORA

Needs JDK 21, Node.js 20.19+ or 22.12+, and Docker Desktop (or a local PostgreSQL 16). With Docker alone, use the first section.

## Run everything in Docker

Needs only Docker Desktop. The first build downloads its dependencies and takes a few minutes.

```powershell
copy .env.example .env          # set NEXORA_DB_PASSWORD, and a different password (8+ characters) for each demo account
docker compose --profile app up -d --build --wait
```

Open http://localhost:8080. Stop with `docker compose --profile app stop`. The database keeps the password of its first start, so
changing `NEXORA_DB_PASSWORD` later has no effect on an existing volume.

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
# First passwords of the demo accounts below: at least 8 characters, all different. Leave one out and that account cannot log in.
$env:NEXORA_DEMO_PASSWORD="choose-a-password"
$env:NEXORA_REVIEWER_PASSWORD="choose-another"
$env:NEXORA_PARTNER_PASSWORD="choose-a-third"
$env:NEXORA_ADMIN_PASSWORD="choose-a-fourth"
.\mvnw.cmd spring-boot:run

# 4. Frontend (http://localhost:5173), in a second terminal
cd frontend
npm install
npm run dev
```

Set `NEXORA_SHOWCASE=true` before starting the backend for the full catalog of the live site: 105 groceries and household goods in 6 simulated stores, 60 days
of history, new prices every day at 06:00 in India, and **Try the demo**. It is off by default, so the walkthrough in
[docs/demo.md](demo.md) keeps its small, fixed numbers. Switching it on marks the offers of the small demo as discontinued.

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

Each demo account has a variable for its first password: `NEXORA_DEMO_PASSWORD`, `NEXORA_PARTNER_PASSWORD`, `NEXORA_REVIEWER_PASSWORD` and
`NEXORA_ADMIN_PASSWORD`. Until its variable is set once, an account cannot log in. Once a password is stored, a start never replaces it and the
variable has no effect: change it on the account's own page, which also ends its other sessions. If a password is lost, set `password_hash` of that one account
to `NULL` in the database, set its variable and restart. An administrator grants roles in the
**Users** tab. Without the demo accounts, the first administrator is made in the database:
`INSERT INTO user_roles (user_id, role) SELECT id, 'ADMIN' FROM users WHERE email = '...';`. Set `NEXORA_COOKIE_SECURE=true`
wherever the site is served over HTTPS.

Import the sample CSV: log in as `admin@nexora.local`, open **Import CSV**, keep the synthetic CSV demo source and choose
`samples/demo-prices.csv`. The curl version is in [docs/api-examples.md](api-examples.md#authentication).

The **Sources** tab has a second source, a synthetic seller API that this application serves itself. **Fetch now** reads it over HTTP
in the background; every third request is answered with 429, so the retry can be seen in the metric `nexora.ingestion.retries`.
Fetched offers add a fourth store, so the example totals below change. Set `NEXORA_FETCH_INTERVAL=PT1H` to fetch every hour.

### With Redis
Optional. The application works the same without it, only product lists sorted by price are slower.
```bash
docker compose --profile extras up -d redis
```
Then start the backend with `NEXORA_REDIS_URL=redis://localhost:6379`. Why: DECISIONS.md D43; what it brings:
[performance](performance/README.md#with-redis). Stop it with `docker compose --profile extras stop redis`.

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
# the passwords you chose
$env:NEXORA_DEMO_PASSWORD="..."
$env:NEXORA_REVIEWER_PASSWORD="..."
$env:NEXORA_ADMIN_PASSWORD="..."
node scripts/smoke-test.mjs http://localhost:8080
```

Both commands first run Checkstyle ([checkstyle.xml](../backend/checkstyle.xml): unused code, missing braces and similar mistakes). `verify` also writes the test
coverage to `backend/target/site/jacoco/index.html`.

Integration tests start their own throwaway PostgreSQL 16 container (Testcontainers) on a random port, so they never touch
the `docker compose` database. GitHub Actions ([ci.yml](../.github/workflows/ci.yml)) runs `verify`, the frontend lint and the
frontend build on every pull request and on `main`, then starts the image and runs the smoke test against it.

## Logs

Plain text by default, with the request id (`X-Request-Id`, echoed in the response) on every line. For JSON logs with
fields such as `runId`, `listId`, `jobId`, `durationMs`, set `NEXORA_LOG_FORMAT=logstash` (or `ecs`).
