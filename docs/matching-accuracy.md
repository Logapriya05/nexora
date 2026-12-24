# How accurate is the matching?

Measured on 2026-12-23 with real product names, not with the simulated catalog. Rules: `rules-v5`.
`rules-v6` adds barcodes and decides listings without one the same way, so the numbers still hold. They say **nothing about matching by barcode**: here the barcode is the
answer key, and a matcher that may see the key would always look right.
[MatchingAccuracyTest](../backend/src/test/java/com/nexora/matching/service/MatchingAccuracyTest.java) repeats the first two rows in every test run.

| Names | Used to improve the rules? | Automatic links right (precision) | Listings linked automatically (recall) | Right product linked or suggested |
|---|---|---|---|---|
| Electronics, Abt-Buy | yes | 172 of 174 (98.9 %) | 15.8 % | 81.3 % |
| Groceries, first sample | yes, after its first run | 10 of 13 | 0.5 % | 36.0 % |
| **Groceries, second blind test** | **no** | **217 of 291 (74.6 %)** | **0.4 %** | **33.9 %** |

**In short:** 99 % holds for electronics with a maker's code. On groceries, which have no codes, the blind test counts 74.6 % of the links as right, and almost
everything goes to a person. The 95 % interval of the blind result is 69 to 79 % (Wilson).

**What the 74 wrong links are:** all of them were read. Maker, words and size are the same on both sides, only the barcode is different, for example
`KIKKOMAN SOY SAUCE 296 mL` with two barcodes. Some are probably the same product in a new package, others are certainly not (`ROCKSTAR ENERGY DRINK 473 mL` exists in many
flavours, and the name does not say which). The names cannot decide it, so all count as wrong. **Only a barcode helps.** Since `rules-v6` NEXORA reads one if the source sends it ([D56](../DECISIONS.md)).

## Electronics (Abt-Buy)
[Abt-Buy](../backend/src/test/resources/matching/abt-buy/README.md): two real electronics shops, with the pairs that are the same product.
Abt is the catalog (1,081 products), Buy sends the listings (1,092, of which 1,088 have a product in the catalog). Every listing has only
its title and maker, as the shop wrote them; model, colour and storage have to be read from the title. Typical pair:

- `Sony Turntable - PSLX350H`
- `Sony PS-LX350H Belt-Drive Turntable`

| | `rules-v2` | `rules-v3` | `rules-v4` | `rules-v5` |
|---|---|---|---|---|
| Linked automatically, right | 50 | 203 | 205 | 172 |
| Linked automatically, wrong | 1 | 2 | 2 | 2 |
| In review, right product suggested | 534 | 589 | 680 | 713 |
| In review, wrong product suggested | 315 | 108 | 166 | 166 |
| No product found | 182 | 180 | 29 | 29 |
| Refused by the import (no maker, or two colours in the title) | 10 | 10 | 10 | 10 |

- **`rules-v3`:** model codes count however the seller splits them ([D50](../DECISIONS.md)).
- **`rules-v4`:** spellings of one maker are the same, such as `LG Electronics` and `LG` ([D54](../DECISIONS.md)). This helped the reviewer much more than the automatic
  links, because most listings also leave out the colour, and the matcher does not guess.
- **`rules-v5`:** stricter for names without a code ([D55](../DECISIONS.md)). 33 right links less here, in exchange for fewer wrong ones on groceries.

The two wrong links (Sony DSC-W150 silver, Whirlpool WTW6700TU) have the same maker and code on both sides, and the labels name no product for them. They look like gaps in the
labels but count as wrong. With the right products taken out of the catalog, the matcher makes these two links and no other.

## Groceries, first blind test
2,000 of 16,994 listings had their product in the catalog of 31,351. Result with `rules-v4`: **49 links right, 57 wrong (46.2 %)**, 671 right and 12,985 wrong suggestions.
The cause was a real fault: a name such as "Whole Milk" was linked although the listing said "Lactose Free Whole Milk", or although no size was stated. `rules-v5` corrects it.

## Groceries, second blind test
420,762 listings, 586,799 products, 52,951 listings with their product. Result with `rules-v5`: 217 right, 74 wrong, 17,735 right and 362,207 wrong suggestions, 35,965
without a product, 4,564 refused.

- 53 of the 74 wrong links belong to listings whose product is not in the catalog.
- 65 of the 217 right links have letter by letter the same title on both sides. Someone may have copied them from the USDA into Open Food Facts, which makes them easy.
- Wrong suggestions are normal here: 368,000 listings have no product in the catalog. In the application they would cost reviewers time.

## What this does not show
- Indian products. No labelled set with clear terms was found.
- Groceries whose sizes are only in ounces: NEXORA does not read ounces, so they go to review.
- Listings with a model column. With one, more should be linked; that was not measured.
- A code followed by a separate suffix (`DSC-W150/B`) can be linked to the product without it if neither side states what the suffix means.

## Blind test: plan
Written and pushed before any of the new names were downloaded. Rules: `rules-v4`, as in this commit.

- **Listings:** USDA FoodData Central, branded foods, October 2026: brand name (or the owner's name if there is none), description, package weight.
  Title = brand, description, package weight. No model column.
- **Catalog:** Open Food Facts, dump of 23 December 2026: first brand, product name, quantity. Model = product name without the brand in front of it.
  Records created or last changed by the USDA import are left out, because their names would be copies. So are records without brand or name.
- **Truth:** the same barcode, leading zeros removed. If the USDA has several versions of a barcode, the newest counts.
- **Sample:** groups of barcodes with the same first 7 digits (of 13), in the order of the SHA-256 of these digits, whole groups, until 2,000 listings have
  their product in the catalog. All listings and all catalog products of these groups take part, also listings without a product.
- **Counting:** a link to another barcode is wrong, even if the product looks the same.
- **Reported:** the first complete run, whatever it says. Only errors in reading the files may be corrected, and would be named here.

## Second blind test: plan
Written after the first blind test and before the second. `rules-v5` was made with the errors of the first sample in view, so that sample cannot
judge it. The rules are final as in this commit. The second test takes **all remaining groups of barcodes** of the same two databases, which nobody has looked at,
and changes nothing else. Its first complete run is reported.

Both plans were pushed before the tests they describe: commits `bb7f236` and `60971db`. The second sample is too large for the repository; `select.py` in
[the folder of the first](../backend/src/test/resources/matching/groceries/README.md) draws it again.
