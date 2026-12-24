-- One maker, several spellings: "LG Electronics Inc." and "LG", "Tom Tom" and "TomTom" get the same key.
-- The same rule in Java is ProductNormalizer.brandKey; BrandKeyIT compares the two.
CREATE FUNCTION nexora_brand_key(brand text) RETURNS text
    LANGUAGE sql IMMUTABLE PARALLEL SAFE STRICT
    RETURN replace(
        regexp_replace(
            btrim(regexp_replace(lower(normalize(brand, NFKC)), '[^[:alnum:]]+', ' ', 'g')),
            '( (inc|incorporated|corp|corporation|co|company|ltd|limited|llc|llp|plc|gmbh|pvt|private|electronics|electronic|systems|technologies|technology|industries))+$',
            ''),
        ' ', '');

CREATE INDEX ix_canonical_products_brand_key ON canonical_products (nexora_brand_key(brand));
