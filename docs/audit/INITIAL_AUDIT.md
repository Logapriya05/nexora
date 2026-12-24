# NEXORA: initial audit (Phase 0)

24 December 2026, commit `c5f9f22` on `main`. Nothing in the repository, on the live site or in its database was changed. All tests that load, break or attack something ran on throwaway databases in a cloud container. The full list of 857 items is in `IMPLEMENTATION_STATUS_MATRIX.md`.

The text below describes the project as it was on that day. Repaired since:

| Defect | State |
|---|---|
| DEF-1, DEF-3 | Repaired, DECISIONS.md D60 |
| DEF-2, DEF-6 | Repaired, DECISIONS.md D61 |
| DEF-4, DEF-5 | Repaired, DECISIONS.md D62 |
| DEF-7, DEF-8 | Repaired |
| Browser tests (section 8) | Added, DECISIONS.md D63 |

## 1. The short answer

**The engineering is mostly sound, but the main feature fails on long lists.** With 10 or more items the best-mix search is usually skipped. The page can then say "No feasible plan" although a good plan exists. That is the first thing to fix, because the optimizer is what NEXORA is about.

| Worth fixing before interviews | Why |
|---|---|
| 1. Long shopping lists (DEF-1, with DEF-3) | An interviewer who types a monthly list sees a wrong answer |
| 2. Two imports at once can leave the old price (DEF-2) | A classic interview question, and the present answer is wrong |
| 3. What happens when the database goes away (DEF-4, DEF-5) | Requests hang for 30 seconds, and an import can stay "running" |
| 4. Browser tests of the main journey | None exist |
| 5. Small faults (DEF-6, DEF-7, DEF-8) | Cheap to fix |

**Not worth more work now:** search speed, Redis, roles, security design, frontend look, more documents.

## 2. Defects

Severity follows your definitions.

| ID | Severity | Defect | How to see it | Cause | Proposed fix | How to verify |
|---|---|---|---|---|---|---|
| DEF-1 | High | Long list: false "No feasible plan", or a dearer plan than necessary | 12 products from the live catalog, 3 stores, live limit | `ShoppingOptimizer.multiStore` skips the search above the limit; `summarize` does not say so if the other plans fail | Exact search that drops hopeless branches early; keep a limit; honest message if it is ever reached | Reference check up to 12 items, lists up to 25 |
| DEF-2 | High, but hard to reach today | Two imports of the same listings at the same time: the older price can stay as the current one | 6 rounds of 100 listings: 15 to 40 wrong each time | `ListingImportWriter` reads the listing, decides, then writes, without a lock | Lock the listing's row while it is updated | Test with two imports of different times |
| DEF-3 | Medium, cannot occur with today's data | One-store plan misses a better coupon | Section 4 | `singleStore` takes the cheapest listing of each item | Use the new exact search with one store | Reference check for the one-store plan |
| DEF-4 | Medium | After a database outage an import stays RUNNING; retry and cancel answer 409 until the application restarts | Stop the database during an import | `IngestionWorker.run` cannot save the failure either, and gives up | Recover such jobs while running, not only at the start | Outage test |
| DEF-5 | Medium | Without the database every page waits 30 s, then answers 500 | Stop the database, open the catalog | Default waiting time of the connection pool; no own answer for this case | Wait a few seconds, then answer 503 "try again" | Outage test |
| DEF-6 | Low | Adding the same product twice at the same moment answers 500; the limit of 25 items can be passed (29 in the test) | 8 requests at once | `ShoppingListService.addItem` checks, then writes | Lock the list row | Test with parallel requests |
| DEF-7 | Low | Four unusual inputs answer 500 instead of 400: page 2,000,000,000, a price of 1e999999, an invisible NUL character in a list name or a mandi product. Quantity 1.5 is saved as 1 | Send them to the API | Missing checks | Check them | API tests |
| DEF-8 | Low | `LoadTest.java` stops with 409, because product 1 left with the electronics; `data-sources.md` says 8 stores, the site has 6; the README says the page tells when the search is skipped (see DEF-1); the page's error text names `NEXORA_API_URL` | Run or read them | Not updated | Update them | Run the load test |

DEF-2 cannot happen through the import page: it puts files in a queue that one worker empties. It can happen with direct API imports, or with a second copy of the application.

### DEF-1 in numbers

Random lists from the live site's sample catalog (105 products), at most 3 stores, compared with the true best plan. 100 lists per row.

| Items | Limit on the live site (300,000): search ran | Told "No feasible plan" although one exists | Got a dearer plan |
|---|---|---|---|
| 9 or fewer | 100 | 0 | 0 |
| 10 | 82 | 3 | 15 |
| 12 | 7 | 63 | 29 |

The dearer plans cost about 7 % more on average, 16 % at worst. With the default limit of 50,000 the trouble starts at 9 items.

I also tried the better method outside the project. It agreed with NEXORA on all 689 lists that NEXORA could finish, and it stayed exact up to 25 items, the longest list NEXORA allows: 45 ms in the middle, 549 ms at worst, for 60 lists. It was tried with one offer per product and store, as in today's catalog.

## 3. What the optimizer gets right

I wrote a second calculation that shares no code with NEXORA and compared 15,000 random lists; 12,879 of them could be bought. Prices, shipping, delivery, thresholds, minimum orders, coupons and store limits were all random.

**Result: no difference.** Whenever the search runs, the plan is the cheapest, and every bill adds up to the paisa. The existing 300-list test is valid, but it uses NEXORA's own calculator for both sides; this one did not.

## 4. Part 9.3: is the one-store coupon gap a defect?

