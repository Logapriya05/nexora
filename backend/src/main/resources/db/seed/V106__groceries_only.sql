-- NEXORA sells the idea of cheaper groceries, so electronics, kitchenware and sports goods leave the demo data (DECISIONS.md D58).
-- Nothing is deleted: products and offers become DISCONTINUED, and lists, follows, alerts and past prices stay stored.

-- ----------------------------------------------------------------- what leaves
WITH RECURSIVE gone AS (
    SELECT id FROM categories WHERE slug IN ('electronics', 'kitchen', 'sports')
    UNION
    SELECT c.id FROM categories c JOIN gone g ON c.parent_id = g.id
)
UPDATE canonical_products SET status = 'DISCONTINUED' WHERE category_id IN (SELECT id FROM gone);

UPDATE listings l SET availability = 'DISCONTINUED'
FROM canonical_products p
WHERE p.id = l.canonical_product_id AND p.status = 'DISCONTINUED';

-- Synthetic offers of these makers that still wait for a reviewer. Makers that also have a grocery product are left alone.
UPDATE listings l SET match_status = 'REJECTED', availability = 'DISCONTINUED'
FROM stores s JOIN sources src ON src.id = s.source_id
WHERE s.id = l.store_id AND src.source_type = 'MOCK' AND l.match_status IN ('PENDING', 'NEEDS_REVIEW')
  AND EXISTS (SELECT 1 FROM canonical_products p
              WHERE p.status = 'DISCONTINUED' AND starts_with(lower(l.title), lower(p.brand) || ' ')
                AND NOT EXISTS (SELECT 1 FROM canonical_products a WHERE a.status = 'ACTIVE' AND a.brand = p.brand));

