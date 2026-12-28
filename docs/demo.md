# Demonstration (about four minutes)

Start the application ([README](../README.md#run-it)) with the passwords of the [demo accounts](running.md#accounts) set. All steps use the page; nothing is
edited in the database. The numbers are those of a fresh database.

1. **Catalog**, as a guest. Open *Whole Wheat Atta, 5 kg*. One offer is out of stock, and old prices are marked aging or stale. The lowest price ignores the one out of stock.
   The 10 kg pack is a separate product. Press **History** on an offer.
2. Log in as `admin@nexora.local`, open **Import CSV**, source *Demo CSV Feed (synthetic)*, file `samples/demo-prices.csv`.
   11 rows are saved, 4 are rejected, each with its line and reason.
3. Import the same file again: 11 duplicates, 0 new listings, 0 new prices.
4. Log in as `reviewer@nexora.local`, open **Review queue**, choose *Annapoorna Mills Whole Wheat Atta Pouch*. The listing does not state its size, so the rules
   suggested the 5 kg pack with a score of 0.65 and stopped there.
5. Switch to **Pending** and choose *Annapoorna Mills Whole Wheat Atta 25kg*. Find the 10 kg pack and press **Approve match**: refused, because these
   are different sizes.
6. **Listings**, *Harvest Gold Basmati Rice 1kg*: 145.00 to 134.00 in a week, two drops.
7. Log in as `demo@nexora.local`, open **Shopping lists**, create a list with Whole Wheat Atta 10 kg, California Almonds, Basmati Rice 5 kg and
   Sunflower Oil. **Find the cheapest way** recommends three stores for ₹1,778: cheaper than one store (1,812) and than the cheapest
   offer per item (1,907), because a coupon and free delivery apply. Every order shows its costs. (If the unclear listing was approved in
   step 4, the totals are lower.)

If the site cannot be shown, use the [screenshots](screenshots/). `node scripts/smoke-test.mjs` runs the same journey without a browser.

On the live site (`NEXORA_SHOWCASE=true`) there is a shorter way: **Try the demo** on the start page opens a filled shopping list with its
comparison. Its prices change daily, so the numbers above belong to a local start with the small demo data.