**Yes, it is a defect, but a dormant one.** Example: Shop A sells the same rice for ₹290 and ₹310, and oil for ₹200, with ₹100 off from ₹500. NEXORA takes the ₹290 rice, reaches only ₹490 and misses the coupon. The ₹310 rice gives ₹510 minus ₹100, so ₹410.

- In random tests it hit 168 of 12,503 lists (1.3 %), by about ₹21 on average.
- The final recommendation is still right whenever the best-mix search runs, because that search also tries one store. The amount shown for "one store", and so the saving, can be wrong.
- Today no store in the catalog has two listings of one product, so no visitor can see it.
- The repair for DEF-1 removes it with little extra work. I would not fix it separately.

## 5. Inventory

| | |
|---|---|
| Versions | Java 21, Spring Boot 4.2.1, Flyway 12.11, PostgreSQL 16, React 19.3, TypeScript 7.1 |
| Backend | 205 Java files in 18 modules, 70 documented API operations |
| Database | 32 tables, 44 foreign keys, 21 migrations and 7 seed files |
| Frontend | 29 component files, 18 views |
| Tests | 473 unit and 164 integration tests, all passed; 95.0 % of lines, 85.6 % of branches |
| CI | backend, frontend, image: green for this commit |
| Hosting | Render and Neon, one instance |

**Architecture:** one Spring Boot application with one PostgreSQL database. Prices come in as files or from an API, wait in a job table, are checked, matched and stored row by row. The optimizer and the matcher are plain Java without Spring, so they can be tested alone. A test forbids circles between modules. Redis is optional and off on the live site.

## 6. What is confirmed

**From running it:** import with row errors, repeated import, retry after a crash, matching and review, price history, search, lists, optimizer, alerts, roles, account export and deletion, Redis with its failure cases, backup and restore, government prices (17,280 rows today).

**Security:** all 70 operations were called as guest, user, reviewer and partner: no gap. Ten requests with someone else's ids all got 404. The limit of 120 searches a minute held against 200 at once.

**Only from documents or the CI, not repeated here:** the Docker image (this container cannot reach the Alpine servers; the CI built and tested it), Grafana, the matching test on unseen groceries, the speed with Redis.

**Written but not verified:** 64 items in the matrix, mostly code style that I sampled instead of reading all 205 files, and two application copies sharing one job queue.

## 7. Speed

4 cores, 15 GB, everything on one machine; database limited to 256 MB, application to 384 MB; 20,000 products, 100,000 listings, 1,000,000 prices; limits off; one run of 11 seconds each.

| Users at once | Requests per second | p50 | p95 | p99 | Failures |
|---|---|---|---|---|---|
| 1 | 88 | 9 ms | 27 ms | 36 ms | 0 |
| 10 | 424 | 20 ms | 48 ms | 66 ms | 0 |
| 50 | 494 | 93 ms | 216 ms | 275 ms | 0 |
| 100 | 567 | 166 ms | 372 ms | 462 ms | 0 |

About 500 requests per second is the ceiling here; more users only wait longer. This is no statement about a real server.

| Optimizer over HTTP, 20 runs each | Combinations | Median | p95 |
|---|---|---|---|
| 1 item | 4 | 31 ms | 37 ms |
| 5 items | 568 | 44 ms | 60 ms |
| 7 items | 4,744 | 91 ms | 126 ms |
| 9 items | 75,664 | 667 ms | 697 ms |
| 10 and 12 items | skipped | 24 and 18 ms | 33 and 22 ms |

Imports: 113 new rows per second, 224 with a new price, 646 repeated. Slowest pages: products by price 151 ms and the last pages of all listings 157 ms. Both are acceptable at this size.

## 8. Missing or incomplete

- **Browser tests:** none in the repository. I went through the main journey by hand with a browser script: 18 pages on desktop and phone, no script errors, nothing too wide, no accessibility violation found.
- A figure for how often the search is skipped.
- A failure drill for the database, and a short troubleshooting page.
- The interview guide (54 questions). It belongs in the lessons, not in front of them.
- One backup copy of the live database. Only you can make it.

## 9. Limits that are fine for this project

Sample shop prices, clearly labelled. Weak matching on groceries (74.6 % of automatic links right, 0.4 % linked), openly documented. One instance, logins lost at a restart. No email alerts. Substring search. Free hosting that sleeps.

**Deferred or blocked:** the Indian product test needs a list checked by a person; real shop prices need a shop's permission.

## 10. If it had to grow

| Size | What changes |
|---|---|
| 10,000 to 100,000 listings | Nothing; measured above |
| 1,000,000 listings | Sorting by price and deep pages need another method (stored lowest price, "next page after this item") |
| 10,000,000 prices | The unique index still finds one listing's history. Measure first; split the table by month only if deleting old prices becomes slow |
| 100,000 price updates a day | About 7 to 15 minutes of work at the measured speed; one worker is enough. More workers need DEF-2 fixed first |
| Longer lists | DEF-1 |

These are estimates, except the first row and the import speed.

## 11. Plan

Each step is one pull request that you approve. No new features, no new technology, no database migration expected. The browser tests need one development library, Playwright.

| Step | Content | Phase of your checklist |
|---|---|---|
| 1 | DEF-1 and DEF-3: exact search for long lists, honest message, reference check in the build | 1 |
| 2 | DEF-2 and DEF-6: locks, with tests for parallel imports and list changes | 1 |
| 3 | DEF-4 and DEF-5: database outage, with a test and a drill | 2 |
| 4 | DEF-7 and DEF-8: bad input, load test, wrong sentences | 1, 3 and 5 |
| 5 | Browser tests of the main journey in the CI | 4 |
| 6 | Interview guide, written along with your lessons | 6 |

The wrong-price check (₹45 against a usual ₹500) stays yours. The audit documents go to `docs/audit/` with the first pull request; I would merge the nine files you listed into three, because several would repeat each other.
