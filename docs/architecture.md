# Architecture (Day 1)

## Components

```text
React + TS (Vite, :5173)
      |  /api/* proxied in dev
      v
Spring Boot modular monolith (:8080)
  catalog   -> api (CatalogController, DTOs) -> service (CatalogService) -> domain (entities, repositories)
  pricing   -> domain: Listing, ListingRepository (offer summaries)
  source    -> domain: Source, Store, SourceProduct
  common    -> PageResponse, Problem Details exception handler
      |
      v
PostgreSQL 16 (schema by Flyway)
```

Planned modules: `ingestion` and `matching` (Day 2), `lists` and `optimization` (Day 3).

## Data model

```text
categories (self-referencing parent_id)
   └── canonical_products ── product_attributes   (identity: brand, model, storage, colour, pack size...)
             ▲ (nullable until matched)
sources ── stores ── listings ── price_observations ── ingestion_jobs
   └── source_products ─┘ (1:1, unique (source_id, external_product_id) = idempotency key)

users ── shopping_lists ── shopping_list_items ── canonical_products
     └── optimization_runs ── optimization_results ── (stores, listings)
```

Key rules enforced by the database:
- `UNIQUE (source_id, external_product_id)`: the same source record cannot become two products.
- `UNIQUE (listing_id, observed_at)`: the same observation cannot be stored twice; also the index for history queries.
- `CHECK (match_status <> 'MATCHED' OR canonical_product_id IS NOT NULL)`.
- `CHECK` on money columns `>= 0`, quantities `> 0`, and enumerated status values.

## Request flow: `GET /api/v1/products?category=electronics`
1. `CatalogController` binds and validates params (`size` 1–50, `page` >= 0). Invalid input → 400 Problem Details.
2. `CatalogService` (read-only transaction) expands the category to itself plus descendants,
   builds a `Specification` from the filters present, and loads one page sorted by brand, model, id.
3. One grouped query on `listings` returns in-stock offer count and lowest price for the page's product ids.
4. Entities are mapped to DTOs inside the transaction (`open-in-view` is off) and wrapped in `PageResponse`.
