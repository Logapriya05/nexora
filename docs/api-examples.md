# API examples

Responses below were captured from the running backend with the demo seed. Output shortened with `…`.

## Health
```bash
curl http://localhost:8080/actuator/health
```
```json
{"status":"UP"}
```

## Authentication
Lists, `/admin` and metrics need a session. Every POST, PATCH and DELETE also needs the CSRF cookie repeated as a header.
In bash, this sets up `api`, a curl that does both; use it instead of `curl` for the protected examples below:
```bash
csrf() { awk '$6=="XSRF-TOKEN"{print $7}' cookies.txt; }
api() { curl -s -b cookies.txt -c cookies.txt -H "X-XSRF-TOKEN: $(csrf)" "$@"; }

curl -s -c cookies.txt http://localhost:8080/api/v1/auth/session          # {"user":null}
api -H 'Content-Type: application/json' -d "{\"email\":\"admin@nexora.local\",\"password\":\"$NEXORA_DEMO_PASSWORD\"}" \
  http://localhost:8080/api/v1/auth/login
api -F sourceId=2 -F file=@samples/demo-prices.csv http://localhost:8080/api/v1/admin/ingestion-jobs
```
```json
{"id":3,"email":"admin@nexora.local","displayName":"Demo Admin","roles":["ADMIN","USER"]}
```
Without a session (401); with a session but without the role, or without the CSRF header, the status is 403:
```json
{"type":"https://nexora.local/problems/unauthorized","title":"Unauthorized","status":401,
 "detail":"Log in to use this endpoint","instance":"/api/v1/shopping-lists"}
```
Another user's list or run is a 404, so ids do not reveal what exists.

## Search products
```bash
curl "http://localhost:8080/api/v1/products?category=groceries&size=1"
```
```json
{"content":[
  {"id":9,"brand":"Annapoorna Mills","model":"Whole Wheat Atta","title":"annapoorna mills whole wheat atta 5kg","categorySlug":"staples",
   "status":"ACTIVE","inStockOfferCount":2,"lowestPrice":265.00,"highestPrice":272.00,"currency":"INR","variant":"5 kg",
   "imageKey":"wheat","unitPrice":{"amount":53.00,"unit":"kg"}}],
 "page":0,"size":1,"totalElements":10,"totalPages":10}
```
`category` includes sub-categories. `query` matches title, brand or model (case-insensitive).
`brand` is an exact, case-insensitive match. An unknown category returns an empty page. Discontinued products are left out.

## Product detail
```bash
curl http://localhost:8080/api/v1/products/9
```
```json
{"id":9,"brand":"Annapoorna Mills","model":"Whole Wheat Atta","title":"annapoorna mills whole wheat atta 5kg",
 "category":{"id":5,"parentId":4,"name":"Staples","slug":"staples","version":0},"status":"ACTIVE",
 "attributes":[{"key":"net_weight_g","value":"5000"}],
 "inStockOfferCount":2,"lowestPrice":265.00,"highestPrice":272.00,"currency":"INR","variant":"5 kg","imageKey":"wheat",
 "unitPrice":{"amount":53.00,"unit":"kg"}}
```
`lowestPrice` counts only in-stock matched offers (an out-of-stock offer at 259 is ignored).

## Product listings
```bash
curl http://localhost:8080/api/v1/products/9/listings
```
```json
[{"id":21,"storeId":3,"storeName":"ValueBazaar Demo","storeRegion":"Mumbai","sourceName":"Demo Seed (synthetic)",
  "synthetic":true,"title":"Annapoorna Mills Whole Wheat Atta - 5 kg","url":"https://example.invalid/valuebazaar-demo/VB-0103",
  "availability":"OUT_OF_STOCK","currency":"INR","price":259.00,"shippingCost":0.00,
  "lastObservedAt":"2026-12-15T06:00:00Z"},
 …]
```

