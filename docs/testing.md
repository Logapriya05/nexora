# Testing

Measured on 2026-12-24 with `./mvnw verify` in the cloud container (Java 21, PostgreSQL 16 and Redis in Docker).

| Kind | Runs with | Tests | Result |
|---|---|---|---|
| Unit and web-layer tests | `mvnw test`, no Docker | 496 | all pass |
| Integration tests (`*IT`): the whole application on a real PostgreSQL | `mvnw verify`, needs Docker | 177 | all pass |
| Browser tests: the main journey in Chromium | `npm run e2e` in `frontend`, needs a running NEXORA | 12 | all pass |

320 of the 496 unit tests are the optimizer with random lists: 300 small ones compared with a brute-force search, and 20 with 25 items.

## Coverage
95 % of the lines and 84 % of the branches (measured before Kafka and "buy now or wait" were removed), both kinds of tests together (JaCoCo; report in `backend/target/site/jacoco` and in every CI run).
There is no minimum that fails the build: the number shows where to look, and a test written only to raise it proves nothing.

| Module | Lines | Branches |
|---|---|---|
| `alerts` | 95 % | 86 % |
| `audit` | 100 % | 100 % |
| `catalog` | 98 % | 87 % |
| `common` | 99 % | 77 % |
| `follows` | 100 % | 100 % |
| `identity` | 98 % | 83 % |
| `ingestion` | 93 % | 81 % |
| `lists` | 91 % | 77 % |
| `mandi` | 90 % | 72 % |
| `matching` | 98 % | 86 % |
| `mockseller` | 97 % | 62 % |
| `normalization` | 99 % | 88 % |
| `optimization` | 94 % | 92 % |
| `pricing` | 83 % | 60 % |
| `showcase` | 98 % | 95 % |
| `source` | 91 % | 81 % |

`pricing` is the lowest: not every combination of the listing search filters is tested.

## What the less usual tests are for
| Test | Guards against |
|---|---|
| `ArchitectureTest` | circles between modules, transactions in controllers |
| `QueryCountIT` | a page that needs more queries when it has more rows |
| `OpenApiIT` | API documentation that says something else about logging in than the application does |
| `RedisCacheIT` | old prices after an import, and pages that need Redis. All other tests run without it |
| `MetricsAccessIT` | metrics that strangers can read, or a metrics token that opens more than the metrics |
| `CsvWriterTest` | a seller's product name that runs as a formula in a spreadsheet |
| `MatchingAccuracyTest` | a rule change that links real product names wrongly or less often ([results](matching-accuracy.md)) |
| `FileRetentionIT` | stored import files that stay forever, or vanish while a retry is still possible |
| `PageFilesIT` | pages without a content security policy, and answers of the API kept by a browser |
| `MigrationIT` | migrations that need the demo data or cannot run on a database with old data |
| `ShoppingOptimizerTest.multiStoreEqualsBruteForceOnRandomSmallCases` | a plan that is not the cheapest |

What happens when something breaks is tested too: [failure-drills.md](failure-drills.md).

## Known vulnerabilities
The workflow [dependencies.yml](../.github/workflows/dependencies.yml) compares every Java library that ships with the application, and the npm packages, with public
lists of known vulnerabilities: when a library changes, and every Monday. High and critical ones make it fail, without exceptions (DECISIONS.md D42).
A second job builds the image and does the same for its Alpine packages; there every finding counts, because these lists name only problems that a newer package fixes.

## Frontend
`npm run lint` and `npm run build` (with type check) run in CI. There are no unit tests for the pages. CI starts the finished image;
`scripts/smoke-test.mjs` goes through the main journey over HTTP, and [journey.spec.ts](../frontend/e2e/journey.spec.ts) does it in a real browser (Playwright): start page, catalog, a shopping list
from the first item to the result, a failed comparison, a wrong password, the menu of a shopper and of an administrator, an import with refused rows, and five pages at phone width.

To run the browser tests, start NEXORA with the demo data (never use the live site: they create lists and import a file), then in `frontend`:

```bash
npx playwright install chromium    # once, about 150 MB
NEXORA_URL=http://localhost:8080 NEXORA_DEMO_PASSWORD=<demo password> NEXORA_ADMIN_PASSWORD=<admin password> npm run e2e
```

Accessibility was checked by hand with axe-core; the results are in [DAILY_LOG.md](../DAILY_LOG.md).
