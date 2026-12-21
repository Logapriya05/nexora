-- SYNTHETIC DEMO DATA. Order-level cost rules and coupons for the three Day 1 demo stores,
-- chosen so the baseline, single-store and multi-store plans give different answers.
-- Stores created later by CSV imports have no rules on record; the optimizer says so in its explanation.
INSERT INTO store_cost_rules (store_id, currency, delivery_fee, free_delivery_threshold, order_fee, min_order_value) VALUES
    (1, 'INR', 99.00, 999.00, 0.00, NULL),     -- DemoMart: free delivery from 999
    (2, 'INR', 49.00, 499.00, 15.00, 199.00),  -- QuickCart Demo: platform fee 15, minimum order 199
    (3, 'INR', 79.00, NULL,    0.00, 500.00);  -- ValueBazaar Demo: always charges delivery, minimum order 500

INSERT INTO store_coupons (store_id, code, discount_type, discount_value, max_discount, min_subtotal, currency, valid_from, valid_to, active) VALUES
    (1, 'DEMO500',  'FLAT',    500.00, NULL,    25000.00, 'INR', '2026-12-01T00:00:00Z', '2027-06-30T23:59:59Z', TRUE),
    (2, 'QC5',      'PERCENT',   5.00, 1000.00, 20000.00, 'INR', '2026-12-01T00:00:00Z', '2027-06-30T23:59:59Z', TRUE),
    (3, 'VB300OLD', 'FLAT',    300.00, NULL,     1000.00, 'INR', '2026-11-01T00:00:00Z', '2026-12-01T00:00:00Z', TRUE);
