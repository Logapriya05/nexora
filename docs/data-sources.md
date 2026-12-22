# Data sources

**Everything in this repository is synthetic.** Brands, stores, URLs (`example.invalid`) and prices are invented. Nothing was
scraped or copied from a shop.

| Source | Type | How it arrives | Permission |
|---|---|---|---|
| Demo Seed (synthetic) | `MOCK` | SQL seed `V100` | written for this project |
| Demo CSV Feed (synthetic) | `MOCK` | upload of [samples/demo-prices.csv](../samples/demo-prices.csv) | written for this project |
| Mock Seller API (synthetic) | `MOCK` | read over HTTP from an endpoint of this application | written for this project |
| Simulated market feed | `MOCK` | calculated by this application, see below | written for this project |
| Demo Partner Feed (synthetic) | `MOCK` | upload by the partner account | written for this project |

Listings of a `MOCK` source carry `"synthetic": true` in the API. The page says once, at the top, that prices are simulated.

## Simulated market feed
With `NEXORA_SHOWCASE=true`, [catalog.txt](../backend/src/main/resources/showcase/catalog.txt) lists the products with a usual price, and
the application calculates what each of 8 invented stores asks on a given day. The prices go through the normal import and matching.
Reasons: [DECISIONS.md D33](../DECISIONS.md). The product pictures are Fluent Emoji by Microsoft (MIT, licence next to the files).

## Adding a real source
1. Use a public API, a dataset or a partner's file whose terms allow storing and showing prices. If the terms forbid it, do not use it.
2. Register it under **Sources** with its type and the address of its terms. That is saved as `terms_reference`.
3. For a file, follow [csv-format.md](csv-format.md). For an API, add a `SourceFetcher`.

## Product ids
`(source, external_id)` identifies a listing, so the source must send the same `external_id` for the same offer every time. If it changes,
NEXORA sees a new listing. The sample ids (`CSV-1001` and so on) are fixed by hand. The seller API's ids are fixed in its code.

## What is stored
Per listing: source, external id, the job and line that last changed it, and the source's own update time if it sends one. Each price
has its observation time and import job. An uploaded file is kept only while its import can still be retried.
