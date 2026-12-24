# Known limitations

Honest list of what is missing or partial. Updated on 2026-12-23.

## Library versions
- Spring Boot 4.2 gets free fixes until the end of 2027 (DECISIONS.md D42). After that the next version is due.

## Login limits (Phase 2)
- Rate limits are counted in memory by one instance and per address for guests, so many addresses together can still guess
  passwords. There is no lockout per account, because that would let anyone lock out somebody else.
- No email verification and no reset of a forgotten password. The first administrator is made with SQL.
- An account with a role besides USER cannot delete itself; an administrator removes the role first. If someone decided matches or changed sources,
  those records stay without a name (DECISIONS.md D51).
- Registration answers 409 for a used email, which reveals that the account exists.
- Sessions live in the server's memory: a restart logs everyone out, and a second instance would need a shared store.

## Partner feed limits
- An administrator assigns sources to partners; a partner cannot register one. A source has one partner.
- Partners upload the same CSV format as administrators. There is no API key for automatic uploads, only the login session.
- A partner cannot retry a job; uploading the file again is safe because saved prices are not duplicated.

## Price alert limits (Phase 2)
- Notifications appear only inside the app. Email or push would need an outside service. The unread count refreshes when the
  user changes tabs, not live.
- An alert compares the item price only, without shipping, delivery fees or coupons.
- After notifying, an alert stays quiet while the price is at or below the target, even if it drops further.
- If checking alerts fails, the price is saved and the check is repeated every minute, five times at most, and at the product's next price
  change. Administrators can list the failures through the API; there is no page for them.
- Alerts are checked when an offer changes, not by a timer. An offer that only becomes stale with time is noticed at the
  product's next price change.

## Day 3 scope limits (lists and optimizer)
- Store cost rules and coupons are read-only: they come from the V102 seed (three demo stores). There is no API to
  maintain them. Stores created by CSV imports have no rules, so they are priced with zero order-level charges and
  every plan using them carries a warning.
- Stock quantity is not modelled: an IN_STOCK listing is assumed to have the requested quantity.
- One coupon per order, on the item subtotal of the whole order or of certain products. The demo data has no coupon for certain products. No bank
  offers or cashback.
- The multi-store search is exhaustive and bounded (default 50,000 assignments). Bigger lists get the baseline and
  single-store plans plus a SKIPPED multi-store plan; no heuristic or DP fallback yet.
- The single-store plan takes each item's cheapest listing in that store; only the multi-store search considers a
  dearer listing in the same store (which could matter at a threshold). The recommendation always includes the exact
  multi-store result when it ran.
- Delivery constraints (region, delivery date) are not modelled; trade-offs shown are cost, number of stores and freshness.
- The start page can be up to a minute old, and one visitor per minute waits while it is read again (DECISIONS.md D40).

## Redis and Kafka
- Both are optional and **not used on the live site**: the free hosting has no room for them. There the application runs from PostgreSQL alone.
- Neither is needed for the current amount of data and imports. They were added on the owner's wish; the measured gains and costs are in [performance/README.md](performance/README.md#with-redis-and-kafka).
- A list sorted by price can be up to a minute behind while a long import runs, or if Redis failed at the moment of clearing.
- One Kafka broker without copies, without encryption or login. That is for one machine only.
- Two instances of the application share the cache and the import jobs, but not login sessions and rate limits, and a starting instance still marks running imports of the others as interrupted.

## Day 2 scope limits
- Imports are limited to 5,000 rows / 5 MB. The background worker runs one job at a time, so a large file delays the jobs behind it.
  A waiting job can be cancelled, a running one cannot be stopped; pausing a source stops new imports and keeps its queued jobs waiting. About 80 new rows per
  second against 20,000 products in the cloud container ([measurements](performance/README.md)). Each row is its own transaction.
- Interrupted jobs are detected at startup, which assumes a single application instance.
- The stored file of a failed job is deleted after 30 days (`nexora.ingestion.file-retention`). After that the job cannot be retried; upload the file again.
- The only network source is a synthetic seller API served by this application itself. A real one needs its own `SourceFetcher`
  and terms that allow the use.
- Matching links few listings without a person: 15.8 % on real electronics (98.9 % of the links right) and 0.4 % on real groceries, where a blind test counted 74.6 % of the links as
  right ([measurement](matching-accuracy.md)). Products with the same maker, words and size can only be told apart by a barcode.
