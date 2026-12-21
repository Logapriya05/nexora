# API examples (Day 1)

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
