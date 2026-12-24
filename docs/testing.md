# Testing

Measured on 2026-12-24 with `./mvnw verify` in the cloud container (Java 21, PostgreSQL 16, Redis and Kafka in Docker).

| Kind | Runs with | Tests | Result |
|---|---|---|---|
| Unit and web-layer tests | `mvnw test`, no Docker | 488 | all pass |
| Integration tests (`*IT`): the whole application on a real PostgreSQL | `mvnw verify`, needs Docker | 172 | all pass |

300 of the 660 are the same optimizer test with 300 random lists, compared with a brute-force search.

## Coverage
95 % of the lines and 84 % of the branches, both kinds of tests together (JaCoCo; report in `backend/target/site/jacoco` and in every CI run).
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
| `RedisCacheIT`, `KafkaImportIT` | old prices after an import, a job that runs twice or never, and pages that need Redis or Kafka. All other tests run without the two |
| `MetricsAccessIT` | metrics that strangers can read, or a metrics token that opens more than the metrics |
| `CsvWriterTest` | a seller's product name that runs as a formula in a spreadsheet |
| `PastMandiPricesTest` | nothing by default except its own counting; with past prices it measures the buying advice ([results](advice-accuracy.md)) |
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
`npm run lint` and `npm run build` (with type check) run in CI. There are no unit tests for the pages. CI starts the finished image and
`scripts/smoke-test.mjs` goes through the main journey over HTTP. Pages were checked by hand with axe-core and Playwright; the results are in [DAILY_LOG.md](../DAILY_LOG.md).
