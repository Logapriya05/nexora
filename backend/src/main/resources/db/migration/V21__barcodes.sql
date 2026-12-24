-- GTINs with 14 digits, shorter ones filled with zeros in front (com.nexora.normalization.Barcode).
ALTER TABLE listings
    ADD COLUMN barcode VARCHAR(14),
    ADD CONSTRAINT ck_listings_barcode CHECK (barcode ~ '^[0-9]{14}$');
CREATE INDEX ix_listings_barcode ON listings (barcode) WHERE barcode IS NOT NULL;

-- A product can have several barcodes (a new package gets a new one). A barcode belongs to one product: the primary key
-- also decides between two reviewers who link the same barcode to different products at the same moment.
CREATE TABLE product_barcodes (
    barcode              VARCHAR(14) PRIMARY KEY,
    canonical_product_id BIGINT      NOT NULL REFERENCES canonical_products (id) ON DELETE CASCADE,
    created_at           TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT ck_product_barcodes_barcode CHECK (barcode ~ '^[0-9]{14}$')
);
CREATE INDEX ix_product_barcodes_product ON product_barcodes (canonical_product_id);