## Errors (RFC 7807 Problem Details, `application/problem+json`)
```bash
curl http://localhost:8080/api/v1/products/999
```
```json
{"type":"https://nexora.local/problems/not-found","title":"Resource not found","status":404,
 "detail":"Product 999 was not found","instance":"/api/v1/products/999"}
```
```bash
curl "http://localhost:8080/api/v1/products?size=500"
```
```json
{"type":"https://nexora.local/problems/validation","title":"Invalid request","status":400,
 "detail":"Request validation failed","instance":"/api/v1/products",
 "errors":["size: must be less than or equal to 50"]}
```

# Day 2

Captured from the running backend (port 8081 here) after importing `samples/demo-prices.csv` into source 2.

## Import a CSV
```bash
curl -F sourceId=2 -F file=@samples/demo-prices.csv http://localhost:8080/api/v1/admin/ingestion-jobs
```
```json
{"id":3,"sourceId":2,"status":"PARTIALLY_FAILED","fileName":"demo-prices.csv","contentSha256":"9825d8e0…",
 "startedAt":"2026-12-21T18:41:48.674793Z","completedAt":"2026-12-21T18:41:49.200184533Z",
 "recordsSeen":15,"recordsSucceeded":11,"recordsFailed":4,"recordsDuplicate":0,
 "listingsCreated":9,"observationsCreated":11,"failureReason":null}
```
Same file again (idempotent: nothing new written):
```json
{"id":4,"status":"PARTIALLY_FAILED","recordsSeen":15,"recordsSucceeded":11,"recordsFailed":4,
 "recordsDuplicate":11,"listingsCreated":0,"observationsCreated":0, …}
```

## Row errors
```bash
curl http://localhost:8080/api/v1/admin/ingestion-jobs/3/errors
```
```json
{"content":[
  {"rowNumber":13,"sourceRecordKey":"CSV-2010","errorCode":"ATTRIBUTE_CONFLICT",
   "message":"volume_ml column says 500 but the title says 1000","retryable":false,"attemptCount":1},
  {"rowNumber":14,"sourceRecordKey":"CSV-2011","errorCode":"INVALID_AMOUNT",
   "message":"price '-42.00' must be a non-negative amount with at most 2 decimals","retryable":false,"attemptCount":1},
  …],"page":0,"size":50,"totalElements":5,"totalPages":1}
```
A file without the required header fails as a whole:
```json
{"id":5,"status":"FAILED","recordsSeen":0, …,
 "failureReason":"Header is missing required columns: availability, brand, currency, external_id, observed_at, price, store_name, title"}
```

## Retry a job and check sources (ADMIN)
```bash
api -X POST http://localhost:8080/api/v1/admin/ingestion-jobs/3/retry
api -X PATCH -H 'Content-Type: application/json' -d '{"status":"PAUSED"}' http://localhost:8080/api/v1/admin/sources/2
api http://localhost:8080/api/v1/admin/sources/health
```
A job that is still waiting can be cancelled: `api -X POST http://localhost:8080/api/v1/admin/ingestion-jobs/7/cancel` (409 once it has started).

A 1,500-row import killed after 163 rows, then retried:
```json
{"id":4,"status":"COMPLETED","recordsSeen":1500,"recordsSucceeded":1500,"recordsDuplicate":163,
 "listingsCreated":1337,"observationsCreated":1337,"retryOfJobId":3,"attempt":2,"retryable":false, …}
```

## Matching results (from `match_decisions`)
| CSV row | Outcome | Score | Reason (shortened) |
|---|---|---|---|
| Annapoorna Mills Atta, Whole Wheat (5 kg) | AUTO_MATCHED → product 9 | 1.0000 | product 10 excluded: net_weight_g 5000 vs 10000 |
| Annapoorna Mills Whole Wheat Atta 25kg | NO_CANDIDATE (PENDING) | – | product 9 and 10 excluded: net_weight_g 25000 vs 5000 / 10000 |
| Annapoorna Mills Whole Wheat Atta Pouch | NEEDS_REVIEW, suggests product 9 | 0.6521 | listing does not state net_weight_g; ambiguous with product 10 |
| Harvest Gold Basmati Rice 5 kg | AUTO_MATCHED → product 6 | 1.0000 | product 7 excluded: net_weight_g 5000 vs 1000 |

