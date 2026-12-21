-- SYNTHETIC DEMO DATA. One demo account per role (demo@nexora.local already exists from V100).
-- No password is stored here: they can log in only after NEXORA_DEMO_PASSWORD is set (DemoAccountInitializer).
INSERT INTO users (email, display_name) VALUES
    ('reviewer@nexora.local', 'Demo Reviewer'),
    ('admin@nexora.local', 'Demo Admin');

INSERT INTO user_roles (user_id, role)
SELECT u.id, r.role
FROM users u
JOIN (VALUES ('demo@nexora.local', 'USER'),
             ('reviewer@nexora.local', 'USER'), ('reviewer@nexora.local', 'REVIEWER'),
             ('admin@nexora.local', 'USER'), ('admin@nexora.local', 'ADMIN')) AS r (email, role) ON r.email = u.email
ON CONFLICT DO NOTHING;
