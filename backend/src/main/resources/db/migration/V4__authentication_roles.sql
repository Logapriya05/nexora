-- NEXORA Phase 2: password login and roles.

-- NULL password_hash means the account exists but cannot log in.
ALTER TABLE users ADD COLUMN password_hash VARCHAR(100);

-- The application stores emails in lower case; this stops two accounts differing only by case.
CREATE UNIQUE INDEX uq_users_email_lower ON users (lower(email));

CREATE TABLE user_roles (
    user_id BIGINT      NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    role    VARCHAR(20) NOT NULL,
    PRIMARY KEY (user_id, role),
    CONSTRAINT ck_user_roles_role CHECK (role IN ('USER', 'REVIEWER', 'ADMIN'))
);

-- Accounts created before roles existed keep access to their own lists, nothing more.
INSERT INTO user_roles (user_id, role) SELECT id, 'USER' FROM users;
