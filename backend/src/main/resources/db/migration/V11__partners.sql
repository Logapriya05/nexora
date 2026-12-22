-- NEXORA: partners upload feeds into sources they own.
ALTER TABLE user_roles DROP CONSTRAINT ck_user_roles_role;
ALTER TABLE user_roles ADD CONSTRAINT ck_user_roles_role CHECK (role IN ('USER', 'PARTNER', 'REVIEWER', 'ADMIN'));

-- NULL: only administrators can import into this source.
ALTER TABLE sources ADD COLUMN owner_id BIGINT REFERENCES users (id) ON DELETE SET NULL;
CREATE INDEX ix_sources_owner ON sources (owner_id) WHERE owner_id IS NOT NULL;
