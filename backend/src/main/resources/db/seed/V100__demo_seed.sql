-- SYNTHETIC DEMO DATA. Brands, stores, URLs and prices are invented for NEXORA demos.
-- They are not real market prices. Remove this location (see NEXORA_FLYWAY_LOCATIONS) to start empty.
-- Explicit ids keep the dataset deterministic; sequences are advanced at the end.

INSERT INTO users (id, email, display_name) VALUES
    (1, 'demo@nexora.local', 'Demo User');

INSERT INTO categories (id, parent_id, name, slug) VALUES
    (1, NULL, 'Electronics', 'electronics'),
    (2, 1,    'Smartphones', 'smartphones'),
    (3, 1,    'Headphones',  'headphones'),
    (4, NULL, 'Groceries',   'groceries'),
    (5, 4,    'Staples',     'staples');

INSERT INTO canonical_products (id, category_id, brand, model, normalized_title) VALUES
    (1, 2, 'Novatek',      'X2',               'novatek x2 128gb black'),
    (2, 2, 'Novatek',      'X2',               'novatek x2 256gb black'),
    (3, 2, 'Zentro',       'Z5 Lite',          'zentro z5 lite 128gb blue'),
    (4, 3, 'Auralis',      'Buds Pro',         'auralis buds pro white'),
    (5, 3, 'Auralis',      'Q30',              'auralis q30 over-ear black'),
    (6, 5, 'Harvest Gold', 'Basmati Rice 5kg', 'harvest gold basmati rice 5kg'),
    (7, 5, 'Harvest Gold', 'Basmati Rice 1kg', 'harvest gold basmati rice 1kg'),
    (8, 5, 'PureLeaf',     'Sunflower Oil 1L', 'pureleaf sunflower oil 1l');

INSERT INTO product_attributes (canonical_product_id, attribute_key, normalized_value) VALUES
    (1, 'storage_gb', '128'), (1, 'color', 'black'),
    (2, 'storage_gb', '256'), (2, 'color', 'black'),
    (3, 'storage_gb', '128'), (3, 'color', 'blue'),
    (4, 'color', 'white'),    (4, 'form_factor', 'in-ear'),
    (5, 'color', 'black'),    (5, 'form_factor', 'over-ear'),
    (6, 'net_weight_g', '5000'),
    (7, 'net_weight_g', '1000'),
    (8, 'volume_ml', '1000');

INSERT INTO sources (id, name, source_type, status, terms_reference) VALUES
    (1, 'Demo Seed (synthetic)', 'MOCK', 'ACTIVE', 'Synthetic data authored for NEXORA demos; not real market data.');

INSERT INTO stores (id, source_id, name, region) VALUES
    (1, 1, 'DemoMart',         'Chennai'),
    (2, 1, 'QuickCart Demo',   'Bengaluru'),
    (3, 1, 'ValueBazaar Demo', 'Mumbai');

-- Two historical seed "runs" so every listing has a small, reproducible price history.
INSERT INTO ingestion_jobs (id, source_id, status, started_at, completed_at, records_seen, records_succeeded, records_failed) VALUES
    (1, 1, 'COMPLETED', '2026-12-01T06:00:00Z', '2026-12-01T06:00:05Z', 18, 18, 0),
    (2, 1, 'COMPLETED', '2026-12-15T06:00:00Z', '2026-12-15T06:00:05Z', 18, 18, 0);

INSERT INTO source_products (id, source_id, external_product_id, raw_payload_reference, last_seen_at) VALUES
    (1, 1, 'DM-0001', 'seed:V100/DM-0001', '2026-12-15T06:00:00Z'),
    (2, 1, 'QC-0002', 'seed:V100/QC-0002', '2026-12-15T06:00:00Z'),
    (3, 1, 'VB-0003', 'seed:V100/VB-0003', '2026-12-15T06:00:00Z'),
    (4, 1, 'DM-0004', 'seed:V100/DM-0004', '2026-12-15T06:00:00Z'),
    (5, 1, 'QC-0005', 'seed:V100/QC-0005', '2026-12-15T06:00:00Z'),
    (6, 1, 'DM-0006', 'seed:V100/DM-0006', '2026-12-15T06:00:00Z'),
    (7, 1, 'VB-0007', 'seed:V100/VB-0007', '2026-12-15T06:00:00Z'),
    (8, 1, 'DM-0008', 'seed:V100/DM-0008', '2026-12-15T06:00:00Z'),
    (9, 1, 'QC-0009', 'seed:V100/QC-0009', '2026-12-15T06:00:00Z'),
    (10, 1, 'VB-0010', 'seed:V100/VB-0010', '2026-12-15T06:00:00Z'),
    (11, 1, 'QC-0011', 'seed:V100/QC-0011', '2026-12-15T06:00:00Z'),
    (12, 1, 'DM-0012', 'seed:V100/DM-0012', '2026-12-15T06:00:00Z'),
    (13, 1, 'QC-0013', 'seed:V100/QC-0013', '2026-12-15T06:00:00Z'),
    (14, 1, 'VB-0014', 'seed:V100/VB-0014', '2026-12-15T06:00:00Z'),
    (15, 1, 'DM-0015', 'seed:V100/DM-0015', '2026-12-15T06:00:00Z'),
    (16, 1, 'QC-0016', 'seed:V100/QC-0016', '2026-12-15T06:00:00Z'),
    (17, 1, 'VB-0017', 'seed:V100/VB-0017', '2026-12-15T06:00:00Z'),
    (18, 1, 'VB-0018', 'seed:V100/VB-0018', '2026-12-15T06:00:00Z');

