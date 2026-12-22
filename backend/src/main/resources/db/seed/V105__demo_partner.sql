-- SYNTHETIC DEMO DATA. A partner account and the source it may upload to. As in V103, the account cannot log in
-- until NEXORA_DEMO_PASSWORD is set. The source type is MOCK, so its listings are labelled synthetic.
INSERT INTO users (email, display_name) VALUES ('partner@nexora.local', 'Demo Partner') ON CONFLICT (email) DO NOTHING;

INSERT INTO user_roles (user_id, role)
SELECT u.id, r.role FROM users u CROSS JOIN (VALUES ('USER'), ('PARTNER')) AS r (role)
WHERE u.email = 'partner@nexora.local'
ON CONFLICT DO NOTHING;

INSERT INTO sources (name, source_type, status, terms_reference, owner_id)
SELECT 'Demo Partner Feed (synthetic)', 'MOCK', 'ACTIVE', 'Synthetic feed authored for NEXORA demos; not real market data.', id
FROM users WHERE email = 'partner@nexora.local'
ON CONFLICT (name) DO NOTHING;