## Audit trail (ADMIN)
```bash
api "http://localhost:8080/api/v1/admin/audit-events?entityType=LISTING&entityId=40"
```
```json
{"content":[{"id":2,"createdAt":"2026-12-21T19:57:10Z","actorId":2,"actorEmail":"reviewer@nexora.local",
  "action":"MATCH_APPROVED","entityType":"LISTING","entityId":40,
  "metadata":{"title":"Annapoorna Mills Whole Wheat Atta Pouch","reason":"manual review: seller confirmed 5 kg","productId":9}}],
 "page":0,"size":20,"totalElements":1,"totalPages":1}
```

## Review queue and decisions
```bash
curl "http://localhost:8080/api/v1/admin/match-reviews?status=NEEDS_REVIEW"
curl -X POST -H "Content-Type: application/json" -d '{"action":"APPROVE","productId":2}' \
     http://localhost:8080/api/v1/admin/match-reviews/21/decision
```
```json
{"type":"https://nexora.local/problems/conflict","title":"Conflict","status":409,
 "detail":"Listing and product are different variants: storage_gb 512 vs 256",
 "instance":"/api/v1/admin/match-reviews/21/decision"}
```
```bash
curl -X POST -H "Content-Type: application/json" -d '{"action":"APPROVE","productId":1,"note":"seller confirmed 128 GB"}' \
     http://localhost:8080/api/v1/admin/match-reviews/22/decision
```
```json
{"id":10,"listingId":22,"productId":1,"decision":"APPROVED","ruleVersion":"manual","score":null,
 "reasons":"manual review: seller confirmed 128 GB","reviewerId":1,"decidedAt":"2026-12-21T18:42:07.489332394Z"}
```

A wrong match, also an automatic one, is corrected with `{"action":"REASSIGN","productId":2}`: 409 if the listing is not decided yet or the product is a
different variant. Matched and rejected listings are listed with `?status=MATCHED` and `?status=REJECTED`.

## Price history
```bash
curl "http://localhost:8080/api/v1/listings/24/price-history?from=2026-12-01T00:00:00Z"
```
```json
{"listing":{"id":24,"title":"Harvest Gold Basmati Rice 1kg","storeName":"CityBazaar Demo","synthetic":true,
            "productId":7,"matchStatus":"MATCHED","price":134.00,"currency":"INR",
            "lastObservedAt":"2026-12-21T06:00:00Z","freshness":"FRESH", …},
 "from":"2026-12-01T00:00:00Z","to":"2026-12-21T18:42:07Z",
 "points":[{"observedAt":"2026-12-14T06:00:00Z","price":145.00},
           {"observedAt":"2026-12-18T06:00:00Z","price":141.50},
           {"observedAt":"2026-12-21T06:00:00Z","price":134.00}],
 "summary":{"observationCount":3,"lowest":134.00,"highest":145.00,"first":145.00,"latest":134.00,
            "change":{"from":145.00,"to":134.00,"amount":-11.00,"percent":-7.59},"priceDrops":2}}
```

## Buy now or wait
```bash
curl http://localhost:8080/api/v1/products/7/buying-advice
```
```json
{"verdict":"BUY_NOW","price":119.00,"usualPrice":134.00,"percentFromUsual":-11.19,"lowest":106.00,"lowestOn":"2026-11-30",
 "highest":139.00,"daysCompared":60,"cheaperDays":16}
```
From the simulated market (`NEXORA_SHOWCASE=true`). Other verdicts: `WAIT`, `USUAL_PRICE`, `NOT_ENOUGH_HISTORY` (fewer than 14 days with prices)
and `NO_CURRENT_PRICE`.

