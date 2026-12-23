"""Draws the sample of the blind test as planned in docs/matching-accuracy.md.

usage: python3 -I select.py branded_food.csv food.csv off.tsv output-directory [rest]
rest: all groups behind the sample instead of the sample
off.tsv: zcat en.openfoodfacts.org.products.csv.gz | cut -f1,3,8,11,14,19
         (code, creator, last_modified_by, product_name, quantity, brands)
"""
import csv
import hashlib
import re
import sys

USDA_ACCOUNTS = {"usda-ndb-import", "org-database-usda", "org-usda-test"}
WANTED = 2000


def barcode(raw):
    digits = raw.strip().lstrip("0")
    return digits if digits.isdigit() and 8 <= len(digits) <= 13 else None


def group(code):
    return code.zfill(13)[:7]


def clean(text):
    return re.sub(r"\s+", " ", text).strip()


def main(branded, food, off, out, part="sample"):
    newest = {}
    with open(branded, encoding="utf-8", newline="") as f:
        for r in csv.DictReader(f):
            code = barcode(r["gtin_upc"])
            if code and (code not in newest or int(r["fdc_id"]) > newest[code][0]):
                newest[code] = (int(r["fdc_id"]), clean(r["brand_name"]) or clean(r["brand_owner"]), clean(r["package_weight"]))

    catalog = {}
    with open(off, encoding="utf-8", errors="replace") as f:
        next(f)
        for line in f:
            code, creator, changed_by, name, quantity, brands = line.rstrip("\n").split("\t")
            code = barcode(code)
            brand, name = clean(brands.split(",")[0]), clean(name)
            if not code or not brand or not name or creator in USDA_ACCOUNTS or changed_by in USDA_ACCOUNTS:
                continue
            model = name[len(brand):].strip(" -,") if name.lower().startswith(brand.lower() + " ") else name
            if model:
                catalog[code] = (brand, model, clean(f"{brand} {model} {quantity}"))

    listings_of, products_of = {}, {}
    for code in newest:
        listings_of.setdefault(group(code), []).append(code)
    for code in catalog:
        products_of.setdefault(group(code), []).append(code)

    listings, products, matched = [], [], 0
    for g in sorted(listings_of, key=lambda g: hashlib.sha256(g.encode()).hexdigest()):
        if matched >= WANTED:
            if part == "sample":
                break
            listings, products, matched, part = [], [], -len(newest), "sample of the rest"
        listings += listings_of[g]
        products += products_of.get(g, [])
        matched += sum(code in catalog for code in listings_of[g])

    matched = sum(code in catalog for code in listings)
    descriptions = {}
    ids = {str(newest[code][0]): code for code in listings}
    with open(food, encoding="utf-8", newline="") as f:
        for r in csv.DictReader(f):
            if r["fdc_id"] in ids:
                descriptions[ids[r["fdc_id"]]] = clean(r["description"])

    with open(out + "/catalog.csv", "w", encoding="utf-8", newline="") as f:
        w = csv.writer(f, lineterminator="\n")
        w.writerow(["id", "brand", "model", "title"])
        w.writerows([code, *catalog[code]] for code in sorted(products, key=int))
    with open(out + "/listings.csv", "w", encoding="utf-8", newline="") as f:
        w = csv.writer(f, lineterminator="\n")
        w.writerow(["id", "brand", "title"])
        for code in sorted(listings, key=int):
            _, brand, weight = newest[code]
            w.writerow([code, brand, clean(f"{brand} {descriptions[code]} {weight}")])
    print(len(newest), "USDA barcodes,", len(catalog), "catalog products,", len(newest.keys() & catalog.keys()), "in both")
    print(part + ":", len(listings), "listings,", len(products), "products,", matched, "listings with their product")


if __name__ == "__main__":
    main(*sys.argv[1:])
