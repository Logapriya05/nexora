-- NEXORA: real daily wholesale prices of India's markets (mandis), published on data.gov.in (DECISIONS.md D34).
-- Kept apart from listings: a wholesale price of loose produce is not an offer of a shop.

-- What a price is about. The names are the source's own, spelling included.
CREATE TABLE mandi_series (
    id        BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    commodity VARCHAR(120) NOT NULL,
    state     VARCHAR(120) NOT NULL,
    district  VARCHAR(120) NOT NULL,
    market    VARCHAR(200) NOT NULL,
    variety   VARCHAR(120) NOT NULL,
    grade     VARCHAR(120) NOT NULL,
    CONSTRAINT uq_mandi_series UNIQUE (commodity, state, district, market, variety, grade)
);

-- One row per market, product and day, in rupees per quintal (100 kg) as published. Old days are deleted.
CREATE TABLE mandi_prices (
    price_date  DATE          NOT NULL,
    series_id   BIGINT        NOT NULL REFERENCES mandi_series (id),
    min_price   NUMERIC(12,2) NOT NULL,
    max_price   NUMERIC(12,2) NOT NULL,
    modal_price NUMERIC(12,2) NOT NULL,
    PRIMARY KEY (price_date, series_id),
    CONSTRAINT ck_mandi_prices_order CHECK (min_price > 0 AND min_price <= modal_price AND modal_price <= max_price)
);

-- The middle price of each day, kept after the single prices are deleted. state = '' is the whole country.
CREATE TABLE mandi_daily (
    commodity     VARCHAR(120)  NOT NULL,
    state         VARCHAR(120)  NOT NULL,
    price_date    DATE          NOT NULL,
    typical_price NUMERIC(12,2) NOT NULL,
    markets       INTEGER       NOT NULL,
    PRIMARY KEY (commodity, state, price_date)
);
CREATE INDEX ix_mandi_daily_date ON mandi_daily (price_date, state);

CREATE TABLE mandi_fetches (
    id          BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    status      VARCHAR(20)  NOT NULL CHECK (status IN ('RUNNING', 'COMPLETED', 'FAILED')),
    started_at  TIMESTAMPTZ  NOT NULL,
    finished_at TIMESTAMPTZ,
    received    INTEGER      NOT NULL DEFAULT 0,
    saved       INTEGER      NOT NULL DEFAULT 0,
    rejected    INTEGER      NOT NULL DEFAULT 0,
    message     VARCHAR(500)
);
CREATE INDEX ix_mandi_fetches_started ON mandi_fetches (started_at);
