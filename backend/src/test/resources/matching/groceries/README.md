# Groceries: the same barcodes in two public databases

Test data only; it is not part of the application. Real names, chosen by `select.py` as planned in [docs/matching-accuracy.md](../../../../../../docs/matching-accuracy.md).

| File | Content | Licence |
|---|---|---|
| `listings.csv.gz` | 16,994 names, brands and package weights from [USDA FoodData Central](https://fdc.nal.usda.gov/), branded foods of 2026-10-29 | public domain (CC0 1.0) |
| `catalog.csv.gz` | 31,351 brands, names and quantities from [Open Food Facts](https://world.openfoodfacts.org/), dump of 2026-12-23 | [Open Database License](https://opendatacommons.org/licenses/odbl/1-0/), © Open Food Facts contributors; this extract is under the same licence |

The id is the barcode without leading zeros. The same id means the same product.

`python3 -I select.py branded_food.csv food.csv off.tsv <directory>` draws this sample, and with `rest` behind it the much larger second one. Open Food Facts changes
every day, so a later dump gives slightly different files.
