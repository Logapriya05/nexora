# NEXORA

![NEXORA logo](frontend/src/assets/logo.png)

[![CI](https://github.com/Logapriya05/nexora/actions/workflows/ci.yml/badge.svg?branch=main)](https://github.com/Logapriya05/nexora/actions/workflows/ci.yml)

**Give NEXORA a grocery list. It adds up the whole bill at every store and tells you the cheapest way to buy it, and why.**

Try it: **<https://nexora-h4aa.onrender.com>**, then **Try the demo** (no sign-up). It runs on free hosting, so the first visit after a pause takes one to three minutes.

![Start page: a list, the total at each store, the cheapest way and why](docs/screenshots/home.png)

> **The stores, brands and shop prices are sample data**, made up for this project. One side page, **Government prices**, is real: official wholesale prices from data.gov.in, read every evening.

## Why this is not simply "take the lowest price"

A list with atta, almonds, rice and oil, in the small demo catalog:

| Way to buy | Total |
|---|---|
| The lowest price for each item | ₹2,018 |
| Everything from the cheapest single store | ₹1,812 |
| **What NEXORA recommends: two stores** | **₹1,790** |

Buying each item where it is cheapest costs the most here, because every store adds its own delivery and fees. Buying the atta and the almonds together
earns free delivery and a coupon.

## How it works: four steps

1. **Collect.** Prices arrive as CSV files or from a seller API. Every row is checked, bad rows are explained, and sending the same file again adds nothing twice.
2. **Match.** Stores write the same product differently. Rules link their offers by brand, name and size. 5 kg is never mixed with 10 kg, and unclear cases go to a person.
3. **Remember.** Every price is kept with its time and source. Old prices are marked, not hidden.
4. **Decide.** The optimizer compares one store, several stores and the lowest price per item, with delivery, fees and coupons, and explains the answer.

People can also follow products and set price alerts.

## Built with

Java 21, Spring Boot 4.2, PostgreSQL 16 with Flyway, React 19 with TypeScript. Tests run on a real PostgreSQL (Testcontainers) in GitHub Actions.
Redis is an optional cache for one slow query, which was measured first; the live site runs without it.

It is one application with one database, split into modules that may not depend on each other in circles:

```mermaid
flowchart LR
  browser["Browser<br/>React + TypeScript"]
  csv["CSV file<br/>uploaded by an admin"]

  subgraph app["Spring Boot application (one process)"]
    security["identity<br/>session login, roles, CSRF"]
    subgraph write["Price pipeline"]
      ingestion["ingestion<br/>validate, deduplicate, retry"]
      matching["matching<br/>rules + review queue"]
      alerts["alerts<br/>one notification per drop"]
    end
    subgraph read["Shopping"]
      catalog["catalog + pricing<br/>search, offers, history"]
      optimization["lists + optimization<br/>cheapest explained plan"]
    end
    mandi["mandi<br/>government prices, a side page"]
    audit["audit"]
  end

  db[("PostgreSQL 16<br/>Flyway schema")]

  gov["data.gov.in<br/>official API"]

  csv --> browser
  gov -->|"every evening"| mandi
  security --> mandi
  mandi --> db
  browser -->|"/api/v1, session cookie"| security
  security --> ingestion
  security --> catalog
  security --> optimization
  ingestion --> matching
  ingestion --> alerts
  matching --> alerts
  matching --> audit
  write -->|"one transaction per row"| db
  read --> db
```

More: [architecture](docs/architecture.md), [tables](docs/data-model.md), [API](docs/api-reference.md), [why each choice was made](DECISIONS.md).

## How the decision is made

`cost of one store order = items + shipping + delivery (unless the order is large enough) + order fee - best coupon`

- **Lowest price per item:** simple, but blind to delivery and coupons.
- **One store:** every store that has the whole list, as one order.
- **Best mix:** the cheapest way to spread the items over at most 3 stores (the user can choose 1 to 5). The search leaves out a half-finished plan as soon as even its best
  possible ending would cost more than a plan it already has. That keeps it exact and fast: a list of 25 items, the longest allowed, takes a few milliseconds. A limit of 50,000 steps
  stops it on an extreme list, and the page then says that a cheaper split may exist.

The cheapest one is recommended. A test compares the search with a brute-force solution on 300 random lists. Money is calculated with `BigDecimal`, never with `double`.

## Run it

Needs only Docker Desktop.

```powershell
copy .env.example .env          # set NEXORA_DB_PASSWORD, and NEXORA_DEMO_PASSWORD (8+ characters) for the demo accounts
docker compose --profile app up -d --build --wait
```

Open http://localhost:8080. For the full sample catalog of the live site, set `NEXORA_SHOWCASE=true` in `.env` first.
Development setup, accounts, tests and dashboards: [docs/running.md](docs/running.md).

## What it cannot do

It has no live prices of real shops: they need the shops' permission. Everything else that is missing is listed in [known limitations](docs/known-limitations.md).

## More

- [Demonstration in four minutes](docs/demo.md)
- [How often the matching is right on real product names](docs/matching-accuracy.md)
- [Tests](docs/testing.md), [speed](docs/performance/README.md) and [what happens when something breaks](docs/failure-drills.md)
- [Where the data comes from](docs/data-sources.md), [scope](docs/scope.md) and [check against the build specification](docs/spec-check.md)
- [Hosting](docs/deployment.md) and [backup](docs/backup.md)
- [Work log](DAILY_LOG.md)
- Screenshots: [list comparison](docs/screenshots/optimization.png), [product](docs/screenshots/product.png), [catalog](docs/screenshots/catalog.png), [government prices](docs/screenshots/mandi.png),
  [review queue](docs/screenshots/review.png), [import](docs/screenshots/import-rerun.png), [users and roles](docs/screenshots/users.png)
