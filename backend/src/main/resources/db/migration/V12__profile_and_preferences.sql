-- NEXORA: saved shopping preferences, and a password change that ends the account's other sessions.
ALTER TABLE users ADD COLUMN credentials_version INT NOT NULL DEFAULT 0;

-- No row: the application defaults apply.
CREATE TABLE user_preferences (
    user_id       BIGINT PRIMARY KEY REFERENCES users (id) ON DELETE CASCADE,
    max_stores    INT     NOT NULL,
    exclude_stale BOOLEAN NOT NULL,
    CONSTRAINT ck_user_preferences_max_stores CHECK (max_stores BETWEEN 1 AND 5)
);
