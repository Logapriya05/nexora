# Data model

Drawn from the Flyway migrations in `backend/src/main/resources/db/migration`. Only keys and the columns that explain a table are shown.
Money is `NUMERIC(12,2)`, times are `TIMESTAMPTZ`.

## Products, prices and imports

```mermaid
erDiagram
  categories ||--o{ categories : "parent of"
  categories ||--o{ canonical_products : contains
  canonical_products ||--o{ product_attributes : "identified by"
  canonical_products ||--o{ product_barcodes : "known by"
  canonical_products |o--o{ listings : "offered as, once matched"
  sources ||--o{ stores : has
  sources ||--o{ source_products : reports
  sources ||--o{ ingestion_jobs : "is imported by"
  source_products ||--|| listings : becomes
  stores ||--o{ listings : sells
  listings ||--o{ price_observations : "history"
  ingestion_jobs |o--o{ price_observations : wrote
  ingestion_jobs ||--o{ ingestion_errors : rejected
  ingestion_jobs ||--o| ingestion_payloads : "file, for a retry"
  ingestion_jobs |o--o| ingestion_jobs : "retry of"
  listings ||--o{ match_decisions : "decided by"
  canonical_products |o--o{ match_decisions : "about"

  categories { bigint id PK
    bigint parent_id FK
    varchar slug UK }
  canonical_products { bigint id PK
    bigint category_id FK
    varchar brand
    varchar model
    varchar status }
  product_attributes { bigint canonical_product_id FK
    varchar attribute_key "net_weight_g, volume_ml, pack_count, ..."
    varchar normalized_value }
  product_barcodes { varchar barcode PK "14 digits"
    bigint canonical_product_id FK }
  sources { bigint id PK
    varchar name UK
    varchar status
    varchar fetcher "set when read over the network"
    bigint owner_id FK "partner" }
  stores { bigint id PK
    bigint source_id FK
    varchar name }
  source_products { bigint id PK
    bigint source_id FK
    varchar external_product_id "unique per source" }
  listings { bigint id PK
    bigint source_product_id FK
    bigint store_id FK
    bigint canonical_product_id FK "empty until matched"
    numeric current_price
    varchar match_status
    varchar barcode "if the source sends one"
    jsonb identity_attributes }
  price_observations { bigint id PK
    bigint listing_id FK
    timestamptz observed_at "unique per listing"
    numeric price }
  ingestion_jobs { bigint id PK
    bigint source_id FK
    varchar status "PENDING to COMPLETED, FAILED or CANCELLED"
    bigint retry_of_job_id FK }
  ingestion_errors { bigint job_id FK
    int row_number
    varchar error_code }
  ingestion_payloads { bigint job_id PK
    bytea content }
  match_decisions { bigint id PK
    bigint listing_id FK
    bigint canonical_product_id FK
    varchar decision
    varchar rule_version
    bigint reviewer_id FK }
```

## People, lists, comparisons and alerts

```mermaid
erDiagram
  users ||--o{ user_roles : has
  users ||--o| user_preferences : saved
  users ||--o{ audit_events : did
  users ||--o{ shopping_lists : owns
  users ||--o{ product_follows : follows
  canonical_products ||--o{ product_follows : ""
  shopping_lists ||--o{ shopping_list_items : contains
  canonical_products ||--o{ shopping_list_items : ""
  shopping_lists ||--o{ optimization_runs : "compared in"
  optimization_runs ||--o{ optimization_results : recommends
  listings ||--o{ optimization_results : ""
  stores ||--o| store_cost_rules : charges
  stores ||--o{ store_coupons : offers
  store_coupons ||--o{ store_coupon_products : "limited to"
  canonical_products ||--o{ store_coupon_products : ""
  users ||--o{ price_alerts : sets
  canonical_products ||--o{ price_alerts : ""
  price_alerts ||--o{ alert_deliveries : notified
  price_observations ||--o{ alert_deliveries : "caused by"
  canonical_products ||--o{ alert_failures : "check failed for"

  users { bigint id PK
    varchar email UK
    varchar password_hash "BCrypt"
    timestamptz guest_until }
  user_roles { bigint user_id FK
    varchar role }
  user_preferences { bigint user_id PK
    int max_stores }
  audit_events { bigint id PK
    bigint actor_id FK
    varchar action
    jsonb metadata }
  shopping_lists { bigint id PK
    bigint user_id FK }
  shopping_list_items { bigint list_id FK
    bigint canonical_product_id FK
    int quantity }
  product_follows { bigint user_id FK
    bigint canonical_product_id FK }
  optimization_runs { bigint id PK
    bigint list_id FK
    varchar recommended_plan
    jsonb result_json "the whole explained answer" }
  optimization_results { bigint run_id FK
    bigint store_id FK
    bigint listing_id FK }
  store_cost_rules { bigint store_id PK
    numeric delivery_fee
    numeric free_delivery_threshold }
  store_coupons { bigint id PK
    bigint store_id FK
    varchar code "unique per store"
    varchar discount_type }
  store_coupon_products { bigint coupon_id FK
    bigint canonical_product_id FK }
  price_alerts { bigint id PK
    bigint user_id FK
    bigint canonical_product_id FK
    varchar condition_type
    boolean triggered }
  alert_deliveries { bigint alert_id FK
    bigint observation_id FK "unique per alert" }
  alert_failures { bigint id PK
    bigint canonical_product_id FK
    varchar reason
    varchar status "PENDING, RESOLVED, GAVE_UP"
    int attempts }
```

## Mandi prices

Real wholesale prices, on purpose not connected to the catalog (DECISIONS.md D34).

```mermaid
erDiagram
  mandi_series ||--o{ mandi_prices : "price per day"
  mandi_series { bigint id PK
    varchar commodity
    varchar state
    varchar district
    varchar market
    varchar variety
    varchar grade }
  mandi_prices { date price_date PK
    bigint series_id PK
    numeric min_price
    numeric modal_price
    numeric max_price }
  mandi_daily { varchar commodity PK
    varchar state PK "empty for all of India"
    date price_date PK
    numeric typical_price "median, kept for good" }
  mandi_fetches { bigint id PK
    varchar status
    int received
    int saved
    int rejected }
```

## Rules the database enforces itself

- `UNIQUE (source_id, external_product_id)`: the same source record cannot become two products.
- `UNIQUE (listing_id, observed_at)`: the same observation cannot be stored twice; also the index for history queries.
- `UNIQUE (alert_id, observation_id)`: one price observation notifies an alert at most once.
- `CHECK (match_status <> 'MATCHED' OR canonical_product_id IS NOT NULL)`.
- A partial unique index allows one waiting or running fetch per source, and one open alert failure per product.
- `CHECK` on money columns `>= 0`, quantities `> 0`, and every status value.
