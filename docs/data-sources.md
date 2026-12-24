# Data sources

**Shops are synthetic, mandi prices are real.** Brands, stores, URLs (`example.invalid`) and shop prices are invented. Nothing was
scraped or copied from a shop. The page **Mandi prices** shows official wholesale prices, kept apart from the shop offers.

| Source | Type | How it arrives | Permission |
|---|---|---|---|
| Demo Seed (synthetic) | `MOCK` | SQL seed `V100` | written for this project |
| Demo CSV Feed (synthetic) | `MOCK` | upload of [samples/demo-prices.csv](../samples/demo-prices.csv) | written for this project |
| Mock Seller API (synthetic) | `MOCK` | read over HTTP from an endpoint of this application | written for this project |
| Simulated market feed | `MOCK` | calculated by this application, see below | written for this project |
| Demo Partner Feed (synthetic) | `MOCK` | upload by the partner account | written for this project |
| Abt-Buy names (real) | tests only | [files](../backend/src/test/resources/matching/abt-buy/README.md) in the test folder | Creative Commons, version not stated |
| USDA FoodData Central and Open Food Facts names (real) | tests only | [files](../backend/src/test/resources/matching/groceries/README.md) in the test folder | CC0 1.0 and Open Database License |
| Past mandi prices 2015 to 2025 (real) | one measurement, not stored here | [copy of the data.gov.in data](advice-accuracy.md#repeat-it) | Government Open Data License - India |
| Mandi prices (real) | own tables | API of data.gov.in, once every evening | Government Open Data License - India |

Listings of a `MOCK` source carry `"synthetic": true` in the API. The page says once, at the top, that prices are simulated.

## Simulated market feed
With `NEXORA_SHOWCASE=true`, [catalog.txt](../backend/src/main/resources/showcase/catalog.txt) lists the products with a usual price, and
the application calculates what each of 8 invented stores asks on a given day. The prices go through the normal import and matching.
Reasons: [DECISIONS.md D33](../DECISIONS.md). The product pictures are Fluent Emoji by Microsoft (MIT, licence next to the files).

## Mandi prices
[Current Daily Price of Various Commodities from Various Markets (Mandi)](https://www.data.gov.in/resource/current-daily-price-various-commodities-various-markets-mandi),
Ministry of Agriculture and Farmers Welfare, on data.gov.in. The platform's licence allows commercial and other use when the source is named, which the page does.
Read through the API with a personal key; the website itself is not scraped. On 22 December 2026 it had 17,289 rows from 1,821 markets in 28 states.

- **Unit:** the API names none. Values are read as rupees per quintal (100 kg), the usual unit of mandi prices. They agree with the wholesale
  averages the Department of Consumer Affairs published for the same day (potato 14.00 against 17.06 rupees per kg, onion 32.00 against 37.45).
- **Rejected:** no number, no valid date, older than 7 days or in the future, lowest, usual and highest price out of order, or below 1 rupee per kg.
  That was 55 rows on that day, some of them 0.01 rupees per 100 kg.
- **Typical price:** the median of all prices of a day. Other odd values stay, because some of them are true.
- **Kept:** single prices for 30 days, typical prices for good. The source offers only the current day.

Reasons: [DECISIONS.md D34](../DECISIONS.md).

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
