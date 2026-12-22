-- The three queries of the start page (HomeService), with their plans. Run after dataset.sql.
-- 7 days = nexora.pricing.stale-after, 30 days = AVERAGE_OVER, 7 observations = MIN_OBSERVATIONS, 8 rows = MAX_DROPS.
\echo H1 totals
explain (analyze,buffers,costs off) select (select count(*) from canonical_products where status = 'ACTIVE') as products,
       count(distinct store_id) as stores, max(last_observed_at) as updated,
       (select count(*) from price_observations) as points
from listings where match_status = 'MATCHED' and availability <> 'DISCONTINUED';
\echo H2 biggest price drops
explain (analyze,buffers,costs off) select p.id, p.brand, p.model, p.image_key, s.name as store, b.current_price, b.currency,
       round(h.average, 2) as average, round(100 * (h.average - b.current_price) / h.average, 1) as percent
from (select distinct on (canonical_product_id) id, canonical_product_id, store_id, current_price, currency
      from listings
      where match_status = 'MATCHED' and availability = 'IN_STOCK' and last_observed_at >= now() - interval '7 days'
      order by canonical_product_id, current_price, id) b
join lateral (select avg(o.price) as average, count(*) as observations
              from price_observations o where o.listing_id = b.id and o.observed_at >= now() - interval '30 days') h on true
join canonical_products p on p.id = b.canonical_product_id
join stores s on s.id = b.store_id
where h.observations >= 7 and b.current_price < h.average
order by (h.average - b.current_price) / h.average desc, p.id
limit 8;
\echo H3 categories
explain (analyze,buffers,costs off) select c.slug, c.name, count(*) as products, min(p.image_key) as image_key
from categories c join canonical_products p on p.category_id = c.id and p.status = 'ACTIVE'
group by c.id order by count(*) desc, c.name;
