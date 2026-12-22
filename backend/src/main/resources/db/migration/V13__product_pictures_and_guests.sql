-- NEXORA: product pictures, and accounts that try the demo and disappear again.

-- Name of a picture that ships with the frontend; NULL: a general picture is shown.
ALTER TABLE canonical_products ADD COLUMN image_key VARCHAR(40);

-- NULL: a normal account. Otherwise a guest of the demo, deleted after this time.
ALTER TABLE users ADD COLUMN guest_until TIMESTAMPTZ;
CREATE INDEX ix_users_guest_until ON users (guest_until) WHERE guest_until IS NOT NULL;
