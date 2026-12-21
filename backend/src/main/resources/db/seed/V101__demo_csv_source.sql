-- SYNTHETIC DEMO DATA. A second synthetic source that the sample CSV (samples/demo-prices.csv)
-- is imported into. Its type is MOCK, so every listing it produces is labelled synthetic.
INSERT INTO sources (id, name, source_type, status, terms_reference) VALUES
    (2, 'Demo CSV Feed (synthetic)', 'MOCK', 'ACTIVE',
     'Synthetic CSV authored for NEXORA demos; not real market data.');

SELECT setval(pg_get_serial_sequence('sources', 'id'), (SELECT max(id) FROM sources));
