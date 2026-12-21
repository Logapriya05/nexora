-- Plans quoted in README.md. Run after dataset.sql, before and after V8.
\echo Q1 products page
explain (analyze,buffers,costs off,timing off) select * from canonical_products order by brand,model,id offset 0 rows fetch first 10 rows only;
\echo Q2 products search
explain (analyze,buffers,costs off,timing off) select * from canonical_products where lower(normalized_title) like '%m1234%' escape '\' or lower(brand) like '%m1234%' escape '\' or lower(model) like '%m1234%' escape '\' order by brand,model,id offset 0 rows fetch first 10 rows only;
\echo Q3 listings by price
explain (analyze,buffers,costs off,timing off) select l.*, s.name, r.name from listings l join stores s on s.id=l.store_id join sources r on r.id=s.source_id order by l.current_price,l.id offset 0 rows fetch first 10 rows only;
\echo Q4 listings by title
explain (analyze,buffers,costs off,timing off) select l.*, s.name, r.name from listings l join stores s on s.id=l.store_id join sources r on r.id=s.source_id order by l.title,l.id offset 0 rows fetch first 10 rows only;
\echo Q5 listings title search
explain (analyze,buffers,costs off,timing off) select l.*, s.name, r.name from listings l join stores s on s.id=l.store_id join sources r on r.id=s.source_id where lower(l.title) like '%m1234%' escape '\' or lower(l.brand) like '%m1234%' escape '\' order by l.current_price,l.id offset 0 rows fetch first 10 rows only;
\echo Q6 price history
explain (analyze,buffers,costs off,timing off) select o.* from price_observations o join listings l on l.id=o.listing_id where l.id=5000 and o.observed_at between now()-interval '90 days' and now() order by o.observed_at;
