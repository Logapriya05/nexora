# API examples

Responses below were captured from the running backend with the demo seed. Output shortened with `…`.

## Health
```bash
curl http://localhost:8080/actuator/health
```
```json
{"status":"UP"}
```

## Search products
```bash
curl "http://localhost:8080/api/v1/products?category=electronics&size=3"
```
```json
{"content":[
  {"id":4,"brand":"Auralis","model":"Buds Pro","title":"auralis buds pro white","categorySlug":"headphones",
   "status":"ACTIVE","inStockOfferCount":3,"lowestPrice":4399.00,"currency":"INR"},
  …],
 "page":0,"size":3,"totalElements":5,"totalPages":2}
```
`category` includes sub-categories. `query` matches title, brand or model (case-insensitive).
`brand` is an exact, case-insensitive match. An unknown category returns an empty page.

## Product detail
```bash
curl http://localhost:8080/api/v1/products/1
```
```json
{"id":1,"brand":"Novatek","model":"X2","title":"novatek x2 128gb black",
 "category":{"id":2,"parentId":1,"name":"Smartphones","slug":"smartphones"},"status":"ACTIVE",
 "attributes":[{"key":"color","value":"black"},{"key":"storage_gb","value":"128"}],
 "inStockOfferCount":2,"lowestPrice":22999.00,"currency":"INR"}
```
`lowestPrice` counts only in-stock matched offers (an out-of-stock offer at 22,799 is ignored).

## Product listings
```bash
curl http://localhost:8080/api/v1/products/1/listings
```
```json
[{"id":3,"storeId":3,"storeName":"ValueBazaar Demo","storeRegion":"Mumbai","sourceName":"Demo Seed (synthetic)",
  "synthetic":true,"title":"Novatek X2 128 GB - Black","url":"https://example.invalid/valuebazaar-demo/VB-0003",
  "availability":"OUT_OF_STOCK","currency":"INR","price":22799.00,"shippingCost":0.00,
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
  {"rowNumber":13,"sourceRecordKey":"CSV-1010","errorCode":"ATTRIBUTE_CONFLICT",
   "message":"storage_gb column says 256 but the title says 128","retryable":false,"attemptCount":1},
  {"rowNumber":14,"sourceRecordKey":"CSV-1011","errorCode":"INVALID_AMOUNT",
   "message":"price '-7499.00' must be a non-negative amount with at most 2 decimals","retryable":false,"attemptCount":1},
  …],"page":0,"size":50,"totalElements":5,"totalPages":1}
```
A file without the required header fails as a whole:
```json
{"id":5,"status":"FAILED","recordsSeen":0, …,
 "failureReason":"Header is missing required columns: availability, brand, currency, external_id, observed_at, price, store_name, title"}
```

## Matching results (from `match_decisions`)
| CSV row | Outcome | Score | Reason (shortened) |
|---|---|---|---|
| Novatek X2 5G (Black, 128 GB) | AUTO_MATCHED → product 1 | 0.9700 | product 2 excluded: storage_gb 128 vs 256 |
| Novatek X2 Smartphone 512GB Black | NO_CANDIDATE (PENDING) | – | product 1 and 2 excluded: storage_gb 512 vs 128 / 256 |
| Novatek X2 Black | NEEDS_REVIEW, suggests product 1 | 0.7575 | listing does not state storage_gb; ambiguous with product 2 |
| Harvest Gold Basmati Rice 5 kg | AUTO_MATCHED → product 6 | 0.8950 | product 7 excluded: net_weight_g 5000 vs 1000 |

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

## Listing search
```bash
curl "http://localhost:8080/api/v1/listings?matchStatus=NEEDS_REVIEW&freshness=FRESH&sort=PRICE_ASC"
curl "http://localhost:8080/api/v1/listings?minPrice=5&maxPrice=1"
```
```json
{"type":"https://nexora.local/problems/validation","title":"Invalid request","status":400,
 "detail":"minPrice must not be greater than maxPrice","instance":"/api/v1/listings"}
```