-- ------------------------------------------------------ groceries for the small demo
-- SYNTHETIC DEMO DATA, as in V100. Left out where the full simulated catalog already runs: it has these products itself.
DO $$
BEGIN
    IF EXISTS (SELECT 1 FROM sources WHERE name = 'Simulated market feed') THEN
        RETURN;
    END IF;

    INSERT INTO categories (parent_id, name, slug)
    SELECT (SELECT id FROM categories WHERE slug = 'groceries'), v.name, v.slug
    FROM (VALUES (1, 'Fruits', 'fruits'), (2, 'Vegetables', 'vegetables'), (3, 'Dairy & bakery', 'dairy-bakery'),
                 (4, 'Snacks', 'snacks')) AS v (pos, name, slug)
    ORDER BY v.pos
    ON CONFLICT (slug) DO NOTHING;

    CREATE TEMP TABLE demo_product (pos INT, slug TEXT, brand TEXT, model TEXT, title TEXT, image TEXT, key TEXT, value TEXT) ON COMMIT DROP;
    INSERT INTO demo_product VALUES
        (1, 'staples',      'Annapoorna Mills', 'Whole Wheat Atta',   'annapoorna mills whole wheat atta 5kg',   'wheat',  'net_weight_g', '5000'),
        (2, 'staples',      'Annapoorna Mills', 'Whole Wheat Atta',   'annapoorna mills whole wheat atta 10kg',  'wheat',  'net_weight_g', '10000'),
        (3, 'snacks',       'Crunchway',        'California Almonds', 'crunchway california almonds 500g',       'nuts',   'net_weight_g', '500'),
        (4, 'vegetables',   'Farm Fresh',       'Tomato Hybrid',      'farm fresh tomato hybrid 1kg',            'tomato', 'net_weight_g', '1000'),
        (5, 'vegetables',   'Farm Fresh',       'Onion Nashik',       'farm fresh onion nashik 1kg',             'onion',  'net_weight_g', '1000'),
        (6, 'fruits',       'Farm Fresh',       'Banana Robusta',     'farm fresh banana robusta 12 pcs',        'banana', 'pack_count',   '12'),
        (7, 'dairy-bakery', 'Gokul Farms',      'Toned Milk',         'gokul farms toned milk 1l',               'milk',   'volume_ml',    '1000');

    INSERT INTO canonical_products (category_id, brand, model, normalized_title, image_key)
    SELECT c.id, d.brand, d.model, d.title, d.image
    FROM demo_product d JOIN categories c ON c.slug = d.slug
    WHERE NOT EXISTS (SELECT 1 FROM canonical_products p WHERE p.normalized_title = d.title)
    ORDER BY d.pos;

    INSERT INTO product_attributes (canonical_product_id, attribute_key, normalized_value)
    SELECT p.id, d.key, d.value FROM demo_product d JOIN canonical_products p ON p.normalized_title = d.title
    ON CONFLICT DO NOTHING;

    UPDATE canonical_products SET image_key = CASE WHEN model LIKE 'Basmati%' THEN 'rice' ELSE 'oil' END
    WHERE image_key IS NULL AND brand IN ('Harvest Gold', 'PureLeaf') AND id IN (6, 7, 8);

    -- before: price on 1 December, now: price on 15 December, as the two runs of V100. product 0: needs a reviewer.
    CREATE TEMP TABLE demo_offer (pos INT, product INT, store TEXT, external_id TEXT, title TEXT, before NUMERIC, now NUMERIC, stock TEXT) ON COMMIT DROP;
    INSERT INTO demo_offer VALUES
        (1,  1, 'DemoMart',         'DM-0101', 'Annapoorna Mills Whole Wheat Atta 5kg',     285, 265, 'IN_STOCK'),
        (2,  1, 'QuickCart Demo',   'QC-0102', 'ANNAPOORNA MILLS Whole Wheat Atta (5 kg)',  279, 272, 'IN_STOCK'),
        (3,  1, 'ValueBazaar Demo', 'VB-0103', 'Annapoorna Mills Whole Wheat Atta - 5 kg',  279, 259, 'OUT_OF_STOCK'),
        (4,  2, 'DemoMart',         'DM-0104', 'Annapoorna Mills Whole Wheat Atta 10kg',    525, 498, 'IN_STOCK'),
        (5,  2, 'QuickCart Demo',   'QC-0105', 'ANNAPOORNA MILLS Whole Wheat Atta (10 kg)', 520, 515, 'IN_STOCK'),
        (6,  3, 'DemoMart',         'DM-0106', 'Crunchway California Almonds 500g',         549, 519, 'IN_STOCK'),
        (7,  3, 'QuickCart Demo',   'QC-0107', 'CRUNCHWAY California Almonds (500 g)',      539, 539, 'IN_STOCK'),
        (8,  3, 'ValueBazaar Demo', 'VB-0108', 'Crunchway California Almonds - 500 g',      529, 509, 'IN_STOCK'),
        (9,  4, 'DemoMart',         'DM-0109', 'Farm Fresh Tomato Hybrid 1kg',               46,  40, 'IN_STOCK'),
        (10, 4, 'ValueBazaar Demo', 'VB-0110', 'Farm Fresh Tomato Hybrid - 1 kg',            44,  36, 'IN_STOCK'),
        (11, 5, 'DemoMart',         'DM-0111', 'Farm Fresh Onion Nashik 1kg',                42,  44, 'IN_STOCK'),
        (12, 5, 'QuickCart Demo',   'QC-0112', 'FARM FRESH Onion Nashik (1 kg)',             45,  41, 'IN_STOCK'),
        (13, 6, 'QuickCart Demo',   'QC-0113', 'FARM FRESH Banana Robusta (12 pcs)',         66,  64, 'IN_STOCK'),
        (14, 6, 'ValueBazaar Demo', 'VB-0114', 'Farm Fresh Banana Robusta - 12 pcs',         58,  60, 'IN_STOCK'),
        (15, 7, 'DemoMart',         'DM-0115', 'Gokul Farms Toned Milk 1l',                  58,  58, 'IN_STOCK'),
        (16, 7, 'QuickCart Demo',   'QC-0116', 'GOKUL FARMS Toned Milk (1 L)',               60,  59, 'IN_STOCK'),
        (17, 7, 'ValueBazaar Demo', 'VB-0117', 'Gokul Farms Toned Milk - 1 L',               57,  57, 'IN_STOCK'),
        (18, 0, 'ValueBazaar Demo', 'VB-0118', 'Annapoorna Mills Whole Wheat Atta',         270, 270, 'IN_STOCK');

    INSERT INTO source_products (source_id, external_product_id, raw_payload_reference, last_seen_at)
    SELECT 1, external_id, 'seed:V106/' || external_id, '2026-12-15T06:00:00Z' FROM demo_offer ORDER BY pos;

    INSERT INTO listings (source_product_id, store_id, canonical_product_id, match_status, title, url, availability, currency,
                          current_price, shipping_cost, last_observed_at)
    SELECT sp.id, s.id, p.id, CASE WHEN o.product = 0 THEN 'NEEDS_REVIEW' ELSE 'MATCHED' END, o.title,
           'https://example.invalid/' || lower(replace(s.name, ' ', '-')) || '/' || o.external_id, o.stock, 'INR', o.now, 0,
           '2026-12-15T06:00:00Z'
    FROM demo_offer o
    JOIN source_products sp ON sp.source_id = 1 AND sp.external_product_id = o.external_id
    JOIN stores s ON s.source_id = 1 AND s.name = o.store
    LEFT JOIN demo_product d ON d.pos = o.product
    LEFT JOIN canonical_products p ON p.normalized_title = d.title
    ORDER BY o.pos;

    INSERT INTO price_observations (listing_id, price, currency, observed_at, ingestion_job_id)
    SELECT l.id, t.price, 'INR', t.at, t.job
    FROM demo_offer o
    JOIN source_products sp ON sp.source_id = 1 AND sp.external_product_id = o.external_id
    JOIN listings l ON l.source_product_id = sp.id
    CROSS JOIN LATERAL (VALUES (o.before, TIMESTAMPTZ '2026-12-01T06:00:00Z', 1), (o.now, TIMESTAMPTZ '2026-12-15T06:00:00Z', 2)) AS t (price, at, job)
    ORDER BY o.pos, t.at;

    -- Coupons that a basket of groceries can reach; they started at INR 25,000 and 20,000.
    UPDATE store_coupons SET code = 'DEMO60', discount_value = 60, min_subtotal = 1000 WHERE store_id = 1 AND code = 'DEMO500';
    UPDATE store_coupons SET code = 'QC75', max_discount = 75, min_subtotal = 1500 WHERE store_id = 2 AND code = 'QC5';
END $$;
