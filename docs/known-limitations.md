# Known limitations

Honest list of what is missing or partial. Updated at the end of Phase 2 (2026-12-21).

## Login limits (Phase 2)
- No rate limit or lockout on login and registration yet, so passwords can be guessed at the speed of BCrypt.
- No email verification, password change or reset, and no screen or API to manage users: roles are granted with SQL.
- Registration answers 409 for a used email, which reveals that the account exists.
- Sessions live in the server's memory: a restart logs everyone out, and a second instance would need a shared store.
- The store/data-partner role from the spec does not exist because there is no partner feed yet.

## Price alert limits (Phase 2)
- Notifications appear only inside the app. Email or push would need an outside service. The unread count refreshes when the
  user changes tabs, not live.
- An alert compares the item price only, without shipping, delivery fees or coupons.
- After notifying, an alert stays quiet while the price is at or below the target, even if it drops further.
- Alerts are checked when an offer changes, not by a timer. An offer that only becomes stale with time is noticed at the
  product's next price change.

## Day 3 scope limits (lists and optimizer)
- Store cost rules and coupons are read-only: they come from the V102 seed (three demo stores). There is no API to
  maintain them. Stores created by CSV imports have no rules, so they are priced with zero order-level charges and
  every plan using them carries a warning.
- Stock quantity is not modelled: an IN_STOCK listing is assumed to have the requested quantity.
- One coupon per order, store-wide, on the item subtotal. No product-specific coupons, bank offers or cashback.
- The multi-store search is exhaustive and bounded (default 50,000 assignments). Bigger lists get the baseline and
  single-store plans plus a SKIPPED multi-store plan; no heuristic or DP fallback yet.
- The single-store plan takes each item's cheapest listing in that store; only the multi-store search considers a
  dearer listing in the same store (which could matter at a threshold). The recommendation always includes the exact
  multi-store result when it ran.
- Delivery constraints (region, delivery date) are not modelled; trade-offs shown are cost, number of stores and freshness.
- Redis was not added: no read is hot enough to justify it yet (DECISIONS.md D18).

## Day 2 scope limits
- Imports run synchronously inside the HTTP request (max 5,000 rows / 5 MB). No background worker, and a running job cannot be
  paused; pausing a source only stops new imports and retries. About 80 new rows per second against 20,000 products in the cloud
  container ([measurements](performance/README.md)), so a full file takes about a minute. Each row is its own transaction.
- Interrupted jobs are detected at startup, which assumes a single application instance.
- Only database races and lock failures are retried automatically. There is no network source yet that could time out.
- The stored file of a job that is never retried stays in the database (up to 5 MB each); there is no clean-up.
- Only CSV has an adapter. Partner feeds and public APIs would implement `SourceRecordAdapter` (Phase 2).
- Matching is rule-based (`rules-v1`) with a small hard-coded brand alias list. Unmatched listings are never turned
  into new canonical products automatically; creating products is not exposed in the API yet.
- A review decision cannot be undone from the app: an approved or rejected listing leaves the queue for good.
- The audit trail covers review decisions, new sources and import starts. Logins and role changes made with SQL are not in it,
  and rows are append-only by application code, not by a database permission.
- A reviewer's REJECTED listing is matched again only if its title or identity attributes change in a later import.
- Only `INR` prices are accepted.
- The product search "lowest price" still includes AGING/STALE offers; offers carry a freshness badge instead.

## Not built
- Redis cache-aside (product detail / comparison summaries) once a measured hot read justifies it, with outage fallback.
- Text search is substring matching (`pg_trgm` index): no ranking, spelling tolerance or word order. One and two letter terms
  cannot use the index. Sorting listings by title sorts the whole result.
- Multi-currency. Prices are stored with a currency code, but the lowest-price summary assumes one currency.
- Deployment, rate limiting. The Compose file is for one local machine: no HTTPS, no backups, one app instance.
- Base images are pinned by tag, not by digest, and images are not scanned for vulnerabilities.
- Following a product only bookmarks it; notifications need a price alert.
- Sorting the catalog by price computes the lowest offer of every matching product: about 150 ms with 20,000 products, against
  about 15 ms by name.
- API times were measured with one client at a time; behaviour under concurrent load has not been measured.

## Data
- All seed brands, stores, URLs (`example.invalid`) and prices are synthetic. Seed timestamps are fixed
  (1 and 15 December 2026), so seed offers show as AGING and then STALE. That is intentional.
- `samples/demo-prices.csv` is synthetic too and is meant for source 2 (`Demo CSV Feed (synthetic)`, type MOCK),
  so its listings are labelled synthetic. Its timestamps are 14 to 21 December 2026.
- The seeded coupons are valid until 30 June 2027. After that the seeded optimizer totals, and the integration tests that
  assert them, change.