INSERT INTO listings (id, source_product_id, store_id, canonical_product_id, match_status, title, url, availability, currency, current_price, shipping_cost, last_observed_at) VALUES
    (1, 1, 1, 1, 'MATCHED', 'Novatek X2 Smartphone 128GB Black', 'https://example.invalid/demomart/DM-0001', 'IN_STOCK', 'INR', 22999.00, 0.00, '2026-12-15T06:00:00Z'),
    (2, 2, 2, 1, 'MATCHED', 'NOVATEK X2 (Black, 128 GB)', 'https://example.invalid/quickcart-demo/QC-0002', 'IN_STOCK', 'INR', 23499.00, 49.00, '2026-12-15T06:00:00Z'),
    (3, 3, 3, 1, 'MATCHED', 'Novatek X2 128 GB - Black', 'https://example.invalid/valuebazaar-demo/VB-0003', 'OUT_OF_STOCK', 'INR', 22799.00, 0.00, '2026-12-15T06:00:00Z'),
    (4, 4, 1, 2, 'MATCHED', 'Novatek X2 Smartphone 256GB Black', 'https://example.invalid/demomart/DM-0004', 'IN_STOCK', 'INR', 27499.00, 0.00, '2026-12-15T06:00:00Z'),
    (5, 5, 2, 2, 'MATCHED', 'NOVATEK X2 (Black, 256 GB)', 'https://example.invalid/quickcart-demo/QC-0005', 'IN_STOCK', 'INR', 27999.00, 49.00, '2026-12-15T06:00:00Z'),
    (6, 6, 1, 3, 'MATCHED', 'Zentro Z5 Lite 128GB Blue', 'https://example.invalid/demomart/DM-0006', 'IN_STOCK', 'INR', 15499.00, 0.00, '2026-12-15T06:00:00Z'),
    (7, 7, 3, 3, 'MATCHED', 'Zentro Z5 Lite (Blue, 128GB)', 'https://example.invalid/valuebazaar-demo/VB-0007', 'IN_STOCK', 'INR', 15299.00, 99.00, '2026-12-15T06:00:00Z'),
    (8, 8, 1, 4, 'MATCHED', 'Auralis Buds Pro True Wireless Earbuds White', 'https://example.invalid/demomart/DM-0008', 'IN_STOCK', 'INR', 4499.00, 0.00, '2026-12-15T06:00:00Z'),
    (9, 9, 2, 4, 'MATCHED', 'AURALIS Buds Pro (White)', 'https://example.invalid/quickcart-demo/QC-0009', 'IN_STOCK', 'INR', 4799.00, 0.00, '2026-12-15T06:00:00Z'),
    (10, 10, 3, 4, 'MATCHED', 'Auralis Buds Pro TWS - White', 'https://example.invalid/valuebazaar-demo/VB-0010', 'IN_STOCK', 'INR', 4399.00, 79.00, '2026-12-15T06:00:00Z'),
    (11, 11, 2, 5, 'MATCHED', 'Auralis Q30 Over-Ear Headphones Black', 'https://example.invalid/quickcart-demo/QC-0011', 'IN_STOCK', 'INR', 7499.00, 0.00, '2026-12-15T06:00:00Z'),
    (12, 12, 1, 6, 'MATCHED', 'Harvest Gold Basmati Rice 5 kg', 'https://example.invalid/demomart/DM-0012', 'IN_STOCK', 'INR', 629.00, 40.00, '2026-12-15T06:00:00Z'),
    (13, 13, 2, 6, 'MATCHED', 'HARVEST GOLD Basmati Rice, 5kg Bag', 'https://example.invalid/quickcart-demo/QC-0013', 'IN_STOCK', 'INR', 639.00, 0.00, '2026-12-15T06:00:00Z'),
    (14, 14, 3, 6, 'MATCHED', 'Harvest Gold Basmati 5000 g', 'https://example.invalid/valuebazaar-demo/VB-0014', 'IN_STOCK', 'INR', 645.00, 30.00, '2026-12-15T06:00:00Z'),
    (15, 15, 1, 7, 'MATCHED', 'Harvest Gold Basmati Rice 1 kg', 'https://example.invalid/demomart/DM-0015', 'IN_STOCK', 'INR', 139.00, 40.00, '2026-12-15T06:00:00Z'),
    (16, 16, 2, 8, 'MATCHED', 'PureLeaf Sunflower Oil 1 L', 'https://example.invalid/quickcart-demo/QC-0016', 'IN_STOCK', 'INR', 179.00, 0.00, '2026-12-15T06:00:00Z'),
    (17, 17, 3, 8, 'MATCHED', 'PureLeaf Refined Sunflower Oil 1000 ml', 'https://example.invalid/valuebazaar-demo/VB-0017', 'IN_STOCK', 'INR', 182.00, 30.00, '2026-12-15T06:00:00Z'),
    (18, 18, 3, NULL, 'NEEDS_REVIEW', 'Novatek X2 Smartphone Black', 'https://example.invalid/valuebazaar-demo/VB-0018', 'IN_STOCK', 'INR', 23999.00, 0.00, '2026-12-15T06:00:00Z');

