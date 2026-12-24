# CSV import format

`POST /api/v1/admin/ingestion-jobs` (multipart: `sourceId`, `file`). UTF-8 (any other encoding fails the file), comma separated, one header row,
RFC 4180 quoting (`"Atta, Whole Wheat (5 kg)"`, `"say ""hi"""`). Header names are case-insensitive; unknown
columns are ignored. Limits: 5,000 data rows (`NEXORA_INGESTION_MAX_ROWS`) and 5 MB (`NEXORA_MAX_UPLOAD_SIZE`).
Sample: [samples/demo-prices.csv](../samples/demo-prices.csv).

| Column | Required | Rules |
|---|---|---|
| `external_id` | yes | The source's product id, max 200 chars. `(source, external_id)` is the idempotency key. |
| `store_name` | yes | Seller name, max 120. Stores are created per source on first use. |
| `store_region` | no | Max 60, default `Unspecified`. |
| `title` | yes | Max 300. Identity attributes are read from it (see below). |
| `brand` | yes | Max 120. Compared case- and punctuation-insensitively, with a small alias list. |
| `model` | no | Max 120. Compared without spaces/punctuation (`Z5-Lite` = `z5 lite`). If empty, the model is looked for in the title. |
| `barcode` | no | GTIN (UPC, EAN) of 8, 12, 13 or 14 digits; spaces and hyphens are ignored. The last digit is checked. Stored with 14 digits. Numbers a shop gives itself (EAN starting with 2, for example) are accepted but not stored, because another shop uses them for something else. Format the column as text: a spreadsheet drops leading zeros or writes `8.9E+12`. |
| `price` | yes | Non-negative, at most 2 decimals. `1,299`, `₹1299.5`, `Rs. 49` accepted. `10.999` is rejected, never rounded. |
| `currency` | yes | ISO code. Only `INR` is accepted for now (no FX conversion). |
| `shipping_cost` | no | Same rules as price, default `0.00`. |
| `availability` | yes | `IN_STOCK`, `OUT_OF_STOCK`, `DISCONTINUED` (also `in stock`, `sold out` ...). |
| `url` | no | Absolute `http`/`https` URL, max 1000. |
| `observed_at` | yes | ISO-8601 with offset, e.g. `2026-12-20T10:15:00Z` or `2026-12-20T15:45:00+05:30`. Not more than 5 minutes in the future. |
| `source_updated_at` | no | Same format; stored as provenance. |
| `storage` | no | `128`, `128GB`, `1TB`. Must agree with the title if the title states one. |
| `color` | no | Free text, normalized (`Gray` = `grey`). |
| `size` | no | One weight or volume: `5 kg`, `500g`, `1 L`, `250 ml`. |

## Identity attributes read from the title
`storage_gb` (`128GB`, `1TB`; `8GB RAM` is ignored), `net_weight_g` (`5 kg` → 5000; a bare `5G` is a network,
not grams), `volume_ml` (`1 L` → 1000), `pack_count` (`pack of 6`, `6 pcs`), `color` (common colour words,
brand words excluded: "Harvest **Gold**" is not a colour), `form_factor` (`in-ear` for earbuds/TWS, `over-ear`),
`length_mm` (`43 inch` → 1092, `24 cm` → 240; two different lengths give none), `generation` (`2nd Gen` → 2; `USB 3.2 Gen 2` is a port and is ignored).
Two different values for one key, or a column that contradicts the title, rejects the row (`ATTRIBUTE_CONFLICT`).

## What happens to each row
1. Validated and normalized. Every problem in the row is reported, not only the first.
2. Upserted by `(source, external_id)`; a price observation is appended keyed by `(listing, observed_at)`:
   - same instant and same price already stored: counted as a **duplicate**, nothing written;
   - same instant, different price: rejected (`OBSERVATION_CONFLICT`);
   - newer than the current price: stored, and the listing's current price/availability move to it;
   - older (late row): stored in history only.
3. New listings, and listings whose title/brand/model/attributes/barcode changed, go through matching. A barcode that is only added to a matched listing
   does not undo the match, and a row without a barcode does not delete the stored one.
4. Each row commits in its own transaction. A failed row is recorded in `ingestion_errors` and never rolls back others.

Job status: `COMPLETED` (no failed rows), `PARTIALLY_FAILED`, or `FAILED` (unreadable file or every row failed).
Re-running a file is always safe.

## Error codes
`MALFORMED_ROW`, `MISSING_FIELD`, `FIELD_TOO_LONG`, `INVALID_AMOUNT`, `UNSUPPORTED_CURRENCY`, `INVALID_AVAILABILITY`,
`INVALID_URL`, `INVALID_BARCODE`, `INVALID_TIMESTAMP`, `FUTURE_TIMESTAMP`, `ATTRIBUTE_CONFLICT`, `OBSERVATION_CONFLICT`, `CURRENCY_CHANGED`
(all permanent: fix the file), `DB_CONSTRAINT`, `UNEXPECTED` (retryable: re-run the import), and `INVALID_FILE` (line 0: bad header, unterminated quote, too many rows).