## Listing search
```bash
curl "http://localhost:8080/api/v1/listings?matchStatus=NEEDS_REVIEW&freshness=FRESH&sort=PRICE_ASC"
curl "http://localhost:8080/api/v1/listings?minPrice=5&maxPrice=1"
```
```json
{"type":"https://nexora.local/problems/validation","title":"Invalid request","status":400,
 "detail":"minPrice must not be greater than maxPrice","instance":"/api/v1/listings"}
```

# Day 3

Responses below were captured from the running jar against a fresh database (seed + `samples/demo-prices.csv` imported),
shortened with `...`. Amounts are JSON numbers with two decimals; the backend computes them with `BigDecimal`.

## Create a list and add items

```bash
curl -s -H 'Content-Type: application/json' -d '{"name":"Monthly order"}' localhost:8080/api/v1/shopping-lists
# 201 {"id":1,"name":"Monthly order","createdAt":"...","updatedAt":"...","items":[]}

for p in 10 11 6 8; do
  curl -s -H 'Content-Type: application/json' -d "{\"productId\":$p,\"quantity\":1}" localhost:8080/api/v1/shopping-lists/1/items
done
# 201 {"id":1,"name":"Monthly order",...,"items":[{"id":1,"productId":10,"brand":"Annapoorna Mills","model":"Whole Wheat Atta",
#      "title":"annapoorna mills whole wheat atta 10kg","productStatus":"ACTIVE","quantity":1,"inStockOfferCount":3,"lowestPrice":489.00,"currency":"INR"},...]}

curl -s -X PATCH -H 'Content-Type: application/json' -d '{"quantity":2}' localhost:8080/api/v1/shopping-lists/1/items/3
curl -s -X DELETE localhost:8080/api/v1/shopping-lists/1/items/3
```

## Run the comparison

```bash
curl -s -H 'Content-Type: application/json' -H 'X-Request-Id: demo-1' -d '{"maxStores":3}' \
  localhost:8080/api/v1/shopping-lists/1/optimization-runs
```

```json
{"runId":1,"listId":1,"listName":"Monthly order","status":"COMPLETED","algorithmVersion":"plans-v1",
 "durationMs":106,"currency":"INR","recommendedPlan":"MULTI_STORE","recommendedTotal":1778.00,
 "summary":["Recommended: multi-store plan, INR 1778.00 with 3 stores.",
            "Splitting the order saves INR 34.00 versus the best single store (QuickCart Demo), but needs 3 separate deliveries.",
            "The greedy baseline would cost INR 1907.00; the recommended plan saves INR 129.00 by accounting for delivery thresholds, fees and coupons."],
 "warnings":["2 price(s) in this plan are STALE (last observed more than the stale window ago); ...",
             "2 price(s) in this plan are AGING (not observed in the last day).",
             "Uses synthetic demo prices, not real market data.",
             "At least one store has no delivery/fee rules on record; its order-level charges are unknown."],
 "assumptions":["Only listings matched to the canonical product, IN_STOCK and priced in INR are used. ...", "..."],
 "constraints":{"maxStores":3,"excludeStale":false,"maxCombinations":50000},
 "baseline":{"type":"BASELINE","status":"FEASIBLE","total":1907.00,"storeCount":3,"orders":[...],"explanation":["Picks the cheapest offer ..."]},
 "singleStore":{"type":"SINGLE_STORE","status":"FEASIBLE","total":1812.00,"storeCount":1,"orders":[...]},
 "multiStore":{"type":"MULTI_STORE","status":"FEASIBLE","total":1778.00,"storeCount":3,
   "orders":[{"storeId":1,"storeName":"DemoMart",
              "lines":[{"productId":10,"productName":"Annapoorna Mills Whole Wheat Atta (10 kg)","quantity":1,"listingId":22,"unitPrice":498.00,
                        "unitShipping":0.00,"lineItemCost":498.00,"freshness":"STALE","synthetic":true}, ...],
              "itemSubtotal":1017.00,"itemShipping":0.00,"deliveryFee":0.00,"orderFee":0.00,"discount":60.00,
              "couponCode":"DEMO60","total":957.00,"meetsMinimum":true,
              "notes":["Free delivery: item subtotal reaches INR 999.00","Coupon applied: DEMO60: INR 60.00 off = -INR 60.00"]}, ...],
   "explanation":["Checked all 89 ways to assign items to offers using at most 3 store(s), ..."]},
 "storeCandidates":[{"storeId":1,"storeName":"DemoMart","status":"MISSING_ITEMS","total":null,"missingProducts":["PureLeaf Sunflower Oil 1L (1 L)"]},
                    {"storeId":2,"storeName":"QuickCart Demo","status":"FEASIBLE","total":1812.00,"missingProducts":[]}, ...],
 "unavailableItems":[],
 "stats":{"offersConsidered":13,"outOfStockExcluded":1,"otherCurrencyExcluded":0,"staleExcluded":0,"combinationsEvaluated":89}}
```