INSERT INTO price_observations (listing_id, price, currency, observed_at, ingestion_job_id) VALUES
    (1, 24999.00, 'INR', '2026-12-01T06:00:00Z', 1),
    (1, 22999.00, 'INR', '2026-12-15T06:00:00Z', 2),
    (2, 23999.00, 'INR', '2026-12-01T06:00:00Z', 1),
    (2, 23499.00, 'INR', '2026-12-15T06:00:00Z', 2),
    (3, 24499.00, 'INR', '2026-12-01T06:00:00Z', 1),
    (3, 22799.00, 'INR', '2026-12-15T06:00:00Z', 2),
    (4, 28999.00, 'INR', '2026-12-01T06:00:00Z', 1),
    (4, 27499.00, 'INR', '2026-12-15T06:00:00Z', 2),
    (5, 28499.00, 'INR', '2026-12-01T06:00:00Z', 1),
    (5, 27999.00, 'INR', '2026-12-15T06:00:00Z', 2),
    (6, 15999.00, 'INR', '2026-12-01T06:00:00Z', 1),
    (6, 15499.00, 'INR', '2026-12-15T06:00:00Z', 2),
    (7, 15799.00, 'INR', '2026-12-01T06:00:00Z', 1),
    (7, 15299.00, 'INR', '2026-12-15T06:00:00Z', 2),
    (8, 4999.00, 'INR', '2026-12-01T06:00:00Z', 1),
    (8, 4499.00, 'INR', '2026-12-15T06:00:00Z', 2),
    (9, 4799.00, 'INR', '2026-12-01T06:00:00Z', 1),
    (9, 4799.00, 'INR', '2026-12-15T06:00:00Z', 2),
    (10, 4599.00, 'INR', '2026-12-01T06:00:00Z', 1),
    (10, 4399.00, 'INR', '2026-12-15T06:00:00Z', 2),
    (11, 7999.00, 'INR', '2026-12-01T06:00:00Z', 1),
    (11, 7499.00, 'INR', '2026-12-15T06:00:00Z', 2),
    (12, 649.00, 'INR', '2026-12-01T06:00:00Z', 1),
    (12, 629.00, 'INR', '2026-12-15T06:00:00Z', 2),
    (13, 659.00, 'INR', '2026-12-01T06:00:00Z', 1),
    (13, 639.00, 'INR', '2026-12-15T06:00:00Z', 2),
    (14, 635.00, 'INR', '2026-12-01T06:00:00Z', 1),
    (14, 645.00, 'INR', '2026-12-15T06:00:00Z', 2),
    (15, 149.00, 'INR', '2026-12-01T06:00:00Z', 1),
    (15, 139.00, 'INR', '2026-12-15T06:00:00Z', 2),
    (16, 189.00, 'INR', '2026-12-01T06:00:00Z', 1),
    (16, 179.00, 'INR', '2026-12-15T06:00:00Z', 2),
    (17, 185.00, 'INR', '2026-12-01T06:00:00Z', 1),
    (17, 182.00, 'INR', '2026-12-15T06:00:00Z', 2),
    (18, 23999.00, 'INR', '2026-12-01T06:00:00Z', 1),
    (18, 23999.00, 'INR', '2026-12-15T06:00:00Z', 2);

SELECT setval(pg_get_serial_sequence('users', 'id'),              (SELECT max(id) FROM users));
SELECT setval(pg_get_serial_sequence('categories', 'id'),         (SELECT max(id) FROM categories));
SELECT setval(pg_get_serial_sequence('canonical_products', 'id'), (SELECT max(id) FROM canonical_products));
SELECT setval(pg_get_serial_sequence('sources', 'id'),            (SELECT max(id) FROM sources));
SELECT setval(pg_get_serial_sequence('stores', 'id'),             (SELECT max(id) FROM stores));
SELECT setval(pg_get_serial_sequence('ingestion_jobs', 'id'),     (SELECT max(id) FROM ingestion_jobs));
SELECT setval(pg_get_serial_sequence('source_products', 'id'),    (SELECT max(id) FROM source_products));
SELECT setval(pg_get_serial_sequence('listings', 'id'),           (SELECT max(id) FROM listings));
