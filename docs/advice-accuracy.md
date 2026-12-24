# Does "buy now or wait" save money?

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
