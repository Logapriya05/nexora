# How accurate is the matching?

Measured on 2026-12-23 with real product names, not with the simulated catalog.
[MatchingAccuracyTest](../backend/src/test/java/com/nexora/matching/service/MatchingAccuracyTest.java) repeats it in every test run.

**In short:** of 205 links made without a person, 203 are right (99.0 %). But only 203 of 1,088 listings (18.7 %) are linked without a
person. For another 589 the right product is the suggestion in the review queue.

## Data
[Abt-Buy](../backend/src/test/resources/matching/abt-buy/README.md): two real electronics shops, with the pairs that are the same product.
Abt is the catalog (1,081 products), Buy sends the listings (1,092, of which 1,088 have a product in the catalog). Every listing has only
its title and maker, as the shop wrote them; model, colour and storage have to be read from the title. Typical pair:

- `Sony Turntable - PSLX350H`
- `Sony PS-LX350H Belt-Drive Turntable`

## Result
| | `rules-v2` | `rules-v3` |
|---|---|---|
| Linked automatically, right | 50 | 203 |
| Linked automatically, wrong | 1 | 2 |
| **Precision** of automatic links | 98.0 % | **99.0 %** |
| **Recall** of automatic links | 4.6 % | **18.7 %** |
| In review, right product suggested | 534 | 589 |
| In review, wrong product suggested | 315 | 108 |
| Right product linked or suggested | 53.7 % | 72.8 % |
| No product found | 182 | 180 |
| Refused by the import (no maker, or two colours in the title) | 10 | 10 |

With 205 links, 99.0 % is an estimate: the true value is probably between 96.5 % and 99.7 % (95 % Wilson interval).

**The two wrong links** (Sony DSC-W150 silver, Whirlpool WTW6700TU) have the same maker and model code on both sides, and the labels name no
product for these listings. They look like gaps in the labels, but they are counted as wrong.

**When the right product is missing from the catalog** (taken out for every listing), the matcher makes the same two links and no other. It
does not fall back to a similar product. The review queue then shows a wrong suggestion for 879 listings, so a reviewer must read it.

## What changed in `rules-v3`
The first measurement showed the main cause: sellers split model codes differently (`PS-LX350H` and `PSLX350H`), and a code found in the title
got only part of the points. Now whole words that together spell the model count, and a maker's code in the title counts in full
([DECISIONS.md D50](../DECISIONS.md)). Examples of all listings were read before the change, so this is not a blind test. The two halves of the
listings, split by id, agree: 105 of 105 and 98 of 100 automatic links are right.

## Why so many still need a person
- **The listing leaves out an attribute, mostly the colour:** 347 of the 589 right suggestions. The matcher does not guess, by design.
- **The maker is written differently** (`LG Electronics` and `LG`, `Canon Camcorders` and `Canon`): 173 of the 180 listings without a product.
- **The seller's title has no model code,** or another one than the catalog: 107 of the 589.

## What this does not show
- One category (electronics), two American shops, names from before 2010. Indian groceries or phones may differ.
- Every listing came without a model column. With one, more should be linked; that was not measured.
- A code followed by a separate suffix (`DSC-W150/B`) can be linked to the product without it if neither side states what the suffix means.
