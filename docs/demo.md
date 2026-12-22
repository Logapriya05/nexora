# Demonstration (about four minutes)

Start the application ([README](../README.md#run-everything-in-docker)) with `NEXORA_DEMO_PASSWORD` set. All steps use the page; nothing is
edited in the database. The numbers are those of a fresh database.

1. **Catalog**, as a guest. Open *Novatek X2 128gb black*. One offer is out of stock, and old prices are marked aging or stale. The lowest price ignores the one out of stock.
   The 256 GB phone is a separate product. Press **History** on an offer.
2. Log in as `admin@nexora.local`, open **Import CSV**, source *Demo CSV Feed (synthetic)*, file `samples/demo-prices.csv`.
   11 rows are saved, 4 are rejected, each with its line and reason.
3. Import the same file again: 11 duplicates, 0 new listings, 0 new prices.
4. Log in as `reviewer@nexora.local`, open **Review queue**, choose *Novatek X2 Black*. The listing does not state its storage, so the rules
   suggested the 128 GB phone with a score of 0.76 and stopped there.
5. Switch to **Pending** and choose *Novatek X2 Smartphone 512GB Black*. Find the 256 GB phone and press **Approve match**: refused, because these
   are different variants.
6. **Listings**, *Harvest Gold Basmati Rice 1kg*: 145.00 to 134.00 in a week, two drops.
7. Log in as `demo@nexora.local`, open **Shopping lists**, create a list with Novatek X2 128 GB, Auralis Buds Pro, Basmati Rice 5 kg and
   Sunflower Oil. **Calculate comparison** recommends three stores for INR 27,819: cheaper than one store (28,180) and than the cheapest
   offer per item (28,286), because a coupon and free delivery apply. Every order shows its costs. (If the unclear listing was approved in
   step 4, the totals are lower.)

If the site cannot be shown, use the [screenshots](../README.md#screenshots). `node scripts/smoke-test.mjs` runs the same journey without a browser.

On the live site (`NEXORA_SHOWCASE=true`) there is a shorter way: **Try the demo** on the start page opens a filled shopping list with its
comparison. Its prices change daily, so the numbers above belong to a local start with the small demo data.