Response headers: `201 Created`, `Location: /api/v1/optimization-runs/1`, `X-Request-Id: demo-1`.
`GET /api/v1/optimization-runs/1` returns the identical body (verified byte-for-byte as JSON).

With `{"maxStores":2}` the recommendation is INR 1,790.00 with 2 stores, and the summary says
`The greedy baseline is not feasible: Uses 3 stores; the limit is 2.`

## Day 3 errors

```bash
curl -s -H 'Content-Type: application/json' -d '{"productId":1,"quantity":100}' localhost:8080/api/v1/shopping-lists/1/items
# 400 {"type":"https://nexora.local/problems/validation","title":"Invalid request","status":400,
#      "detail":"Request validation failed","instance":"/api/v1/shopping-lists/1/items",
#      "errors":["quantity: must be less than or equal to 99"]}

curl -s -H 'Content-Type: application/json' -d '{"maxStores":9}' localhost:8080/api/v1/shopping-lists/1/optimization-runs
# 400 ... "errors":["maxStores: must be less than or equal to 5"]

# Same product twice                       -> 409 "Product 6 is already in this list; change its quantity instead"
# Optimize an empty list                   -> 409 "Shopping list 2 has no items to optimize"
# Unknown list / another user's list       -> 404 "Shopping list 9999 was not found"
# Item with no valid offer                 -> 201 with "status":"INFEASIBLE", "unavailableItems":[...] and the reason in "summary"
```

## Price alerts (logged in)

