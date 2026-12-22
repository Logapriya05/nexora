-- NEXORA: products a user follows. The key makes following twice a no-op.
CREATE TABLE product_follows (
    user_id              BIGINT      NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    canonical_product_id BIGINT      NOT NULL REFERENCES canonical_products (id) ON DELETE CASCADE,
    created_at           TIMESTAMPTZ NOT NULL,
    PRIMARY KEY (user_id, canonical_product_id)
);

-- Attribute filters on the catalog: "products whose color is black".
CREATE INDEX ix_product_attributes_value ON product_attributes (attribute_key, normalized_value, canonical_product_id);
