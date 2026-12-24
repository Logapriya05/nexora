# Scope

NEXORA compares product listings from several sellers, works out which listings are the same product, records observed prices over
time, and calculates explainable ways to buy a shopping list.

## Users
| User | Wants to |
|---|---|
| Guest | search products, compare offers, see price history |
| Registered user | keep shopping lists, compare ways to buy them, follow products, get price alerts |
| Data partner | send a price feed for their own source and see its errors |
| Reviewer | decide on listings the rules were unsure about, add missing products |
| Administrator | manage sources, imports, categories, users; read the audit trail and metrics |

## Main journey
Import, normalize, match (or review), save the price, search and compare, shopping list, comparison, alert.

## Definitions
- **Canonical product:** one exact variant that can be bought, for example "Annapoorna Mills Whole Wheat Atta, 5 kg". Created by a reviewer, never by an import.
- **Listing:** one seller's offer as the source describes it. It keeps its own title, URL and price, and points to a product only when matched.
- **Price observation:** the price of a listing at the time the source gave. Never overwritten.
- **Currency:** INR only. Rows in another currency are rejected, not converted. Amounts are stored with their currency code.
- **Tax:** listed prices are taken as they are. Tax that a seller adds on top is not in the data, and every comparison says so.

## Categories and what makes a variant
NEXORA is about groceries: fruits, vegetables, staples, dairy, snacks, drinks, and the personal care and cleaning goods that grocery shops sell (D58). The small demo has 10 products,
the live site 105 in a simulated market. The same attributes are read for every product; a product defines the ones that identify it.

| Kind of product | Attributes that must agree |
|---|---|
| Food and liquids | `net_weight_g` or `volume_ml`, `pack_count` |
| Anything whose title states it | `color`, `length_mm` |

Brand and model are compared for all of them. The matcher also still reads storage size, form factor and generation, which its test on real electronics needs ([matching accuracy](matching-accuracy.md)). Clothing sizes are not read as attributes.

## States of a listing
| State | Meaning |
|---|---|
| `IN_STOCK`, `OUT_OF_STOCK`, `DISCONTINUED` | What the source says. Only `IN_STOCK` counts for the lowest price, comparisons and alerts |
| Fresh, aging, stale | Last observed within 24 hours, within 7 days, or longer ago. Shown on every price |
| Unknown price | Does not exist: a row without a valid price is rejected, and the last known price ages |

## Mandi prices
Real wholesale prices of loose produce, on a page of their own. They are not offers for catalog products, so they are never matched or compared with shops.

## Out of scope
Scraping sites that do not allow it, machine-learning matching, checkout and payment, Spark or Hadoop, several regions, and
microservices. Spring Batch was considered and left out (D10 in [DECISIONS.md](../DECISIONS.md)). Redis is an optional addition (D43); Kafka was removed again (D59).
