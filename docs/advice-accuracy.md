# Does "buy now or wait" save money?

Measured on 2026-12-24 with real past prices, not with the simulated shops: 15 million decisions on 20 foods in Indian wholesale markets, 2016 to 2025.
The plan below was written and committed before any result was seen.

**In short: not proven.** On paper, a shopper who followed `WAIT` paid 2.97 rupees less per 100 rupees. But that depends on buying on the very day the price turns. Acting
one market day later, the same shopper paid 1.90 rupees **more**. So most of the gain seems to come from prices that jump for one day, and such a jump may exist only in the report.
Do not say that NEXORA saves money.

| After following `WAIT` | Same day (the plan's main number) | One market day later |
|---|---|---|
| Times counted | 5,378,196 | 5,373,337 |
| Paid less / the same / more | 58.3 % / 12.9 % / 28.8 % | 40.7 % / 19.6 % / 39.7 % |
| **Saved per 100 rupees** | **2.97** | **-1.90** |
| Over all decisions, not only `WAIT` | 1.06 | -0.68 |
| Years with a saving, of 10 | 10 (0.73 to 4.54) | 0 (-3.99 to -1.08) |
| Without removing typing errors | 3.64 | -2.30 |
| Same kilos each time instead of the same rupees (added after seeing the results) | 4.82 | 0.61 |

**About the last row:** an average of percentages counts a rise from 10 to 20 as -100 and a fall from 20 to 10 as +50, so it makes jumpy prices look worse. Counted in
kilos the late shopper comes out 0.61 ahead instead of 1.90 behind. Either way the late result is small and has no sure direction.

## How often was it cheaper within 14 days?
A price at least 3 % lower followed:

| Advice | Simulated shops | Real markets |
|---|---|---|
| `WAIT` | 95.8 % | 65.1 % |
| `USUAL_PRICE` | 70.3 % | 38.6 % |
| `BUY_NOW` | 38.9 % | 59.2 % |

- On real prices `BUY_NOW` is followed by a lower price almost as often as `WAIT`. **It says that today is cheaper than usual, not that the price will stop falling.** Products with
  jumpy prices get both verdicts often, products with calm prices mostly `USUAL_PRICE`.
- A lower price on some day is not a saving: the shopper does not know which day it will be.
- Whoever waited until the last day with a price within 14 days anyway lost 6.73 per 100 rupees after `BUY_NOW`, 3.01 after `USUAL_PRICE` and 0.92 after `WAIT`. The order is as it should be. The
  size is exaggerated by the averaging described above.

## By food
| Food | `WAIT` given | Paid less | Paid more | Saved per 100 rupees | Acting one market day later |
|---|---|---|---|---|---|
| Brinjal | 550,645 | 66.5 % | 22.9 % | 7.24 | 0.97 |
| Bhindi (Ladies Finger) | 369,983 | 65.2 % | 23.6 % | 7.04 | 0.45 |
| Carrot | 195,412 | 61.9 % | 25.5 % | 5.22 | -1.68 |
| Cauliflower | 361,523 | 61.6 % | 26.7 % | 5.12 | -1.88 |
| Banana | 191,370 | 63.2 % | 19.9 % | 4.91 | 0.36 |
| Cabbage | 320,142 | 59.6 % | 26.3 % | 4.38 | -2.75 |
| Green Chilli | 520,738 | 60.7 % | 29.4 % | 3.89 | -1.47 |
| Ginger (Green) | 189,705 | 56.5 % | 27.8 % | 3.56 | -0.65 |
| Rice | 69,706 | 50.1 % | 19.7 % | 2.92 | 0.01 |
| Wheat | 290,089 | 68.0 % | 21.1 % | 2.88 | 0.05 |
| Apple | 213,663 | 45.6 % | 41.9 % | 2.79 | -1.62 |
| Potato | 594,478 | 51.8 % | 31.0 % | 2.49 | -1.55 |
| Green Gram Dal (Moong Dal) | 7,607 | 48.5 % | 25.9 % | 2.35 | -0.14 |
| Sugar | 4,437 | 43.0 % | 25.9 % | 0.68 | -0.02 |
| Garlic | 157,651 | 50.3 % | 36.8 % | 0.59 | -3.65 |
| Lemon | 156,946 | 52.7 % | 34.5 % | 0.53 | -3.59 |
| Onion | 578,561 | 54.0 % | 32.2 % | 0.49 | -2.78 |
| Arhar Dal (Tur Dal) | 26,980 | 39.6 % | 43.2 % | 0.44 | -0.54 |
| Mustard Oil | 14,378 | 35.1 % | 46.3 % | -0.16 | -0.55 |
| Tomato | 564,182 | 55.9 % | 34.4 % | -3.81 | -7.45 |

Tomato is the clearest failure: when tomatoes are dear, they often become dearer.

## By year
| Year | `WAIT` given | Paid less | Paid more | Saved per 100 rupees | Acting one market day later |
|---|---|---|---|---|---|
| 2016 | 335,161 | 61.8 % | 23.6 % | 4.54 | -1.33 |
| 2017 | 411,052 | 60.9 % | 25.4 % | 3.02 | -2.65 |
| 2018 | 469,492 | 61.2 % | 25.8 % | 4.14 | -1.32 |
| 2019 | 617,996 | 57.2 % | 29.9 % | 2.95 | -1.88 |
| 2020 | 473,233 | 56.5 % | 31.9 % | 2.07 | -2.24 |
| 2021 | 555,150 | 56.8 % | 31.1 % | 2.64 | -1.82 |
| 2022 | 596,315 | 60.1 % | 28.2 % | 3.99 | -1.08 |
| 2023 | 654,657 | 55.5 % | 32.8 % | 0.73 | -3.99 |
| 2024 | 728,467 | 57.5 % | 29.4 % | 2.86 | -1.35 |
| 2025 | 536,673 | 58.4 % | 26.2 % | 3.80 | -1.12 |

## What this does not show
- **Shops.** These are wholesale prices of loose food. Online shops change prices for other reasons, such as sales. No past shop prices with clear terms were found.
- **That a price could be had.** The modal price is what a market reported. Quality and amount can differ from day to day, which looks like a price change.
- **Needs.** Waiting up to 14 days for vegetables is often not possible.
- **Independent cases.** Neighbouring days and markets move together, so 5 million is not 5 million separate proofs. The ten years are a fairer measure of how steady the result is.
- 155,595 decisions had no later price within 14 days and are not counted (both ways of acting together). 67,935 prices were left out as typing errors.
- The prices come from a copy of the government's data, which was not compared with the original row by row.

## Repeat it
1. Download the files `mandi_daily_2015.parquet` to `mandi_daily_2025.parquet` (0.5 GB) and save them as `2015.parquet` and so on: [copy on Hugging Face](https://huggingface.co/datasets/DHIVAKARNAIDUSUNKARI/mandi-india-daily-prices-2001-2026),
   revision `62ad5b49bc00c60b6303ddf3d74ea0718addb59b`. Source: AGMARKNET, Ministry of Agriculture and Farmers Welfare,
   [Variety-wise Daily Market Prices](https://www.data.gov.in/resource/variety-wise-daily-market-prices-data-commodity), Government Open Data License - India; compiled by Manas Khandelwal.
2. In that directory, run [past-prices.sql](../backend/src/test/resources/advice/past-prices.sql) with DuckDB.
3. In `backend`: `./mvnw test -Dtest=PastMandiPricesTest -Dnexora.past-prices=<path of past-prices.csv>`. After about a minute the numbers are in `target/past-prices.txt`.
   `-Dnexora.keep-typing-errors=true` keeps the typing errors.

The prices are not in the repository because of their size, so normal test runs only check the counting.

## The plan, written before any result was seen (2026-12-24)
**Prices:** daily wholesale prices of Indian mandis (AGMARKNET), 2015 to 2025, Government Open Data License - India. 2015 only serves as the past of early 2016; decisions
are counted from 2016 to 2025.

**Products:** 20 foods a household buys: onion, potato, tomato, brinjal, cabbage, cauliflower, carrot, ladies finger, green chilli, ginger, garlic, banana, apple, lemon, rice, wheat,
arhar dal, moong dal, sugar, mustard oil. One market and one food is one "shop with a product"; if it reports several varieties, the one with the most days counts. Price: the modal price.

**Rule:** the real `BuyingAdvice`, unchanged: 60 days before, at least 14 days with prices, 3 % either way.

**The shopper:** wants to buy on a day with a price and spends the same amount each time.
- Without NEXORA: buys that day.
- With NEXORA: buys that day unless the advice is `WAIT`. Then looks again on every day with a price and buys as soon as the advice is no longer `WAIT`, at the latest on the last
  day with a price within 14 days. No knowledge of the future is used.
- For comparison: always waits until the last day with a price within 14 days, whatever the advice.

A day without a later price within 14 days is not counted, for any verdict.

**Main number:** the average rupees saved per 100 rupees by following `WAIT`, and how often that shopper paid less, the same or more.
**Also:** the same over all decisions; per year and per food; how often a price at least 3 % lower followed within 14 days, as in the simulated check; what waiting would have
cost after `BUY_NOW`.

**Wrong entries:** a row counts only if lowest <= modal <= highest and modal is at least 100 rupees per quintal. A price more than twice or less than half the median of the three prices
before and the three after it is taken for a typing error and left out, because a wrong high price would look like a saving. The result without this step is reported too.

**One-day noise:** a price that is by chance high today is likely lower tomorrow. As a check, the shopper also acts on the advice of the *previous* day with a price.

**If the result is bad, it is reported as it is.** The rule is not changed on these prices and then praised on the same ones.