- Barcodes are read from CSV files that have the column. The demo data and the synthetic seller API have none, and a product knows its barcodes only after a reviewer has
  linked a listing that has one. How accurate matching by barcode is has not been measured: the blind test uses barcodes as its answer key, so it cannot judge them.
- Matching is rule-based (`rules-v6`) with a small hard-coded brand alias list. Ounces and pounds are not read. Units are read as gigabytes, grams, millilitres, millimetres and pieces.
  Clothing sizes are not attributes, and a title with two different lengths or generations gives none. Unmatched listings are never turned
  into new canonical products automatically; a reviewer creates them. After that up to 200 waiting listings of the brand are
  matched again. Products cannot be edited or merged, and categories cannot be moved or deleted, in the app.
- A decided listing can be moved to another product, but not put back into the queue. Its new product must agree in every attribute that both state.
- The audit trail covers review decisions, source changes, import starts and role changes. Logins and changes made with SQL are not in it,
  and rows are append-only by application code, not by a database permission.
- A reviewer's REJECTED listing is matched again only if its title or identity attributes change in a later import.
- Only `INR` prices are accepted.
- The product search "lowest price" still includes AGING/STALE offers; offers carry a freshness badge instead.

## Buy now or wait
- It compares today with the last 60 days and predicts nothing. It knows no festivals, sale dates or seasons.
- **It is not proven to save money.** On ten years of real wholesale prices, following `WAIT` saved 3 % when buying on the very day the price turned, and nothing certain one market day later
  ([measurement](advice-accuracy.md)). How it does for real shops is unknown.
- `BUY_NOW` means cheaper than usual, not that the price will stop falling.
- Item prices only, without delivery and coupons. Whether a store had the product in stock on a past day is not stored, so a past low price may not have been available.
- The real mandi prices have no such advice: their history began on 22 December 2026.

## Mandi prices
- Wholesale prices of loose produce. They are not compared with shop offers, not used by the shopping list and cannot have alerts.
- The source offers only the current day. An evening on which the site or the source was down stays a gap.
- The unit is assumed, not stated by the API ([data-sources.md](data-sources.md)). A few products are sold by other units and look odd.
- Names are shown as published, misspellings included, so one product can appear under two names.
- Two application instances would both fetch. The result is the same, but the source gets twice the requests.

## Not built
- Text search is substring matching (`pg_trgm` index): no ranking, spelling tolerance or word order. One and two letter terms
  cannot use the index. Sorting listings by title sorts the whole result.
- Multi-currency. Prices are stored with a currency code, but the lowest-price summary assumes one currency.
- The Compose file is for one local machine: no HTTPS, no automatic backups ([backup.md](backup.md)), one app instance. The free hosting setup sleeps when nobody
  visits and is slow to wake up ([deployment.md](deployment.md)).
- Base images are pinned by tag, not by digest. The Java and npm libraries and the Alpine packages of the image are checked for known vulnerabilities every week and when they change;
  the Java runtime inside the image is not, it follows the base image.
- Following a product only bookmarks it; notifications need a price alert.
- Sorting the catalog by price computes the lowest offer of every matching product: about 150 ms with 20,000 products, against
  about 15 ms by name. With Redis only the first visitor waits.
- The load test ran on one machine that also ran the database and the test itself, for 15 to 20 seconds. It says nothing about
  longer runs or real networks.
- Metrics are read at `/actuator/metrics`. They restart at zero with the application. The Grafana dashboard is for a local machine; the live site has none, and nothing sends a warning.

## Data
- The daily prices of the live site are calculated, not collected. They follow plausible patterns but say nothing about real shops.
- Demo accounts are limited per address like logins, and deleted after a day.
- All seed brands, stores, URLs (`example.invalid`) and prices are synthetic. Seed timestamps are fixed
  (1 and 15 December 2026), so seed offers show as AGING and then STALE. That is intentional.
- `samples/demo-prices.csv` is synthetic too and is meant for source 2 (`Demo CSV Feed (synthetic)`, type MOCK),
  so its listings are labelled synthetic. Its timestamps are 14 to 21 December 2026.
- The seeded coupons are valid until 30 June 2027. After that the seeded optimizer totals, and the integration tests that
  assert them, change.
