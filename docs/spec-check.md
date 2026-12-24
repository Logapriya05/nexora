# Check against the build spec

Checked on 2026-12-22. Test names are classes in `backend/src/test`.

## Required evidence (section 11)

| Requirement | Where to see it |
|---|---|
| Two permitted sources, synthetic data identified | CSV import, partner feeds and a seller API read over HTTP. All three are synthetic; every listing says so in the API and the page |
| Importing again creates no duplicates | `IngestionApiIT.importIsPartialOnBadRowsAndIdempotentOnRerun`, `concurrentImportsOfTheSameFileNeverDuplicate` |
| Different variants are not merged | `ProductMatcherTest.differentStorageIsNeverMergedEvenWithIdenticalName` |
| Uncertain matches enter review | `ProductMatcherTest.missingIdentityAttributeGoesToReviewNotAutoMatch`, Review queue tab |
| Price history is timestamped and reproducible | `price_observations`; `IngestionApiIT.priceHistoryReportsChangeWithDecimals` |
| Cost with shipping, discounts and eligibility | `EffectiveCostCalculatorTest` |
| Optimizer explains itself and matches a known-correct result | `ShoppingOptimizerTest.multiStoreEqualsBruteForceOnRandomSmallCases`, `ShoppingListOptimizationIT` |
| Redis outage does no harm | `RedisCacheIT.whenRedisStopsAnsweringPagesAndImportsWorkWithoutIt`; without an address Redis is not used at all |
| A failed source can be retried without duplicates | `SourceFetchIT.aSourceThatStaysDownFailsTheJobSavesNothingAndCanBeRetriedLater`, `IngestionApiIT.failedRowRollsBackCompletelyAndARerunOnlyAddsWhatWasMissing` |
| Measured throughput and API times with environment | [performance/README.md](performance/README.md) |

## Functions

| Area | State |
|---|---|
| Guest, user, partner, reviewer, administrator | Built; checked on the server for every path in `AuthIT` |
| Ingestion: validate, normalize, deduplicate, match, record failures, retry, pause | Built |
| Permitted public API | Mandi prices from data.gov.in, under the Government Open Data License - India. The seller API stays synthetic |
| Low-confidence listings | Held for review; a reviewer can create the product (D29) or correct an earlier decision (D36) |
| Search, filters, sorting, paging, lists, follow, alerts | Built. Alerts appear in the app, not by email |
| Optimizer | Greedy baseline, single store, bounded exhaustive search. Delivery region and stock quantity are not modelled |
| Security: hashing, ownership, roles, audit, rate limits, upload limits | Built. The CSV export makes formulas harmless (D45) |
| Metrics of section 9 | Built, with the cache hit ratio when Redis is used. List in [api-examples.md](api-examples.md#metrics) |
| Failure cases of section 9 | Each has a test: Redis unavailable, source timeout and 429, bad row, duplicate feed, failed transaction, low confidence, partial batch, stale price, no feasible plan. Details: [failure-drills.md](failure-drills.md) |
| Load test | [performance/README.md](performance/README.md#load-test) |
| Deployment | Online at <https://nexora-h4aa.onrender.com> on free hosting, see [deployment.md](deployment.md) |
| Optional parts | Redis (D43) is built and can be switched on. Kafka was tried and removed again (D44, D59). Spring Batch is left out (D10) |

What each part cannot do is listed in [known-limitations.md](known-limitations.md).
