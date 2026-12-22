-- SYNTHETIC DEMO DATA. A seller whose API is served by this application (MockSellerController).
-- Its type is MOCK, so every listing it produces is labelled synthetic.
INSERT INTO sources (name, source_type, status, terms_reference, fetcher) VALUES
    ('Mock Seller API (synthetic)', 'MOCK', 'ACTIVE',
     'Synthetic API authored for NEXORA demos; not real market data.', 'mock-seller')
ON CONFLICT (name) DO NOTHING;
