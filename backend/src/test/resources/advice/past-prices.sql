-- Prepares past mandi prices for PastMandiPricesTest. Plan and results: docs/advice-accuracy.md.
-- DuckDB, in a directory with the yearly Parquet files 2015 to 2025. Makes past-prices.csv: series, food, day, price.
copy (
  with prices as (
    select concat_ws('|', State, District, Market, Commodity) as place,
           concat_ws('|', Variety, Grade) as variety,
           replace(Commodity, ',', ' ') as food,
           Arrival_Date as day,
           median(Modal_Price) as price
    from '20*.parquet'
    where Commodity in ('Onion', 'Potato', 'Tomato', 'Brinjal', 'Cabbage', 'Cauliflower', 'Carrot', 'Bhindi (Ladies Finger)',
                        'Green Chilli', 'Ginger (Green)', 'Garlic', 'Banana', 'Apple', 'Lemon', 'Rice', 'Wheat',
                        'Arhar Dal (Tur Dal)', 'Green Gram Dal (Moong Dal)', 'Sugar', 'Mustard Oil')
      and Modal_Price >= 100 and Min_Price <= Modal_Price and Modal_Price <= Max_Price
    group by all
  ), days as (
    select place, variety, count(*) as n from prices group by all
  ), chosen as (
    select place, variety, row_number() over (order by place) as series
    from (select *, row_number() over (partition by place order by n desc, variety) as rank from days)
    where rank = 1
  )
  select series, food, day, price
  from prices join chosen using (place, variety)
  order by series, day
) to 'past-prices.csv' (header false);