Send the session cookie and CSRF header as shown under [Authentication](#authentication).

```text
POST /api/v1/price-alerts {"productId":1,"conditionType":"PRICE_BELOW","threshold":20000}
# 201 with targetPrice 20000.00, "active":true, "triggered":false
POST /api/v1/price-alerts {"productId":1,"conditionType":"PERCENT_DROP","threshold":10}
# 201; best price 22999.00 is stored as baselinePrice, so targetPrice is 20699.10
# Same product and condition again              -> 409 "You already have this kind of alert for this product; ..."
# PERCENT_DROP without a current in-stock price -> 409
GET  /api/v1/price-alerts/deliveries/unread     -> {"unread":2} after an import at 19500.00
```

Alert checks that failed (ADMIN), newest first; `status` is `PENDING`, `RESOLVED` or `GAVE_UP`:
```text
GET /api/v1/admin/alert-failures?limit=20
```

## Metrics

```bash
curl -s localhost:8080/actuator/metrics/nexora.optimization.duration
# {"name":"nexora.optimization.duration","baseUnit":"seconds","measurements":[{"statistic":"COUNT","value":1.0},
#  {"statistic":"TOTAL_TIME","value":0.106},{"statistic":"MAX","value":0.106}],"availableTags":[{"tag":"status","values":["COMPLETED"]}]}
curl -s "localhost:8080/actuator/metrics/nexora.ingestion.rows?tag=outcome:succeeded"   # COUNT 11.0 after the sample import
curl -s "localhost:8080/actuator/metrics/nexora.matching.decisions?tag=score:0.8-0.9"  # decisions with a score in that range
```

| Question | Metric |
|---|---|
| Imports run, how long, how many failed | `nexora.ingestion.duration` by `status` (its COUNT is the number of jobs) |
| Row failure rate | `nexora.ingestion.rows`: `outcome:failed` against all |
| New prices saved | `nexora.ingestion.observations` |
| Jobs waiting | `nexora.ingestion.queue` |
| Retries | `nexora.ingestion.retries` by `of` (`row`, `fetch`) |
| How sure the matcher is | `nexora.matching.decisions` by `outcome` and `score` (steps of 0.1) |
| Listings waiting for a reviewer | `nexora.matching.review.backlog` |
| Listings with an old price | `nexora.listings.stale` |
| Optimization time | `nexora.optimization.duration` by `status` |
| Prices saved although their alerts failed | `nexora.alerts.failures` |
| Cache hit ratio (with Redis) | `nexora.cache.requests` by `cache` and `result`: `hit` against `hit` + `miss`; `bypass` = Redis was not asked |
| Redis failed, cache cleared | `nexora.cache.failures`, `nexora.cache.invalidations` |
| Import jobs through Kafka | `nexora.ingestion.messages` by `result`: `run`, `skipped` (came twice, cancelled or paused), `not_sent` |
| Refused by a rate limit | `nexora.rate.limited` by `limit` |
| Request times | `http.server.requests` by `uri`, `status` |

## Fetch a source over the network

```bash
api -H 'Content-Type: application/json' -d '{"sourceId":4}' http://localhost:8080/api/v1/admin/ingestion-jobs
```
`202 Accepted`, `Location: /api/v1/admin/ingestion-jobs/12`, status `PENDING`. Read that address until the status is `COMPLETED`,
`PARTIALLY_FAILED` or `FAILED`. A source that stays unreachable gives `FAILED` with `retryable: true` and one error
`SOURCE_UNAVAILABLE`. The id of the source is in `GET /api/v1/sources` (`"fetchable": true`).

## Partners and roles

```bash
api -X PATCH -H 'Content-Type: application/json' -d '{"roles":["PARTNER"]}' http://localhost:8080/api/v1/admin/users/1
api -X PUT -H 'Content-Type: application/json' -d '{"userId":1}' http://localhost:8080/api/v1/admin/sources/2/owner
# as the partner:
api -F sourceId=2 -F file=@samples/demo-prices.csv http://localhost:8080/api/v1/partner/feeds
```
The upload answers `202 Accepted` with a `PENDING` job; read `/api/v1/partner/feeds/{id}` until it is finished. Another
partner's source or feed answers 404. The new role works at once in sessions that are already open.

## Create a product for a listing without a match

```bash
api -H 'Content-Type: application/json' -d '{"categoryId":5,"brand":"Annapoorna Mills","model":"Whole Wheat Atta","title":"Annapoorna Mills Whole Wheat Atta 25 kg"}' \
    http://localhost:8080/api/v1/admin/match-reviews/21/product
# 201 {"productId":16,"listingsMatched":3}
```
The identity attributes (25 kg) come from the listing. The same variant from other sources was waiting too, so
three listings were linked. If the product exists already the answer is 409 and names it.

## Profile, preferences and rate limits

```bash
api -X PUT -H 'Content-Type: application/json' -d '{"maxStores":2,"excludeStale":true}' http://localhost:8080/api/v1/me/preferences
api http://localhost:8080/api/v1/me
# {"email":"demo@nexora.local","displayName":"Demo User","preferences":{"maxStores":2,"excludeStale":true}}
```
Everything stored about the caller, and deleting the account (a wrong password answers 400, a success 204):
```bash
api -OJ http://localhost:8080/api/v1/me/export      # saves nexora-my-data.json
api -X POST -H 'Content-Type: application/json' -d '{"password":"..."}' http://localhost:8080/api/v1/me/deletion
```
Too many calls in a minute answer 429 with a `Retry-After` header:
```json
{"type":"https://nexora.local/problems/too-many-requests","title":"Too many requests","status":429,
 "detail":"Too many requests; try again in 6 s","instance":"/api/v1/auth/login"}
```
