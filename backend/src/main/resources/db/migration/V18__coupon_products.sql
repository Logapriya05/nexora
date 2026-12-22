-- The products a coupon is limited to. No rows: the coupon counts for the whole order, as before.
CREATE TABLE store_coupon_products (
    coupon_id            BIGINT NOT NULL REFERENCES store_coupons (id) ON DELETE CASCADE,
    canonical_product_id BIGINT NOT NULL REFERENCES canonical_products (id) ON DELETE CASCADE,
    PRIMARY KEY (coupon_id, canonical_product_id)
);
CREATE INDEX ix_store_coupon_products_product ON store_coupon_products (canonical_product_id);
