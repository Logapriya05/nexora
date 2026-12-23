# Performance

Index tuning first, then a [load test](#load-test) and the [home page](#home-page).

Measured on 2026-12-21 in the cloud development container, not on a laptop or server. PostgreSQL 16 ran in Docker with the limits of
`docker-compose.yml` (64 MB shared buffers, 256 MB memory). Compare the columns with each other; absolute times will differ
on other machines.

Data ([dataset.sql](dataset.sql), all synthetic): 20,000 products, 100,000 listings, 1,000,000 price observations.

## API response times

Median of 30 sequential requests after 5 warm-up requests, over HTTP including JSON, one client.

| Request (`size=10`) | Before | After | Why |
|---|---|---|---|
| Listings, title search | 146.8 ms | 7.3 ms | trigram index instead of reading every listing |
| Listings, first page by price | 71.9 ms | 19.0 ms | first 10 rows read from `ix_listings_price`; the rest is the total count |
| Products, text search | 47.0 ms | 8.3 ms | trigram index |
| Products, text + category | 35.3 ms | 16.6 ms | `black` matches a quarter of all products, so an index helps less |
| Products, first page | 27.5 ms | 14.0 ms | first 10 rows read from `ix_canonical_products_sort` |
| Listings, title A-Z | 82.8 ms | 82.9 ms | not indexed on purpose |
| Product offers | 9.6 ms | 7.0 ms | not changed, already indexed |
| Price history | 8.5 ms | 7.0 ms | not changed, already indexed |

Differences of 2 ms or so, as in the last two rows, are noise: nothing about those queries changed.

## Plans (`EXPLAIN (ANALYZE, BUFFERS)`, [queries.sql](queries.sql))

| Query | Before | After |
|---|---|---|
| Products page | Seq Scan of 20,008 rows + sort, 269 buffers, 4.3 ms | Index Scan, 10 rows, 11 buffers, 0.09 ms |
| Products search `m1234` | Seq Scan, 263 buffers, 24.1 ms | BitmapOr on one trigram index, 34 buffers, 0.4 ms |
| Listings by price | Parallel Seq Scan of all listings + sort, 2,258 buffers, 59.7 ms | Index Scan, 10 rows, 32 buffers, 0.2 ms |
| Listings title search `m1234` | Seq Scan, 101,913 rows thrown away, 2,185 buffers, 114.0 ms | BitmapOr on one trigram index, 33 buffers, 0.5 ms |
| Price history | uses `uq_price_observations_listing_time`, 0.2 ms | unchanged |

## Import

| Import (one file) | Before | Brand fix | Brand fix + V8 indexes |
|---|---|---|---|
| 1,500 new listings | 30.4 s (49 rows/s) | 19.0 s (79 rows/s) | 19.5 s (77 rows/s) |
| New price for the same 1,500 | 9.9 s (151 rows/s) | 8.7 s (172 rows/s) | 9.9 s (152 rows/s) |

One run each, so differences around 10% mean nothing. The new-price run with V8 was made before `fastupdate` was turned off (see below).

The PostgreSQL statement log of a 150-row import showed one query taking 869 of 1,282 ms: the matching candidates.
Spring Data turned `findByBrandIgnoreCase` into `upper(brand) = upper(?)`, but the index is on `lower(brand)`, so every new row
read the whole product table. The query is now written out with `lower(brand)`.

What is left is mostly the design: one transaction and about 13 statements per row, so that one bad row cannot undo others.

## Optimization run by list size

Measured on 2026-12-22 on the same data: 30 runs per list after 5 warm-up runs, one client, over HTTP including saving the run.
Every product had 3 to 5 offers; at most 3 stores.

| Items | Offers read | Assignments checked | Median | Slowest |
|---|---|---|---|---|
| 1 | 4 | 4 | 26 ms | 36 ms |
| 4 | 16 | 240 | 27 ms | 35 ms |
| 6 | 26 | 6,000 | 37 ms | 62 ms |
| 10 | 43 | over the limit, multi-store skipped | 29 ms | 49 ms |
| 25 | 112 | over the limit, multi-store skipped | 32 ms | 53 ms |

## Queries per request

Counted in the PostgreSQL statement log: a page of products needs 5 queries with 5, 20 or 50 results, a page of listings 2 with 5 or 50.
The number does not grow with the rows (no N+1).

## A search index that got slow after imports

With default settings the title search took 60 to 68 ms after an import, although the plan used the index. A GIN index first collects new
entries in an unsorted pending list, and every search reads that list. With `fastupdate = off` the same search took 6.6 ms, and
7.3 ms right after another 1,500-row import. The import took 19.5 s instead of 18.3 s, which is within the noise.

## Load test

Measured on 2026-12-22 in the cloud container (4 CPU cores, 16 GB), on the same data plus the rows of earlier imports. The database had the limits
above, the application 384 MB of heap and 5 database connections, and the test ran on the same machine. Every user sends the next request as
soon as the last one is answered, so 50 users here are busier than 50 people. A tenth of the requests are optimization runs, which also write.
Rate limits were off.

| Situation | Requests/s | p50 | p95 | p99 | Slowest | Failures |
|---|---|---|---|---|---|---|
| 10 users, 15 s | 407 | 21 ms | 49 ms | 69 ms | 241 ms | none |
| 50 users, 15 s | 525 | 88 ms | 204 ms | 266 ms | 458 ms | none |
| 50 users, 20 s, during a 1,200-row import | 450 | 101 ms | 245 ms | 330 ms | 537 ms | none |
| 50 users, 15 s, 15 connections instead of 5 | 492 | 94 ms | 204 ms | 266 ms | 440 ms | none |

At 50 users, by request:

| Request | p50 | p95 | p99 |
|---|---|---|---|
| Product search | 86 ms | 200 ms | 279 ms |
| Listing search | 87 ms | 207 ms | 261 ms |
| Products by price | 87 ms | 202 ms | 262 ms |
| Product with offers | 84 ms | 199 ms | 259 ms |
| Price history | 90 ms | 203 ms | 264 ms |
| Optimization run | 112 ms | 233 ms | 302 ms |

- Five times as many users gave about 1.3 times the requests per second, and all kinds of request slowed down together: they wait for the
  same machine, not for one slow query. More database connections did not help, so 5 stays the default.
- The import finished in 26.1 s (46 rows/s) with the load, against 77 to 79 rows/s alone.
- One run each. Differences around 10% mean nothing.

```bash
# backend started with NEXORA_LIMIT_LOGIN=0 NEXORA_LIMIT_SEARCH=0 NEXORA_LIMIT_OPTIMIZE=0 and NEXORA_DEMO_PASSWORD set
java docs/performance/LoadTest.java http://localhost:8080 50 15 <demo password>
```
It creates one shopping list and many optimization runs, so use the throwaway database below.

## Home page

Measured on 2026-12-22 in the cloud container, before the fix below. The start page was added after the measurements above and was
never measured with 1,000,000 price observations. Same data and database limits as above, on a freshly built database,
384 MB of heap. Two runs of [SpeedTest.java](SpeedTest.java), 30 requests per page after 5 warm-up requests, one at a time:

| Page | Median, run 1 | Median, run 2 | p95, run 1 | p95, run 2 |
|---|---|---|---|---|
| **Home page** | **396 ms** | **607 ms** | **584 ms** | **864 ms** |
| All products by price | 159 ms | 168 ms | 175 ms | 204 ms |
| Listings by title | 81 ms | 86 ms | 93 ms | 102 ms |
| The other nine | 6 to 19 ms | 7 to 16 ms | 10 to 23 ms | 10 to 31 ms |

Ten visitors on the home page at once: median 1.8 and 1.9 s, p95 2.8 and 2.1 s.

The home page differs a lot between runs, so only a clear improvement counts. Its three queries
([home-queries.sql](home-queries.sql)), second of two runs:

| Query | Time | Why |
|---|---|---|
| Biggest price drops | 695 ms | reads the last 30 days of about 15,000 offers; their 149,390 prices each lie in a different place of the table |
| Totals | 144 ms | counts every price observation |
| Categories | 8 ms | |

### After the fix

Measured on 2026-12-22 with a new "before" run, because results of different days are not comparable. Each version of the database was built from scratch.
Two runs each, median of 30 requests:

| Step | Home page alone | Ten visitors at once |
|---|---|---|
| Before | 691 and 813 ms | 2,389 and 2,144 ms |
| The index also carries the price (V15) | 277 and 308 ms | 783 and 1,573 ms |
| V15, and all visitors share one result for a minute | 8 and 5 ms | 12 and 11 ms |

- The query for the price drops went from 1,057 to 265 ms: an Index Only Scan with 0 heap fetches instead of 149,390 visits to the table.
- The last row is what most visitors get. The page is still read again once a minute, and the visitor who arrives then waits for it: 403 ms right after a start.
- The index grew from 36 to 59 MB. The effect on import speed was not measured.
- The other eleven pages did not change beyond the differences between runs.
- `NEXORA_HOME_REFRESH=0s` switches the sharing off, to measure the queries themselves.

## With Redis and Kafka

Measured on 2026-12-23 in the cloud container (4 cores), same data and database limits, 384 MB of heap, one server at a time. "Before" is the version without Redis and Kafka.

**Cache.** [CacheTest.java](CacheTest.java): ten visitors for 12 s who only open the start page and lists sorted by price. Two runs each.

| | Before | With Redis |
|---|---|---|
| Products by price, p50 | 291 and 288 ms | 2.7 and 2.9 ms |
| Products by price, p95 | 451 and 472 ms | 9.0 and 10.8 ms |
| Start page, p50 | 2.5 and 3.4 ms | 2.5 and 2.8 ms |
| Start page, p95 | 9.9 and 13.1 ms | 8.6 and 10.2 ms |
| All requests per second | 54 and 53 | 2,693 and 2,451 |

- The start page gained nothing: it was already kept in the application's memory.
- 99.8 % of the price lists came from Redis, but only because the test asks for 31 different answers again and again. Real visitors are fewer and more varied, so expect much less.
  `nexora.cache.requests` counts hits and misses on a running system. The first visitor after an import still waits as long as before.
- With one visitor the list went from 122 to 4.7 ms (median of 30). The other pages do not use the cache.
- With Redis stopped in between, the same list answered in 110 to 123 ms, without an error.

**Import jobs.** Uploads that run in the background:

| | Before | With Kafka |
|---|---|---|
| One-row file, from upload to finished (median of 9) | 892 and 876 ms | 53, 74 and 36 ms |
| Three sources with 400 rows each, all finished | 8.5 and 6.7 s | 6.6, 5.5 and 5.1 s |

The first row is the pause of up to a second between two looks into the table. The second row is a small gain and close to the noise: the three imports share one database, and two sources can land in the
same partition and then wait for each other.

**Cost.** The application used 668 MB of memory with both and 563 MB before, after the same tests. Switched off, they cost nothing measurable (379 against 377 MB). Redis itself took 7 MB, Kafka 183 MB.

## Repeat it

```bash
# throwaway database on port 5434; start the backend once against it so Flyway creates the schema
docker run -d --rm --name nexora-perf -m 256m -e POSTGRES_DB=nexora -e POSTGRES_USER=nexora -e POSTGRES_PASSWORD=nexora \
  -p 5434:5432 postgres:16-alpine postgres -c shared_buffers=64MB -c max_connections=30
docker exec -i nexora-perf psql -U nexora -d nexora < docs/performance/dataset.sql    # about 30 s
docker exec -i nexora-perf psql -U nexora -d nexora < docs/performance/queries.sql
docker exec -i nexora-perf psql -U nexora -d nexora < docs/performance/home-queries.sql
# backend with NEXORA_DB_URL=jdbc:postgresql://localhost:5434/nexora and the rate limits off; about 40 s
java docs/performance/SpeedTest.java http://localhost:8080
```
For the "before" plans, drop the four V8 indexes first.
