-- Synthetic volume data for the measurements in README.md. Run it on a throwaway database only.
-- 20,000 products (400 brands), 100,000 listings, 1,000,000 price observations. Same numbers on every run.
\set ON_ERROR_STOP on
BEGIN;
SELECT setseed(0.42);

INSERT INTO sources (name, source_type) VALUES ('Perf source', 'MOCK');
INSERT INTO stores (source_id, name, region)
SELECT s.id, 'Perf store ' || n, 'Chennai' FROM sources s, generate_series(1, 50) n WHERE s.name = 'Perf source';

CREATE TEMP TABLE leaf ON COMMIT DROP AS
SELECT id, row_number() OVER (ORDER BY id) - 1 AS n FROM categories;

INSERT INTO canonical_products (category_id, brand, model, normalized_title)
SELECT l.id, b.brand, 'M' || p.n, lower(b.brand) || ' m' || p.n || ' 128gb ' || b.color
FROM generate_series(1, 20000) p(n)
CROSS JOIN LATERAL (SELECT 'Brand' || lpad((p.n % 400)::text, 3, '0') AS brand,
                           (ARRAY['black', 'white', 'blue', 'green'])[1 + p.n % 4] AS color) b
JOIN leaf l ON l.n = p.n % (SELECT count(*) FROM leaf);

INSERT INTO product_attributes (canonical_product_id, attribute_key, normalized_value)
SELECT id, k.key, k.value FROM canonical_products,
LATERAL (VALUES ('storage_gb', '128'), ('color', split_part(normalized_title, ' ', 4))) k(key, value)
WHERE brand LIKE 'Brand%';

INSERT INTO source_products (source_id, external_product_id, last_seen_at)
SELECT s.id, 'PERF-' || n, now() FROM sources s, generate_series(1, 100000) n WHERE s.name = 'Perf source';

-- 90% matched, 5% waiting for review, 5% pending. Ages: 0 to 20 days, so all freshness classes occur.
INSERT INTO listings (source_product_id, store_id, canonical_product_id, match_status, title, brand, model,
                      availability, currency, current_price, shipping_cost, last_observed_at)
SELECT sp.id, st.first_id + n.n % 50, CASE WHEN n.n % 20 >= 2 THEN p.id END,
       CASE n.n % 20 WHEN 0 THEN 'NEEDS_REVIEW' WHEN 1 THEN 'PENDING' ELSE 'MATCHED' END,
       p.brand || ' ' || p.model || ' 128GB offer ' || n.n, p.brand, p.model,
       CASE WHEN random() < 0.85 THEN 'IN_STOCK' ELSE 'OUT_OF_STOCK' END, 'INR',
       round((500 + random() * 50000)::numeric, 2), 0, now() - random() * interval '20 days'
FROM generate_series(1, 100000) n(n)
JOIN source_products sp ON sp.external_product_id = 'PERF-' || n.n
JOIN canonical_products p ON p.model = 'M' || (1 + n.n % 20000) AND p.brand LIKE 'Brand%'
CROSS JOIN (SELECT min(st.id) AS first_id FROM stores st JOIN sources s ON s.id = st.source_id WHERE s.name = 'Perf source') st;

INSERT INTO price_observations (listing_id, price, currency, observed_at)
SELECT l.id, round(l.current_price * (1 + d.d * 0.01), 2), 'INR', l.last_observed_at - d.d * interval '1 day'
FROM listings l JOIN stores st ON st.id = l.store_id JOIN sources s ON s.id = st.source_id
CROSS JOIN generate_series(0, 9) d(d) WHERE s.name = 'Perf source';
COMMIT;
VACUUM ANALYZE;
