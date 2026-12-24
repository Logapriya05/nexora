# NEXORA: status matrix, Phase 0

State of commit `c5f9f22`, before any repair. What was repaired since is listed at the top of `INITIAL_AUDIT.md`.

State of 24 December 2026, commit `c5f9f22`. Nothing in the repository was changed. The defects DEF-1 to DEF-8 are described in `INITIAL_AUDIT.md`.

How to read it:
- **DONE & VERIFIED:** a test, a run in this audit or a search through the code shows it. Names such as `PriceAlertIT` are tests in the repository; all 637 passed in this audit. "Reference" is the independent optimizer check.
- **IMPLEMENTED — UNVERIFIED:** I only read the code, or only part of it.
- "Risk" has no column of its own: where one remains, it is in the evidence or the action.

| Part | DONE & VERIFIED | IMPLEMENTED — UNVERIFIED | PARTIAL | MISSING | DEFECT | DEFERRED | BLOCKED | NOT APPLICABLE |
|---|---|---|---|---|---|---|---|---|
| 1. Non-negotiable instructions | 18 | 1 |  |  |  |  |  |  |
| 3. Repository and architecture audit | 19 | 6 | 3 |  | 1 |  |  |  |
| 4. Java and spring boot engineering | 28 | 14 | 5 |  | 2 |  |  | 1 |
| 5. Database and data integrity | 45 | 6 | 2 |  | 2 |  |  |  |
| 6. Data ingestion and reliability | 45 | 2 | 3 |  | 1 |  |  |  |
| 7. Normalization and product matching | 56 | 8 | 3 |  |  | 1 |  |  |
| 8. Price intelligence and history | 30 |  | 3 |  |  |  |  |  |
| 9. Shopping optimizer: flagship engineering priority | 65 | 1 | 4 |  | 2 |  |  |  |
| 10. Search, catalog and api | 26 | 2 | 3 |  |  |  |  |  |
| 11. Security, authentication and privacy | 46 | 1 | 3 |  |  |  |  |  |
| 12. Redis and caching | 15 | 1 |  |  |  |  |  |  |
| 13. Price alerts and existing supporting features | 36 | 1 | 2 |  |  |  |  |  |
| 14. Frontend quality | 28 | 8 | 2 | 11 | 1 |  |  |  |
| 15. Testing strategy | 37 | 3 | 6 |  |  |  |  |  |
| 16. Performance and scalability | 14 | 2 | 1 |  | 1 |  |  |  |
| 17. Observability and failure handling | 34 | 2 | 2 | 1 | 1 |  |  |  |
| 18. Docker, ci/cd and deployment | 38 | 4 | 5 |  |  |  |  |  |
| 19. Data sources and data honesty | 13 |  |  |  |  |  |  |  |
| 20. Documentation and portfolio readiness | 32 | 1 | 7 | 1 | 1 |  |  |  |
| 21. Interview ownership and technical defence |  |  |  | 54 |  |  |  |  |
| 23. Final release gates | 23 | 1 | 7 | 1 | 1 |  | 1 |  |
| **All** | 648 | 64 | 61 | 68 | 13 | 1 | 1 | 1 |

## Part 1: Non-negotiable instructions


**1.2 Establish the real repository state.** Where: repository root

| Requirement | Status | Evidence | Remaining action |
|---|---|---|---|
| Record the current branch | DONE & VERIFIED | detached HEAD at `origin/main` | None |
| Record the latest commit SHA | DONE & VERIFIED | `c5f9f22`, 24 Dec 2026 | None |
| Check whether the working tree has uncommitted changes | DONE & VERIFIED | `git status` clean | None |
| Identify the current repository structure | DONE & VERIFIED | 18 modules in `backend/`, `frontend/`, `docs/`, `scripts/`, `monitoring/` | None |
| Identify the actual Java version | DONE & VERIFIED | 21 (`pom.xml`) | None |
| Identify the actual Spring Boot version | DONE & VERIFIED | 4.2.1 (`pom.xml`) | None |
| Identify the actual React version | DONE & VERIFIED | 19.3.1 (lockfile) | None |
| Identify the actual TypeScript version | DONE & VERIFIED | 7.1.2 (lockfile) | None |
| Identify the PostgreSQL version | DONE & VERIFIED | 16.16 (`select version()`) | None |
| Identify the Flyway version | DONE & VERIFIED | 12.11.0 (library in the built jar) | None |
| Identify the current dependency versions | IMPLEMENTED — UNVERIFIED | own versions read in `pom.xml` and lockfile; full tree not listed | Run `mvnw dependency:tree` |
| Identify the number of production Java files | DONE & VERIFIED | 205 | None |
| Identify the number of Java test files | DONE & VERIFIED | 54 | None |
| Identify the number of database migrations | DONE & VERIFIED | 21 real (V1 to V21) and 7 seed files | None |
| Identify the number of frontend components and pages | DONE & VERIFIED | 29 `.tsx` files, 18 views | None |
| Identify the number of API endpoints | DONE & VERIFIED | 70 documented operations on 60 paths (`/v3/api-docs`) | None |
| Identify the actual database table count | DONE & VERIFIED | 32, plus Flyway's own table | None |
| Identify the current CI jobs | DONE & VERIFIED | `backend`, `frontend`, `image`; also 3 other workflows | None |
| Identify the current deployment configuration | DONE & VERIFIED | Render (Docker) and Neon, `render.yaml` | None |

## Part 3: Repository and architecture audit


**3.1 Architecture correctness.** Where: `backend/src/main/java/com/nexora`

| Requirement | Status | Evidence | Remaining action |
|---|---|---|---|
| Verify that the project is genuinely a modular monolith | DONE & VERIFIED | one deployable, 18 modules, `ArchitectureTest` | None |
| Verify the responsibility of every major module | IMPLEMENTED — UNVERIFIED | documented in `docs/architecture.md`; compared for the main modules only | None |
| Verify that controllers do not contain business logic | IMPLEMENTED — UNVERIFIED | main controllers read, they only pass on; no automatic check | None |
| Verify that services own application/business operations | IMPLEMENTED — UNVERIFIED | main services read | None |
| Verify that repositories contain persistence responsibilities | IMPLEMENTED — UNVERIFIED | queries sit in repositories, `MandiStore` and `*Service` with JDBC | None |
| Verify that domain logic is not unnecessarily coupled to Spring | DONE & VERIFIED | no Spring import in `optimization.engine`, `ProductMatcher`, `normalization` (searched) | None |
| Verify that DTOs are used for API requests and responses | DONE & VERIFIED | `*Dtos.java`; searched all controllers | None |
| Verify that JPA entities are not accidentally exposed | DONE & VERIFIED | no controller method returns an entity (searched) | None |
| Verify transaction boundaries | DEFECT | DEF-2: two imports of one listing overwrite each other | Fix DEF-2 |
| Verify read-only transactions where appropriate | IMPLEMENTED — UNVERIFIED | used in the services read | None |
| Verify that external data access is isolated behind adapters | DONE & VERIFIED | `SourceFetcher`, `SourceRecordAdapter`, `MandiClient` | None |
| Verify that shared utilities are not becoming an uncontrolled dependency | DONE & VERIFIED | `ArchitectureTest.sharedCodeDependsOnNoModule` | None |
| Verify that there are no circular module dependencies | DONE & VERIFIED | `ArchitectureTest.modulesDoNotDependOnEachOtherInCircles` | None |
| Verify that package naming and responsibilities are consistent | IMPLEMENTED — UNVERIFIED | consistent in the packages read | None |
| Verify that configuration is separated from business logic | DONE & VERIFIED | `*Properties` records, checked at start | None |
| Verify that errors are handled consistently | PARTIAL | one Problem Details format, but DEF-6 and DEF-7 answer 500 | Fix DEF-6, DEF-7 |

**3.2 Architecture documentation.** Where: `docs/architecture.md`

| Requirement | Status | Evidence | Remaining action |
|---|---|---|---|
| Architecture diagram matches the actual implementation | DONE & VERIFIED | compared with the modules | None |
| Every module has a documented responsibility | DONE & VERIFIED | component list covers them | None |
| Import-to-persistence flow is documented | DONE & VERIFIED | section "Data flow" | None |
| Matching flow is documented | DONE & VERIFIED | section "Matching" | None |
| Search flow is documented | DONE & VERIFIED | section "Request flow: products" | None |
| Shopping optimization flow is documented | DONE & VERIFIED | section "optimization-runs" | None |
| Authentication flow is documented | DONE & VERIFIED | section "Login and authorization" | None |
| Background worker flow is documented | PARTIAL | queue described; a job stuck after a database outage is not (DEF-4) | Add after DEF-4 |
| Redis integration is documented accurately | DONE & VERIFIED | section "Redis (optional)" | None |
| Mandi integration is documented separately | DONE & VERIFIED | own box, `docs/data-sources.md` | None |
| Transaction boundaries are documented | DONE & VERIFIED | named for import and optimization | None |
| Important failure scenarios are documented | PARTIAL | `docs/failure-drills.md` lacks a database outage | Add drill |
| Technology decisions have corresponding ADRs | DONE & VERIFIED | `DECISIONS.md` D1 to D59 | None |

## Part 4: Java and spring boot engineering


**4.1 Java code quality.** Where: main classes read, not all 205 files

| Requirement | Status | Evidence | Remaining action |
|---|---|---|---|
| Appropriate use of classes, records, interfaces and enums | DONE & VERIFIED | records, enums and interfaces used where they fit | None |
| Appropriate encapsulation | IMPLEMENTED — UNVERIFIED | private fields in the classes read | None |
| No unnecessary public mutable state | IMPLEMENTED — UNVERIFIED | none in the classes read | None |
| No unnecessary duplication | IMPLEMENTED — UNVERIFIED | not measured with a tool | None |
| No excessively large classes with unrelated responsibilities | IMPLEMENTED — UNVERIFIED | largest are `ShoppingOptimizer` 356, `MatchingService` 341, `IngestionService` 323 lines | None |
| No excessively complex methods | IMPLEMENTED — UNVERIFIED | not measured with a tool | None |
| No meaningless abstractions | IMPLEMENTED — UNVERIFIED | none seen | None |
| No unused methods or dependencies | IMPLEMENTED — UNVERIFIED | not measured with a tool | None |
| No swallowed exceptions | DONE & VERIFIED | searched: one fall-through, and it leads to an error | None |
| No inappropriate catch-and-ignore patterns | DONE & VERIFIED | searched: none | None |
| No accidental null handling gaps | PARTIAL | NUL characters reach the database (DEF-7) | Fix DEF-7 |
| Appropriate use of Optional | IMPLEMENTED — UNVERIFIED | used for lookups in the classes read | None |
| Correct equals/hashCode implementations where required | IMPLEMENTED — UNVERIFIED | not checked for every entity | None |
| Correct collection selection | IMPLEMENTED — UNVERIFIED | fine in the classes read | None |
| No accidental N+1 query patterns | DONE & VERIFIED | `QueryCountIT` | None |
| No accidental eager-loading explosions | DONE & VERIFIED | all `@ManyToOne` are LAZY (searched) | None |
| No unnecessary streams or complicated lambda expressions | IMPLEMENTED — UNVERIFIED | none seen | None |
| No unnecessary object allocation in frequently executed paths | PARTIAL | the optimizer builds full order objects for every combination: 75,664 of them take 0.7 s | Comes with DEF-1 |
| Clear naming and consistent formatting | DONE & VERIFIED | Checkstyle runs in every build | None |
| Appropriate logging levels | IMPLEMENTED — UNVERIFIED | sampled | None |
| No sensitive data in logs | PARTIAL | no password or token logged; one start message names the demo emails | None |

**4.2 Spring Boot correctness.** Where: `backend/src/main`

| Requirement | Status | Evidence | Remaining action |
|---|---|---|---|
| Correct dependency injection | DONE & VERIFIED | application starts; constructor injection | None |
| No unnecessary field injection | DONE & VERIFIED | no `@Autowired` in main code (searched) | None |
| Correct configuration properties | DONE & VERIFIED | validated `*Properties` | None |
| Correct environment-specific profiles | NOT APPLICABLE | no profiles: environment variables do this | None |
| Correct application startup behavior | DONE & VERIFIED | started 7 times during the audit | None |
| Correct exception handling | PARTIAL | DEF-5, DEF-6, DEF-7 | Fix them |
| Correct validation | PARTIAL | 4 inputs slip through (DEF-7) | Fix DEF-7 |
| Correct bean lifecycle assumptions | IMPLEMENTED — UNVERIFIED | by reading | None |
| Correct transaction propagation | DONE & VERIFIED | one transaction per row: `IngestionApiIT.failedRowRollsBackCompletely...` | None |
| Correct transactional rollback behavior | DONE & VERIFIED | same test | None |
| Correct scheduled-job behavior | DONE & VERIFIED | `SourceFetchIT.scheduledFetchesAreQueuedOnlyWhenDue` | None |
| Correct background-worker lifecycle | DEFECT | DEF-4: job stays RUNNING after a database outage | Fix DEF-4 |
| Correct shutdown behavior | DONE & VERIFIED | SIGTERM during an import: it finished 1,500 rows, then stopped after 13 s | None |
| Correct Actuator exposure | DONE & VERIFIED | guest gets 401 on metrics, env, prometheus | None |
| Correct OpenAPI configuration | DONE & VERIFIED | `OpenApiIT` | None |
| No accidental exposure of internal endpoints | DONE & VERIFIED | role sweep over 70 operations: no gap | None |
| No incorrect reliance on default framework behavior | DEFECT | DEF-5: the default 30 s wait for a connection | Fix DEF-5 |

**4.3 Dependency and build quality.** Where: `backend/pom.xml`

| Requirement | Status | Evidence | Remaining action |
|---|---|---|---|
| Maven wrapper works | DONE & VERIFIED | used for this audit | None |
| Dependency versions are compatible | DONE & VERIFIED | build and tests pass | None |
| No unnecessary dependencies | IMPLEMENTED — UNVERIFIED | none seen; no analysis tool run | None |
| No known vulnerable dependency is ignored without explanation | DONE & VERIFIED | workflow "Known vulnerabilities", last run green | None |
| Checkstyle works | DONE & VERIFIED | runs in the build | None |
| Build succeeds | DONE & VERIFIED | `mvnw verify` ended with 0 | None |
| Unit tests execute correctly | DONE & VERIFIED | 473 of 473 pass | None |
| Integration tests execute correctly | DONE & VERIFIED | 164 of 164 pass | None |
| Coverage report is generated | DONE & VERIFIED | 95.0 % of lines, 85.6 % of branches | None |
| Clean build works | DONE & VERIFIED | built in a container with an empty Maven cache | None |
| CI uses the same essential verification process | DONE & VERIFIED | `ci.yml` runs the same command | None |
| No locally cached dependency is silently required | DONE & VERIFIED | same empty-cache build | None |

## Part 5: Database and data integrity


**5.1 Database schema.** Where: Flyway migrations, `docs/data-model.md`

| Requirement | Status | Evidence | Remaining action |
|---|---|---|---|
| Every table has a clear purpose | DONE & VERIFIED | 32 tables, all described | None |
| Primary keys are appropriate | DONE & VERIFIED | every table has one | None |
| Foreign keys are enforced | DONE & VERIFIED | 44 foreign keys listed from the live schema | None |
| Unique constraints enforce important business invariants | DONE & VERIFIED | unique keys on source+external id, listing+time, list+product, and more | None |
| Check constraints are used where useful | DONE & VERIFIED | CHECKs on 21 tables | None |
| Nullability is intentional | IMPLEMENTED — UNVERIFIED | by reading | None |
| Default values are intentional | IMPLEMENTED — UNVERIFIED | by reading | None |
| Numeric precision is appropriate for prices | DONE & VERIFIED | NUMERIC(12,2); too large prices are rejected | None |
| Timestamp types are consistent | DONE & VERIFIED | `timestamptz` in the tables checked | None |
| Time-zone handling is correct | DONE & VERIFIED | UTC set for JDBC; `Clock` injected | None |
| Delete behavior is intentional | DONE & VERIFIED | CASCADE only on owned rows | None |
| Cascading deletes are safe | DONE & VERIFIED | same list; products, listings and prices never cascade | None |
| Orphan records cannot appear unexpectedly | DONE & VERIFIED | 0 listings or products without a price after all tests | None |
| Indexes support real query patterns | DONE & VERIFIED | plans in `docs/performance/README.md`, repeated here | None |
| Indexes do not create unnecessary write overhead | PARTIAL | `ix_product_attributes_value` (2 MB) was not used once in these tests | Watch it, do not drop yet |
| Query plans use the intended indexes | DONE & VERIFIED | EXPLAIN: price list, history and offers use their index | None |
| Large-table queries are bounded | DONE & VERIFIED | page size and history points are limited | None |
| Pagination is safe | PARTIAL | page 2,000,000,000 answers 500 (DEF-7); deep pages of listings take 157 ms | Fix DEF-7 |
| Database migrations are reversible or have documented rollback limitations | DONE & VERIFIED | `docs/deployment.md`: a rollback does not undo migrations | None |

**5.2 Flyway.** Where: `db/migration`

| Requirement | Status | Evidence | Remaining action |
|---|---|---|---|
| Fresh database migration succeeds | DONE & VERIFIED | two new databases in this audit | None |
| Existing database migration succeeds | DONE & VERIFIED | `MigrationIT.dayOneDatabaseUpgradesOutOfOrder` | None |
| Migration order is correct | DONE & VERIFIED | out-of-order is on purpose (D9) | None |
| No migration silently modifies old migration files | DONE & VERIFIED | Flyway checks at start | None |
| Migration checksums are valid | DONE & VERIFIED | app starts on the restored copy (`docs/backup.md`), checked here by row counts | None |
| Migration failure is handled safely | IMPLEMENTED — UNVERIFIED | PostgreSQL rolls a failed migration back; not provoked here | None |
| Schema validation matches the entity model | DONE & VERIFIED | `ddl-auto: validate`, app starts | None |
| Seed data is deterministic | DONE & VERIFIED | fixed dates in the seed | None |
| Seed data is clearly identified as synthetic | DONE & VERIFIED | "synthetic" in names and API | None |
| Database initialization works from a clean clone | DONE & VERIFIED | CI starts from a clean checkout | None |

**5.3 Concurrency and transactions.** Where: throwaway database

| Requirement | Status | Evidence | Remaining action |
|---|---|---|---|
| Two identical imports running concurrently | DONE & VERIFIED | `concurrentImportsOfTheSameFileNeverDuplicate`; 8 at once here: 30 rows, not 240 | None |
| Two users editing their own lists | DONE & VERIFIED | lists are bound to their owner; IDOR test | None |
| Concurrent additions of the same product to a list | DEFECT | DEF-6: no duplicate row, but 500 instead of 409, and the limit of 25 was passed (29) | Fix DEF-6 |
| Two reviewers deciding the same match | DONE & VERIFIED | `ReviewAuditIT.onlyOneOfTwoSimultaneousDecisionsWins` | None |
| Concurrent category updates | DONE & VERIFIED | `CatalogAdminIT.ofTwoRenamesAtTheSameMoment...` | None |
| Concurrent price observations | DEFECT | DEF-2: 15 to 40 of 100 listings kept the older price | Fix DEF-2 |
| Concurrent alert evaluation | DONE & VERIFIED | `PriceAlertIT.parallelImportsNotifyOnce` | None |
| Concurrent optimization requests | DONE & VERIFIED | 24 runs, 8 at once: all 201 | None |
| Database failure halfway through a transaction | DONE & VERIFIED | database stopped during an import: no half-written row | None |
| Application interruption during a write | DONE & VERIFIED | `kill -9` and SIGTERM: no half-written row | None |

**5.4 Database performance.** Where: 20,000 products, 100,000 listings, 1,000,000 prices

| Requirement | Status | Evidence | Remaining action |
|---|---|---|---|
| Inspect the most frequently used queries | DONE & VERIFIED | `pg_stat_statements` | None |
| Inspect expensive search queries | DONE & VERIFIED | 5 to 20 ms by text; 151 ms sorted by price | None |
| Inspect listing queries | DONE & VERIFIED | 5 to 16 ms; 80 ms by title, 157 ms on page 4,900 | None |
| Inspect price-history queries | DONE & VERIFIED | 5 ms | None |
| Inspect optimization data-loading queries | DONE & VERIFIED | below 1 ms per query | None |
| Inspect ingestion candidate queries | DONE & VERIFIED | main lookup fixed on 2026-12-21 (brand index) | None |
| Run EXPLAIN ANALYZE where useful | DONE & VERIFIED | done for three main queries | None |
| Inspect buffer usage | DONE & VERIFIED | 13 to 25 pages each | None |
| Identify sequential scans on large tables | DONE & VERIFIED | none in the three plans; the two slow pages above read everything | None |
| Identify unnecessary joins | IMPLEMENTED — UNVERIFIED | none seen | None |
| Identify repeated database calls | DONE & VERIFIED | `QueryCountIT` | None |
| Inspect pagination count-query cost | DONE & VERIFIED | 10 ms for 100,000 listings | None |
| Inspect connection-pool configuration | DONE & VERIFIED | 5 connections; at 100 users 95 requests wait, none fail | None |
| Inspect transaction duration | IMPLEMENTED — UNVERIFIED | not measured per transaction | None |
| Inspect index selectivity | IMPLEMENTED — UNVERIFIED | only through the plans | None |
| Record before-and-after measurements for any tuning | DONE & VERIFIED | `docs/performance/README.md` | None |

## Part 6: Data ingestion and reliability


**6.1 Source adapters.** Where: `CsvSourceAdapter`, `ListingRecordNormalizer`

| Requirement | Status | Evidence | Remaining action |
|---|---|---|---|
| CSV adapter handles valid files | DONE & VERIFIED | `IngestionApiIT`, and 1,500 rows here | None |
| CSV adapter handles malformed files | DONE & VERIFIED | `CsvSourceAdapterTest` | None |
| CSV headers are validated | DONE & VERIFIED | `missingRequiredColumnsFailTheFile` | None |
| Required columns are validated | DONE & VERIFIED | same test | None |
| Encoding errors are handled | DONE & VERIFIED | `anotherEncodingFailsTheFile...`, repeated here | None |
| Quoted values are handled correctly | DONE & VERIFIED | `readsQuotedFieldsWithCommasQuotesAndLineBreaks` | None |
| Commas inside quoted values are handled | DONE & VERIFIED | same test | None |
| Empty values are handled | DONE & VERIFIED | `blankCellsBecomeNull...` | None |
| Invalid numeric values are rejected | DONE & VERIFIED | "abc", negative and 1e400: INVALID_AMOUNT | None |
| Invalid timestamps are rejected | DONE & VERIFIED | INVALID_TIMESTAMP, FUTURE_TIMESTAMP | None |
| Invalid currencies are rejected | DONE & VERIFIED | UNSUPPORTED_CURRENCY | None |
| Invalid availability states are rejected | DONE & VERIFIED | INVALID_AVAILABILITY | None |
| Barcode fields are validated | DONE & VERIFIED | `readsABarcodeAndRefusesAMistypedOne` | None |
| Oversized files are rejected safely | DONE & VERIFIED | 6 MB: 413 | None |
| Row limits are enforced | DONE & VERIFIED | 5,001 rows: refused | None |
| File limits are enforced | DONE & VERIFIED | 5 MB limit | None |
| Error messages identify the problematic row | DONE & VERIFIED | every error had its line number | None |

**6.2 Idempotency and duplicate handling.** Where: `ListingImportWriter`, `ObservationPolicy`

| Requirement | Status | Evidence | Remaining action |
|---|---|---|---|
| Importing the same file twice creates no duplicate observations | DONE & VERIFIED | 1,500 rows again: 1,500 duplicates, 0 new | None |
| Importing the same file concurrently creates no duplicates | DONE & VERIFIED | `concurrentImportsOfTheSameFileNeverDuplicate` | None |
| A changed price creates the correct new observation | DONE & VERIFIED | 1,500 new prices saved | None |
| An unchanged repeated observation is treated correctly | DONE & VERIFIED | `replayingTheSameObservationIsANoOp` | None |
| An older observation does not overwrite a newer current price | DEFECT | true for one import at a time, which is what the website does; false for two at once (DEF-2) | Fix DEF-2 |
| A newer observation updates the current-price projection | DONE & VERIFIED | `newerObservationMovesTheCurrentPrice` | None |
| A conflicting observation is handled deliberately | DONE & VERIFIED | OBSERVATION_CONFLICT; 210 of 210 refused here | None |
| Database constraints support the application-level logic | DONE & VERIFIED | unique (listing, observed_at) | None |
| Retry does not duplicate successful rows | DONE & VERIFIED | retry after `kill -9`: 4 duplicates, the rest new | None |

**6.3 Partial failure.** Where: `IngestionService`, `TransientRetry`

| Requirement | Status | Evidence | Remaining action |
|---|---|---|---|
| One invalid row among valid rows | DONE & VERIFIED | 10 bad and 4 good rows: 4 saved | None |
| Database failure on one row | DONE & VERIFIED | `failedRowRollsBackCompletely...` | None |
| Source timeout | DONE & VERIFIED | `MockSellerFetcherTest.aSlowOrMissingServerIsTemporary` | None |
| HTTP 429 | DONE & VERIFIED | `SourceFetchIT.temporaryFailuresAreRetriedWithinTheJob` | None |
| HTTP 500 | DONE & VERIFIED | same test | None |
| Connection reset | IMPLEMENTED — UNVERIFIED | handled as "cannot be reached"; a reset itself is not tested | Add one test case |
| Malformed API response | DONE & VERIFIED | `refusalsAndUnreadableAnswersArePermanent` | None |
| Invalid source credentials | DONE & VERIFIED | `aRefusalIsNotRetried` | None |
| Application restart during ingestion | DONE & VERIFIED | `interruptedJobIsFailedAtStartupAndCanBeRetried`, repeated here | None |
| Retry after failure | PARTIAL | works, except for a job stuck by DEF-4 | Fix DEF-4 |
| Retry after partial success | DONE & VERIFIED | `aRerunOnlyAddsWhatWasMissing` | None |
| Expired retained import file | DONE & VERIFIED | `FileRetentionIT` | None |
| Source paused during pending jobs | DONE & VERIFIED | `queuedJobsWaitWhileTheirSourceIsPaused...` | None |

**6.4 Background worker.** Where: `IngestionWorker`, `IngestionJobRecorder`

| Requirement | Status | Evidence | Remaining action |
|---|---|---|---|
| Queue state transitions are valid | DONE & VERIFIED | `IngestionStatus.canBecome` | None |
| Worker does not process the same job incorrectly | DONE & VERIFIED | claimed under a row lock | None |
| Database row locking is correct | DONE & VERIFIED | by test `aWaitingJobCanBeCancelledOnceAndNeverRuns` | None |
| `FOR UPDATE SKIP LOCKED` behavior is correct | IMPLEMENTED — UNVERIFIED | by reading `lockNextPending`; never run with two instances | Test with two workers |
| Retry behavior is bounded | DONE & VERIFIED | 3 tries per row, 4 per page | None |
| Backoff is appropriate | DONE & VERIFIED | `TransientRetryTest` | None |
| Interrupted-job recovery is correct | PARTIAL | works at a restart only (DEF-4) | Fix DEF-4 |
| Worker shutdown does not corrupt state | DONE & VERIFIED | SIGTERM test here | None |
| Job metrics are meaningful | DONE & VERIFIED | duration, rows, retries, queue | None |
| Job status is visible | DONE & VERIFIED | API and page | None |
| Error records are useful | DONE & VERIFIED | code, line, message | None |
| Single-instance assumptions are documented and enforced where necessary | PARTIAL | documented, not enforced | None: hosting has one instance |

## Part 7: Normalization and product matching


**7.1 Normalization.** Where: `ProductNormalizer`

| Requirement | Status | Evidence | Remaining action |
|---|---|---|---|
| Brand normalization is correct | DONE & VERIFIED | `brandAliasesAndModelCodesCompareEqual` | None |
| Brand aliases do not merge unrelated manufacturers | IMPLEMENTED — UNVERIFIED | small fixed alias list; no test over many makers | None |
| Model normalization is correct | DONE & VERIFIED | same test | None |
| Whitespace normalization is correct | DONE & VERIFIED | `normalizesCasePunctuationAndWhitespace` | None |
| Punctuation normalization is correct | DONE & VERIFIED | same test | None |
| Case normalization is correct | DONE & VERIFIED | same test | None |
| Unit conversion is correct | DONE & VERIFIED | `convertsWeightAndVolumeUnits` | None |
| Decimal quantities are handled | DONE & VERIFIED | same test | None |
| Gram/kilogram conversion is correct | DONE & VERIFIED | same test | None |
| Millilitre/litre conversion is correct | DONE & VERIFIED | same test | None |
| Pack sizes are distinguished | DONE & VERIFIED | `differentStorageIsNeverMerged...`, smoke test (10 kg and 25 kg) | None |
| Pack counts are distinguished | IMPLEMENTED — UNVERIFIED | read as pieces; no test found by name | Check in Phase 1 |
| Weight and volume are not confused | DONE & VERIFIED | separate attributes | None |
| Colour is handled where applicable | DONE & VERIFIED | `extractsStorageAndColour...` | None |
| Storage capacity is handled where applicable | DONE & VERIFIED | same test | None |
| Generation and form factor are handled where applicable | DONE & VERIFIED | `readsTheGenerationOfAProduct...` | None |
| Missing attributes are handled conservatively | DONE & VERIFIED | `missingIdentityAttributeGoesToReviewNotAutoMatch` | None |
| Unsupported units do not produce misleading automatic matches | PARTIAL | ounces and pounds are not read; such listings go to a person | Documented limit |

**7.2 Candidate generation.** Where: `MatchingService`

| Requirement | Status | Evidence | Remaining action |
|---|---|---|---|
| Candidate generation is correct | DONE & VERIFIED | `BrandKeyIT` | None |
| Candidate queries use appropriate indexes | DONE & VERIFIED | expression index on the maker's key | None |
| Only relevant product candidates are considered | DONE & VERIFIED | same maker only | None |
| Inactive products are excluded | IMPLEMENTED — UNVERIFIED | by reading: ACTIVE only | None |
| Brand alias logic is tested | DONE & VERIFIED | `BrandKeyIT`, `aMakerHasOneKeyHoweverItIsWritten` | None |
| Candidate count is bounded where necessary | IMPLEMENTED — UNVERIFIED | no upper limit for one maker | Measure if a maker gets thousands |
| No unrelated products are introduced by broad fallback matching | DONE & VERIFIED | `aSimilarMakerIsSuggestedButNeverLinked` | None |

**7.3 Scoring.** Where: `ProductMatcher`

| Requirement | Status | Evidence | Remaining action |
|---|---|---|---|
| Score calculation is deterministic | DONE & VERIFIED | pure function, ties by id | None |
| Threshold configuration is valid | DONE & VERIFIED | constructor refuses wrong values | None |
| Model presence is checked correctly | DONE & VERIFIED | "model not found" goes to review | None |
| Missing attributes prevent unsafe automatic matches | DONE & VERIFIED | `missingIdentityAttributeGoesToReview...` | None |
| Extra attributes are considered | DONE & VERIFIED | `extraAttributeTheProductDoesNotDefine...` | None |
| Ambiguity margin is applied correctly | IMPLEMENTED — UNVERIFIED | by reading; no test of the 0.05 border by name | None |
| Shortened brand suggestions cannot silently become automatic links | DONE & VERIFIED | `aSimilarMakerIsSuggestedButNeverLinked` | None |
| A product accessory cannot match the actual product | DONE & VERIFIED | `anAccessoryForAModelGoesToReview` | None |
| Different capacities cannot match | DONE & VERIFIED | `differentStorageIsNeverMerged...` | None |
| Different sizes cannot match | DONE & VERIFIED | same rule; smoke test | None |
| Different pack counts cannot match | IMPLEMENTED — UNVERIFIED | same rule; no own test by name | None |
| Different variants cannot match when the available attributes distinguish them | PARTIAL | only if the names state the difference: 74 of 291 links were wrong for this reason | Only barcodes help |

**7.4 Barcode logic.** Where: `Barcode`, `product_barcodes`

| Requirement | Status | Evidence | Remaining action |
|---|---|---|---|
| Barcode validation is correct | DONE & VERIFIED | `BarcodeTest` | None |
| Check-digit validation works | DONE & VERIFIED | `aMistypedNumberIsNotValid` | None |
| Leading-zero handling is consistent | DONE & VERIFIED | `everyLengthOfANumberIsStoredTheSame` | None |
| Duplicate barcodes are prevented | DONE & VERIFIED | primary key | None |
| One barcode cannot silently belong to multiple canonical products | DONE & VERIFIED | `BarcodeIT.aBarcodeCannotBelongToTwoProducts...` | None |
| Barcode and textual identity conflicts go to review | DONE & VERIFIED | `aKnownBarcodeThatContradictsTheListingGoesToReview` | None |
| Barcode reassignment is safe | DONE & VERIFIED | same `BarcodeIT` test | None |
| Existing listing barcode behavior is correct | DONE & VERIFIED | `aBarcodeAddedLaterDoesNotUndoADecision...` | None |
| Barcode matching accuracy is not claimed without an independent evaluation | DONE & VERIFIED | `docs/matching-accuracy.md` says it is not measured | None |

**7.5 Review queue.** Where: `ReviewQueueService`, `ReviewView`

| Requirement | Status | Evidence | Remaining action |
|---|---|---|---|
| Uncertain matches enter review | DONE & VERIFIED | `variantsAreMatchedConservatively` | None |
| Reviewers see match scores | DONE & VERIFIED | review page opened, no error | None |
| Reviewers see explanations | DONE & VERIFIED | reasons stored with each decision | None |
| Reviewers can approve valid matches | DONE & VERIFIED | `approvedMatchIsLinkedAuditedAndCannotBeDecidedTwice` | None |
| Reviewers can reject incorrect matches | IMPLEMENTED — UNVERIFIED | by reading; reject has no own test by name | None |
| Reviewers can reassign a listing | DONE & VERIFIED | `aWrongMatchCanBeMovedToAnotherProduct` | None |
| Review decisions are audited | DONE & VERIFIED | `ReviewAuditIT.decisionIsAudited...` | None |
| Concurrent review decisions are safe | DONE & VERIFIED | `onlyOneOfTwoSimultaneousDecisionsWins` | None |
| Unauthorized reviewers cannot make decisions | DONE & VERIFIED | role sweep: 403 for users and administrators' rights kept | None |
| Review history remains available | DONE & VERIFIED | decisions are added, not replaced | None |
| Approved listings are reflected correctly in catalog and optimization | DONE & VERIFIED | smoke test in CI | None |
| Rejected listings do not unexpectedly reappear without a meaningful change | DONE & VERIFIED | documented rule: only if name or attributes change | None |

**7.6 Matching evaluation.** Where: `MatchingAccuracyTest`, `docs/matching-accuracy.md`

| Requirement | Status | Evidence | Remaining action |
|---|---|---|---|
| Precision is calculated correctly | DONE & VERIFIED | 217 of 291 is 74.6 % | None |
| Recall is calculated correctly | DONE & VERIFIED | definition stated | None |
| False positives are inspected | DONE & VERIFIED | all 74 wrong links were read | None |
| False negatives are inspected | IMPLEMENTED — UNVERIFIED | summarised, not listed one by one | None |
| The test dataset provenance is documented | DONE & VERIFIED | sources and licences named | None |
| Train/test leakage is avoided | DONE & VERIFIED | second sample was not used for the rules | None |
| The rules version is recorded | DONE & VERIFIED | rules-v5, same for v6 without barcodes | None |
| Results are reproducible | PARTIAL | the first two rows repeat in every build, the blind one is only documented | None |
| Barcode limitations are explicit | DONE & VERIFIED | stated at the top | None |
| Indian product matching is marked DEFERRED until a manually verified Indian benchmark is available | DEFERRED | needs a list checked by a person | None |

## Part 8: Price intelligence and history


**8.1 Price observations.** Where: `price_observations`

| Requirement | Status | Evidence | Remaining action |
|---|---|---|---|
| Every observation has a traceable source | DONE & VERIFIED | listing, source, job | None |
| Observation timestamps are preserved | DONE & VERIFIED | column observed_at | None |
| Import job references are preserved | DONE & VERIFIED | foreign key to the job | None |
| Older observations remain in history | DONE & VERIFIED | 1,500 changed prices: old ones kept | None |
| Newer observations update the current projection | PARTIAL | DEF-2 | Fix DEF-2 |
| Out-of-order observations are handled correctly | PARTIAL | right for one import, wrong for two at once (DEF-2) | Fix DEF-2 |
| Duplicate observations are prevented | DONE & VERIFIED | unique key | None |
| Decimal precision is correct | DONE & VERIFIED | NUMERIC(12,2), `neverRoundsAPriceSilently` | None |
| Currency handling is consistent | DONE & VERIFIED | INR only | None |
| Invalid observations are rejected | DONE & VERIFIED | see 6.1 | None |
| Historical records are not silently overwritten | DONE & VERIFIED | conflict is refused, nothing is replaced | None |

**8.2 Freshness.** Where: `FreshnessPolicy`

| Requirement | Status | Evidence | Remaining action |
|---|---|---|---|
| Boundary at 24 hours is correct | DONE & VERIFIED | `PriceCalculationsTest.freshnessWindows` | None |
| Boundary at 7 days is correct | DONE & VERIFIED | same test | None |
| Injected Clock is used where appropriate | DONE & VERIFIED | no `Instant.now()` in main code (searched) | None |
| Time zones are handled correctly | DONE & VERIFIED | instants in UTC | None |
| Stale prices are identified consistently | DONE & VERIFIED | one class for all | None |
| Alerts ignore stale offers as intended | DONE & VERIFIED | `PriceAlertIT.onlyUsableOffersCount` | None |
| Optimizer freshness warnings are correct | DONE & VERIFIED | `staleOffersCanBeExcluded` | None |
| Excluding stale offers works | DONE & VERIFIED | same test | None |
| Old prices arriving late do not replace current prices | PARTIAL | DEF-2 | Fix DEF-2 |

**8.3 Price history and analytics.** Where: `PricingService`, `PriceHistorySummary`

| Requirement | Status | Evidence | Remaining action |
|---|---|---|---|
| Price history is ordered correctly | DONE & VERIFIED | ordered query; smoke test | None |
| Date-range limits work | DONE & VERIFIED | `historyWindowIsBounded` | None |
| Maximum point limits work | DONE & VERIFIED | 1,000 points | None |
| Lowest price is correct | DONE & VERIFIED | `summaryCountsDropsAndExtremes` | None |
| Highest price is correct | DONE & VERIFIED | same test | None |
| Percentage change is correct | DONE & VERIFIED | `priceChangeUsesExactDecimalArithmetic` | None |
| Price-drop count is correct | DONE & VERIFIED | smoke test: two drops | None |
| Rounding occurs at the correct stage | DONE & VERIFIED | `percentRoundsHalfUpOnce` | None |
| Multiple stores are displayed independently | DONE & VERIFIED | `productPriceHistoryKeepsSellersApart` | None |
| Empty history is handled | DONE & VERIFIED | `emptySummaryHasNoChange` | None |
| Large history requests are bounded | DONE & VERIFIED | 366 days, 1,000 points | None |
| CSV export is correct | DONE & VERIFIED | `productPriceHistoryCanBeDownloaded...` | None |
| CSV formula injection protection works | DONE & VERIFIED | `CsvWriterTest` | None |

## Part 9: Shopping optimizer: flagship engineering priority


**9.1 Effective-cost correctness.** Where: `EffectiveCostCalculator`, `Coupon`; own reference with whole paise, 12,879 random lists, no difference

| Requirement | Status | Evidence | Remaining action |
|---|---|---|---|
| Item price × quantity is correct | DONE & VERIFIED | reference | None |
| Item shipping × quantity is correct | DONE & VERIFIED | reference | None |
| Delivery is charged once per order | DONE & VERIFIED | reference | None |
| Free-delivery threshold uses the correct subtotal | DONE & VERIFIED | reference | None |
| Exact threshold equality is handled correctly | DONE & VERIFIED | `freeDeliveryAtExactlyTheThreshold` | None |
| Order fee is charged correctly | DONE & VERIFIED | reference | None |
| Minimum order value is checked correctly | DONE & VERIFIED | `minimumOrderIsCheckedOnItemSubtotal` | None |
| Minimum order value is not incorrectly bypassed by a coupon | DONE & VERIFIED | checked before the discount | None |
| Coupon start time is respected | DONE & VERIFIED | `expiredInactiveAndFutureCoupons...` | None |
| Coupon expiry is respected | DONE & VERIFIED | same test | None |
| Expiry boundary is correct | DONE & VERIFIED | reference with "now" equal to the end: not valid | None |
| Fixed discounts are correct | DONE & VERIFIED | reference | None |
| Percentage discounts are correct | DONE & VERIFIED | reference | None |
| Maximum discount caps are respected | DONE & VERIFIED | reference | None |
| Product-specific eligibility is correct | DONE & VERIFIED | `couponForCertainProductsCountsOnlyThem` | None |
| Only the permitted number of coupons is applied | DONE & VERIFIED | best one only; reference | None |
| Coupon ties are deterministic | DONE & VERIFIED | by code | None |
| Discounts never exceed eligible item value | DONE & VERIFIED | `flatDiscountNeverExceedsSubtotal` | None |
| Rounding is correct | DONE & VERIFIED | `percentageRoundsHalfUpOnce` | None |
| BigDecimal is used for money | DONE & VERIFIED | searched | None |
| No floating-point money arithmetic is introduced | DONE & VERIFIED | searched; `double` only in the price simulator | None |
| Different-store terms cannot accidentally price another store's order | DONE & VERIFIED | `rejectsLinesFromAnotherStore` | None |
| Infeasible orders are correctly identified | DONE & VERIFIED | reference | None |

**9.2 Baseline strategy.** Where: `ShoppingOptimizer.baseline`

| Requirement | Status | Evidence | Remaining action |
|---|---|---|---|
| Cheapest offer selection is correct | DONE & VERIFIED | 300 lists in the build | None |
| Availability is respected | DONE & VERIFIED | only IN_STOCK is loaded | None |
| Freshness filtering is respected | DONE & VERIFIED | `staleOffersCanBeExcluded` | None |
| Currency restrictions are respected | DONE & VERIFIED | INR only | None |
| Items are grouped into the correct store orders | DONE & VERIFIED | reference checks every order | None |
| Delivery and fees are calculated per order | DONE & VERIFIED | same | None |
| Coupons are applied correctly | DONE & VERIFIED | same | None |
| Missing offers are identified | DONE & VERIFIED | `unavailableItemMakesTheRunInfeasible...` | None |
| Infeasible results are not presented as valid cheap plans | DONE & VERIFIED | marked INFEASIBLE | None |

**9.3 Single-store strategy.** Where: `ShoppingOptimizer.singleStore`

| Requirement | Status | Evidence | Remaining action |
|---|---|---|---|
| Only stores carrying the entire shopping list are considered | DONE & VERIFIED | MISSING_ITEMS otherwise | None |
| The cheapest valid offer for each item is selected | DEFECT | DEF-3: the cheapest item is not always the cheapest order | Fix with DEF-1 |
| Store-specific terms are used | DONE & VERIFIED | reference | None |
| Minimum order values are respected | PARTIAL | in 11 of 12,503 lists the one-store plan was called impossible although a dearer item reaches the minimum (DEF-3) | Fix with DEF-1 |
| Coupon eligibility is correct | PARTIAL | right for the items it chose; the choice can lose a coupon (DEF-3) | Fix with DEF-1 |
| Infeasible stores are excluded | DONE & VERIFIED | `minimumOrderMakesASplitInfeasible` | None |
| Tie-breaking is deterministic | DONE & VERIFIED | by store id | None |

**9.4 Multi-store optimizer.** Where: `ShoppingOptimizer.multiStore`

| Requirement | Status | Evidence | Remaining action |
|---|---|---|---|
| Assignment generation is correct | DONE & VERIFIED | 12,879 lists, no difference | None |
| Every valid assignment is considered below the configured limit | DONE & VERIFIED | same | None |
| Maximum store count is respected | DONE & VERIFIED | 1 to 4 stores in the reference | None |
| Store assignment pruning is correct | DONE & VERIFIED | same | None |
| Delivery and coupons are recalculated per order | DONE & VERIFIED | same | None |
| No invalid partial assignment is returned as a completed optimum | DONE & VERIFIED | only complete ones are priced | None |
| Tie-breaking is deterministic | IMPLEMENTED — UNVERIFIED | by reading; not repeated with shuffled input | Add to the test |
| Infeasible plans are represented correctly | DONE & VERIFIED | impossible lists agree with the reference | None |
| The search limit is respected | DONE & VERIFIED | `multiStoreIsSkippedAboveTheBound` | None |
| SKIPPED results are communicated honestly | DEFECT | DEF-1: if the other two plans fail, the page says "No feasible plan" | Fix DEF-1 |
| Assignment count is calculated correctly | DONE & VERIFIED | 7,984 of 16,384 checked with 4 offers and 3 stores | None |
| Runtime is measured for different list sizes | DONE & VERIFIED | see performance section | None |
| Memory usage is measured where useful | PARTIAL | whole process 733 MB resident after the load; not measured per run | None |

**9.5 Mathematical correctness oracle.** Where: own reference program, seeds fixed, 15,000 random lists

| Requirement | Status | Evidence | Remaining action |
|---|---|---|---|
| One item | DONE & VERIFIED | 1 to 5 items | None |
| Multiple items | DONE & VERIFIED | 1 to 5 items | None |
| One store | DONE & VERIFIED | 1 to 4 stores | None |
| Multiple stores | DONE & VERIFIED | 1 to 4 stores | None |
| One offer per item | DONE & VERIFIED | 0 to 2 per store | None |
| Several offers per item | DONE & VERIFIED | 0 to 2 per store | None |
| Different delivery fees | DONE & VERIFIED | random fees | None |
| Free-delivery thresholds | DONE & VERIFIED | half of the stores | None |
| Minimum order values | DONE & VERIFIED | a third of the stores | None |
| Fixed coupons | DONE & VERIFIED | random | None |
| Percentage coupons | DONE & VERIFIED | random | None |
| Capped discounts | DONE & VERIFIED | half of the coupons | None |
| Coupon expiry | DONE & VERIFIED | started, ended and not yet valid | None |
| Product-restricted coupons | DONE & VERIFIED | a third of the coupons | None |
| Maximum store constraints | DONE & VERIFIED | 1 to 4 | None |
| Unavailable items | DONE & VERIFIED | lists with a missing item | None |
| Stale prices | DONE & VERIFIED | build test `staleOffersCanBeExcluded`, not in the reference | None |
| Equal-cost plans | PARTIAL | equal totals compared, not which plan is shown | Add to the test |
| Impossible plans | DONE & VERIFIED | yes | None |
| Boundary conditions | DONE & VERIFIED | exact thresholds in the unit tests | None |

## Part 10: Search, catalog and api


**10.1 Search.** Where: `CatalogService`, `ProductSpecifications`

| Requirement | Status | Evidence | Remaining action |
|---|---|---|---|
| Text search is correct | DONE & VERIFIED | `CatalogApiIT` | None |
| Category filtering is correct | DONE & VERIFIED | `CatalogApiIT.filtersAndSorting` | None |
| Parent-category expansion works | DONE & VERIFIED | `parentCategoryIncludesChildCategories` | None |
| Brand filtering is correct | DONE & VERIFIED | `filtersAndSorting` | None |
| Attribute filtering is correct | DONE & VERIFIED | `filtersAndSorting` | None |
| Store filtering is correct | DONE & VERIFIED | `filtersAndSorting` | None |
| Price-range filtering is correct | DONE & VERIFIED | `filtersAndSorting` | None |
| Availability filtering is correct | DONE & VERIFIED | `lowestPriceIgnoresOutOfStockOffers` | None |
| Freshness filtering is correct | DONE & VERIFIED | `freshnessFilterLooksAtTheOfferAge` | None |
| Combined filters apply to the same offer where required | DONE & VERIFIED | EXISTS on one offer (D26) | None |
| Sorting is deterministic | DONE & VERIFIED | id as last key | None |
| Pagination is correct | DONE & VERIFIED | deep pages checked | None |
| Empty results are handled | DONE & VERIFIED | `unknownCategoryReturnsEmptyPage` | None |
| Invalid page and size values are rejected | PARTIAL | -1 and 100,000 are refused, 2,000,000,000 gives 500 (DEF-7) | Fix DEF-7 |
| Large result sets are bounded | DONE & VERIFIED | at most 50 per page | None |
| Search uses intended indexes | DONE & VERIFIED | see 5.4 | None |
| Search behavior is documented accurately | DONE & VERIFIED | `docs/known-limitations.md`: substring only | None |

**10.2 API contracts.** Where: `/v3/api-docs`

| Requirement | Status | Evidence | Remaining action |
|---|---|---|---|
| APIs use the existing versioning convention | DONE & VERIFIED | all under `/api/v1` | None |
| Request DTO validation works | PARTIAL | quantity 1.5 is saved as 1 without a word (DEF-7) | Fix DEF-7 |
| Response DTOs are consistent | DONE & VERIFIED | Problem Details and `PageResponse` | None |
| Correct HTTP status codes are returned | PARTIAL | DEF-5, DEF-6, DEF-7 give 500 | Fix them |
| Error responses are consistent | DONE & VERIFIED | one handler | None |
| Problem Details are correct | DONE & VERIFIED | 401, 403, 404, 409, 413, 415, 429 checked | None |
| Pagination metadata is correct | DONE & VERIFIED | `CatalogApiIT` | None |
| Internal exceptions are not exposed | DONE & VERIFIED | 500 answers hold no SQL and no stack trace | None |
| Authentication requirements are documented | DONE & VERIFIED | `OpenApiIT`, guest sweep agrees | None |
| Role requirements are documented | DONE & VERIFIED | `docs/api-reference.md` | None |
| Ownership requirements are documented | DONE & VERIFIED | 404 for other people's data, documented | None |
| OpenAPI matches actual endpoints | DONE & VERIFIED | `OpenApiIT` | None |
| No undocumented API behavior is relied upon | IMPLEMENTED — UNVERIFIED | not provable; none seen | None |
| No accidental duplicate API functionality exists | IMPLEMENTED — UNVERIFIED | none seen in 70 operations | None |

## Part 11: Security, authentication and privacy


**11.1 Authentication.** Where: `SecurityConfig`, `AccountService`

| Requirement | Status | Evidence | Remaining action |
|---|---|---|---|
| Password hashing uses an appropriate password encoder | DONE & VERIFIED | BCrypt | None |
| Passwords are never stored in plain text | DONE & VERIFIED | hash only | None |
| Login works | DONE & VERIFIED | `AuthIT` | None |
| Logout works | DONE & VERIFIED | `loginReplacesTheSessionAndLogoutEndsIt` | None |
| Session rotation after login works | DONE & VERIFIED | same test | None |
| Session invalidation works | DONE & VERIFIED | same test | None |
| CSRF protection works | DONE & VERIFIED | `changesWithoutACsrfTokenAreRefused...`; 403 here | None |
| Cookie security attributes are appropriate | DONE & VERIFIED | HttpOnly, SameSite=Lax; Secure on the live site | None |
| Session expiration is correct | IMPLEMENTED — UNVERIFIED | 30 minutes in the settings; not waited for | None |
| Disabled users cannot authenticate | DONE & VERIFIED | `roleChangesAndDisablingApplyToOpenSessions` | None |
| Role changes take effect as intended | DONE & VERIFIED | same test | None |
| Authentication errors do not leak sensitive information | DONE & VERIFIED | `everyFailedLoginLooksTheSame` | None |

**11.2 Authorization.** Where: 70 operations as guest, user, reviewer, partner

| Requirement | Status | Evidence | Remaining action |
|---|---|---|---|
| Guest access is limited to intended public functionality | DONE & VERIFIED | no gap | None |
| User can access only their own lists | DONE & VERIFIED | 404 for a stranger and for an administrator | None |
| User can access only their own optimization runs | DONE & VERIFIED | 404 | None |
| User cannot modify another user's alerts | DONE & VERIFIED | 404 | None |
| Partner can access only assigned sources | DONE & VERIFIED | `PartnerFeedIT.otherSourcesAndTheirJobsLookMissing` | None |
| Reviewer-only operations are protected | DONE & VERIFIED | 403 for user and partner | None |
| Administrator-only operations are protected | DONE & VERIFIED | 403 for all three | None |
| Direct object references cannot bypass ownership checks | DONE & VERIFIED | 10 requests with someone else's ids: all 404 | None |
| IDs supplied by the client are not trusted as proof of ownership | DONE & VERIFIED | same | None |
| Unauthorized operations do not reveal private records | DONE & VERIFIED | 404, the same as for missing ids | None |

**11.3 Web security.** Where: `SecurityConfig`

| Requirement | Status | Evidence | Remaining action |
|---|---|---|---|
| CORS is restrictive and intentional | DONE & VERIFIED | no CORS header is sent, so only the own site can read | None |
| CSRF is configured correctly | DONE & VERIFIED | see 11.1 | None |
| Input validation is comprehensive | PARTIAL | DEF-7 | Fix DEF-7 |
| SQL injection is prevented | DONE & VERIFIED | bound parameters; `' OR 1=1--` finds nothing | None |
| XSS risks are controlled | DONE & VERIFIED | React escapes; no raw HTML; strict content policy | None |
| CSV formula injection is controlled | DONE & VERIFIED | `CsvWriterTest` | None |
| File upload restrictions work | DONE & VERIFIED | 413, encoding and row limit | None |
| Rate limits work | DONE & VERIFIED | see 11.4 | None |
| Sensitive headers are handled correctly | DONE & VERIFIED | nosniff, DENY, no-store | None |
| Security headers are appropriate | DONE & VERIFIED | content policy, referrer policy | None |
| Error messages do not reveal internal implementation | DONE & VERIFIED | see 10.2 | None |
| Actuator endpoints are not unnecessarily public | DONE & VERIFIED | only health and info | None |
| OpenAPI endpoints are exposed intentionally | DONE & VERIFIED | on purpose, documented | None |

**11.4 Rate limiting.** Where: `RateLimitFilter`

| Requirement | Status | Evidence | Remaining action |
|---|---|---|---|
| Verify actual rate-limit behavior | DONE & VERIFIED | 200 requests at once, limit 120: 121 answered, 79 refused | None |
| Verify correct endpoint coverage | PARTIAL | login, search, import, alerts, optimize; product pages are not limited | Accept |
| Verify rejected requests receive appropriate responses | DONE & VERIFIED | 429 with `Retry-After` | None |
| Verify legitimate users are not blocked unexpectedly | PARTIAL | visitors behind one address share a limit; documented | Accept |
| Verify concurrency behavior | DONE & VERIFIED | same test, 20 at once | None |
| Document single-instance limitations | DONE & VERIFIED | `docs/known-limitations.md` | None |
| Do not claim globally coordinated rate limiting | DONE & VERIFIED | says "one instance" | None |

**11.5 Privacy.** Where: `privacy` module

| Requirement | Status | Evidence | Remaining action |
|---|---|---|---|
| User export includes the intended data | DONE & VERIFIED | `AuthIT.theExportHoldsTheCallersData...` | None |
| Account deletion works | DONE & VERIFIED | `deletingTheAccountNeedsThePassword...` | None |
| Ownership data is removed or anonymized correctly | DONE & VERIFIED | `anAccountWithRecordedWorkIsEmptied...` | None |
| Audit records are handled consistently | DONE & VERIFIED | same test | None |
| Related records are not left in an unsafe state | DONE & VERIFIED | same test | None |
| Temporary uploaded files are cleaned up | DONE & VERIFIED | `FileRetentionIT` | None |
| Logs do not expose unnecessary personal information | DONE & VERIFIED | no address or password in 328 log lines of a full session | None |
| Backup retention and deletion limitations are documented | DONE & VERIFIED | `docs/backup.md` | None |

## Part 12: Redis and caching


**Redis.** Where: `SharedCache`

| Requirement | Status | Evidence | Remaining action |
|---|---|---|---|
| Cache-aside behavior is correct | DONE & VERIFIED | `SharedCacheTest` | None |
| Cache key naming is consistent | DONE & VERIFIED | `nexora:v1:...` | None |
| TTL is appropriate | DONE & VERIFIED | 60 s | None |
| Cache values are safe to serialize | DONE & VERIFIED | `unreadableEntryIsReplaced` | None |
| Cache misses fall back to PostgreSQL | DONE & VERIFIED | `missIsLoadedAndStored...` | None |
| Redis timeouts do not break core functionality | DONE & VERIFIED | 0.03 s after Redis was stopped | None |
| Redis outage fallback works | DONE & VERIFIED | down at start, and stopped later: 200 | None |
| Redis recovery works | DONE & VERIFIED | used again after it returned | None |
| Cache invalidation works | DONE & VERIFIED | `anImportReplacesTheStoredAnswersAtOnce` | None |
| Generation-based invalidation is correct | DONE & VERIFIED | same test | None |
| Concurrent invalidation is safe | IMPLEMENTED — UNVERIFIED | by reading; no test with imports and readers at once | Optional |
| Cached data cannot leak across users | DONE & VERIFIED | only public pages are stored | None |
| Cache does not become the source of truth | DONE & VERIFIED | PostgreSQL only | None |
| Stale cache behavior is documented | DONE & VERIFIED | `docs/known-limitations.md` | None |
| Redis connection configuration is safe | DONE & VERIFIED | password is not printed | None |
| Cache performance claims are reproducible | DONE & VERIFIED | `CacheTest.java`; not repeated in this audit | None |

## Part 13: Price alerts and existing supporting features


**13.1 Price alerts.** Where: `alerts` module

| Requirement | Status | Evidence | Remaining action |
|---|---|---|---|
| Alert creation works | DONE & VERIFIED | `PriceAlertIT` | None |
| Alert update works | DONE & VERIFIED | `pausingAndResuming...` | None |
| Alert deletion works | IMPLEMENTED — UNVERIFIED | owner check tested; deletion itself by reading | None |
| Target-price alerts work | DONE & VERIFIED | `notifiesOncePerDrop...` | None |
| Percentage-drop alerts work | DONE & VERIFIED | `percentDropNeedsAPriceToStartFrom...` | None |
| Baseline price is stored correctly | DONE & VERIFIED | same test | None |
| Alert evaluation uses eligible offers | DONE & VERIFIED | `onlyUsableOffersCount` | None |
| Stale prices are ignored as intended | DONE & VERIFIED | same test | None |
| Duplicate notifications are prevented | DONE & VERIFIED | `parallelImportsNotifyOnce` | None |
| Repeated failures are recorded | DONE & VERIFIED | `aFailingAlertDoesNotLoseThePrice` | None |
| Failed checks can be retried | DONE & VERIFIED | `aCheckThatKeepsFailingIsGivenUp` | None |
| Ownership restrictions work | DONE & VERIFIED | `...ArePrivateToTheirOwner` | None |
| Concurrent evaluation is safe | DONE & VERIFIED | `parallelImportsNotifyOnce` | None |
| Notification limitations are accurately documented | DONE & VERIFIED | `docs/known-limitations.md` | None |

**13.2 Administration and audit.** Where: admin pages and API

| Requirement | Status | Evidence | Remaining action |
|---|---|---|---|
| Admin source management works | DONE & VERIFIED | `pausedSourceRefusesImports...` | None |
| Role changes work | DONE & VERIFIED | `UserAdminIT` | None |
| Category administration works | DONE & VERIFIED | `CatalogAdminIT` | None |
| Match review administration works | DONE & VERIFIED | `ReviewAuditIT` | None |
| Ingestion administration works | DONE & VERIFIED | used in this audit | None |
| Audit events are recorded | DONE & VERIFIED | `creatingASourceIsAudited` and others | None |
| Audit actors are correct | DONE & VERIFIED | `decisionIsAuditedWithActorAndDetails` | None |
| Audit timestamps are correct | DONE & VERIFIED | `Clock`, UTC | None |
| Audit history is readable | DONE & VERIFIED | page opened, no error | None |
| Unauthorized users cannot access audit data | DONE & VERIFIED | 403 in the role sweep | None |
| Known audit coverage limitations are documented | DONE & VERIFIED | `docs/known-limitations.md` | None |

**13.3 Mandi integration.** Where: `mandi` module

| Requirement | Status | Evidence | Remaining action |
|---|---|---|---|
| API client works | DONE & VERIFIED | live site read 17,280 rows today | None |
| API key is configured outside source control | DONE & VERIFIED | Render setting; not in Git (searched) | None |
| Pagination works | DONE & VERIFIED | `savesEveryPageRejectsBadRows...` | None |
| Duplicate rows are handled | DONE & VERIFIED | `readsAgainWhenRepeatedRowsHideAnotherOne` | None |
| Invalid records are rejected | DONE & VERIFIED | 58 rows refused today | None |
| Date validation works | DONE & VERIFIED | `MandiPriceTest.rejects` | None |
| Price validation works | DONE & VERIFIED | same test | None |
| Unit assumptions are documented | DONE & VERIFIED | `docs/data-sources.md` | None |
| Source attribution is visible | DONE & VERIFIED | shown on the page | None |
| Missing daily data is handled | DONE & VERIFIED | `doesNotShowADayWithOnlyAFewPrices` | None |
| Scheduled refresh is reliable | PARTIAL | 22, 23 and 24 December are there, but three wake-up runs failed on 23 December with 502 from the host | Watch it |
| Failed refreshes are observable | PARTIAL | visible as a failed GitHub run and in the log; no message is sent | Accept |
| Mandi wholesale data remains separate from retail optimizer prices | DONE & VERIFIED | own tables, no link to the optimizer | None |
| No claim suggests it represents live consumer retail prices | DONE & VERIFIED | labelled on the page and in the README | None |

## Part 14: Frontend quality


**14.1 Code quality.** Where: `frontend/src`

| Requirement | Status | Evidence | Remaining action |
|---|---|---|---|
| TypeScript strictness is appropriate | DONE & VERIFIED | strict: a test file with a null error was refused | None |
| No unnecessary `any` | DONE & VERIFIED | searched: none | None |
| No unused components | DONE & VERIFIED | unused code fails the build | None |
| No duplicated business logic | IMPLEMENTED — UNVERIFIED | none seen | None |
| API calls are centralized appropriately | DONE & VERIFIED | all calls in `api.ts` | None |
| Error handling is consistent | DONE & VERIFIED | `LoadError` | None |
| State handling is predictable | IMPLEMENTED — UNVERIFIED | by reading | None |
| No unnecessary re-rendering | IMPLEMENTED — UNVERIFIED | not measured | None |
| No console errors | DONE & VERIFIED | 18 addresses, desktop and phone: only the 404 of a missing product | None |
| No broken routes | DONE & VERIFIED | unknown address opens the start page | None |
| No hard-coded secrets | DONE & VERIFIED | searched | None |
| No accidental exposure of internal API data | DONE & VERIFIED | only documented fields | None |

**14.2 User experience.** Where: 18 addresses at 1440 and 390 pixels, axe-core

| Requirement | Status | Evidence | Remaining action |
|---|---|---|---|
| Home page | DONE & VERIFIED | opened, total shown | None |
| Product catalog | DONE & VERIFIED | opened, searched | None |
| Product detail | DONE & VERIFIED | opened | None |
| Price history | IMPLEMENTED — UNVERIFIED | opened as part of the product page; chart not judged | None |
| Shopping lists | DONE & VERIFIED | list made, product added | None |
| Optimization comparison | DEFECT | DEF-1 is visible here | Fix DEF-1 |
| Login and registration | PARTIAL | login works; the registration form was not filled in | Browser test |
| User profile | DONE & VERIFIED | opened | None |
| Price alerts | DONE & VERIFIED | opened | None |
| Following products | DONE & VERIFIED | opened | None |
| CSV import | DONE & VERIFIED | opened; upload tested through the API | None |
| Partner feeds | IMPLEMENTED — UNVERIFIED | only the partner API was used | Browser test |
| Match review | DONE & VERIFIED | opened | None |
| Admin management | DONE & VERIFIED | sources, categories, users, audit opened | None |
| Government prices | DONE & VERIFIED | opened, "Real data" label | None |
| Loading state | DONE & VERIFIED | text while loading | None |
| Empty state | IMPLEMENTED — UNVERIFIED | text exists; the check read the page too early | Browser test |
| Error state | PARTIAL | message and button; the text names NEXORA_API_URL, which means nothing to a visitor (DEF-8) | Fix DEF-8 |
| Retry behavior where appropriate | DONE & VERIFIED | "Try again" | None |
| Validation feedback | IMPLEMENTED — UNVERIFIED | by reading | None |
| Responsive layout | DONE & VERIFIED | no sideways scrolling | None |
| Keyboard navigation | IMPLEMENTED — UNVERIFIED | checked by hand on 2026-12-22; not repeated | None |
| Accessible labels | DONE & VERIFIED | axe-core: no violation (WCAG 2 A and AA) | None |
| Correct formatting of prices | DONE & VERIFIED | rupees everywhere | None |
| No misleading sample-data claims | DONE & VERIFIED | "Sample data" on every page | None |
| No broken navigation | DONE & VERIFIED | links and menu work | None |
| No overflow on smaller screens | DONE & VERIFIED | 0 pixels too wide on all 18 | None |

**14.3 Browser-based testing.** Where: no browser test exists in the repository; every line below was run by hand in this audit with Playwright

| Requirement | Status | Evidence | Remaining action |
|---|---|---|---|
| Application opens | MISSING | works by hand | Add test |
| Home page loads | MISSING | works by hand | Add test |
| Demo journey works | MISSING | works by hand | Add test |
| Product search works | MISSING | works by hand | Add test |
| Product detail opens | MISSING | works by hand | Add test |
| Shopping list can be created | MISSING | works by hand | Add test |
| Optimization result is displayed | MISSING | works by hand | Add test |
| Error states are displayed correctly | MISSING | works by hand, five pages | Add test |
| Authentication flow works | MISSING | login, logout and lost session work by hand | Add test |
| Restricted pages are protected | MISSING | works by hand | Add test |
| No critical browser console errors | MISSING | none seen by hand | Add test |

## Part 15: Testing strategy


**15.1 Unit tests.** Where: `backend/src/test`

| Requirement | Status | Evidence | Remaining action |
|---|---|---|---|
| Normalization | DONE & VERIFIED | `ProductNormalizerTest`, 15 | None |
| Product matching | DONE & VERIFIED | `ProductMatcherTest`, 17 | None |
| Barcode validation | DONE & VERIFIED | `BarcodeTest` | None |
| Effective cost | DONE & VERIFIED | `EffectiveCostCalculatorTest`, 10 | None |
| Coupons | DONE & VERIFIED | same class | None |
| Shopping optimizer | DONE & VERIFIED | `ShoppingOptimizerTest` | None |
| Freshness | DONE & VERIFIED | `PriceCalculationsTest` | None |
| Price history | DONE & VERIFIED | same class | None |
| Validation | DONE & VERIFIED | `ListingRecordNormalizerTest` | None |
| Security utilities | DONE & VERIFIED | `TokenBucketsTest`; the rest in `AuthIT` | None |
| Domain state transitions | PARTIAL | only through integration tests | None |
| Retry classification | DONE & VERIFIED | `TransientRetryTest` | None |
| Important edge cases | PARTIAL | no test for two imports with different times (DEF-2) or a long list without a simple plan (DEF-1) | Add with the fixes |

**15.2 Repository and integration tests.** Where: `*IT`, PostgreSQL in Testcontainers

| Requirement | Status | Evidence | Remaining action |
|---|---|---|---|
| PostgreSQL repository behavior | DONE & VERIFIED | `CatalogApiIT` and others | None |
| Flyway migrations | DONE & VERIFIED | `MigrationIT` | None |
| Unique constraints | DONE & VERIFIED | import, barcode and product tests | None |
| Transaction rollback | DONE & VERIFIED | `failedRowRollsBackCompletely...` | None |
| Query behavior | DONE & VERIFIED | `QueryCountIT` | None |
| Ingestion | DONE & VERIFIED | `IngestionApiIT`, 13 | None |
| Duplicate imports | DONE & VERIFIED | yes | None |
| Concurrent imports | PARTIAL | same file only; the case of DEF-2 is missing | Add with DEF-2 |
| Matching review | DONE & VERIFIED | `ReviewAuditIT`, `BarcodeIT` | None |
| Optimization persistence | DONE & VERIFIED | `ShoppingListOptimizationIT` | None |
| Alert persistence | DONE & VERIFIED | `PriceAlertIT` | None |
| Privacy export/deletion | DONE & VERIFIED | `AuthIT` | None |
| Redis behavior where applicable | DONE & VERIFIED | `RedisCacheIT` | None |

**15.3 API tests.** Where: MockMvc tests

| Requirement | Status | Evidence | Remaining action |
|---|---|---|---|
| Successful requests | DONE & VERIFIED | yes | None |
| Invalid requests | DONE & VERIFIED | yes | None |
| Missing authentication | DONE & VERIFIED | `accessByRole` | None |
| Insufficient authorization | DONE & VERIFIED | `accessByRole` | None |
| Ownership violations | DONE & VERIFIED | `anotherUsersListAndRunsLookMissing` | None |
| Missing resources | DONE & VERIFIED | yes | None |
| Conflict scenarios | DONE & VERIFIED | yes | None |
| Pagination boundaries | PARTIAL | page 0 and size are tested, a huge page is not (DEF-7) | Add with DEF-7 |
| Rate limits | PARTIAL | search limit only; login limit checked by hand here | Add one case |
| Unexpected failures | PARTIAL | unexpected failures of single rows yes, a database outage no | Add with DEF-4, DEF-5 |

**15.4 Test quality.** Where: `backend/src/test`

| Requirement | Status | Evidence | Remaining action |
|---|---|---|---|
| No flaky tests | IMPLEMENTED — UNVERIFIED | passed once here and in the last 8 CI runs; a Kafka test was flaky before and is gone | None |
| No ignored tests without explanation | DONE & VERIFIED | no disabled test (searched) | None |
| No meaningless assertions | IMPLEMENTED — UNVERIFIED | not judged for each test | None |
| No tests dependent on execution order | IMPLEMENTED — UNVERIFIED | not run in random order | None |
| Fixed clocks used for time-sensitive logic | DONE & VERIFIED | fixed clock; four tests also wait for real time | None |
| Deterministic random seeds used | DONE & VERIFIED | yes | None |
| Test data is isolated | DONE & VERIFIED | each class cleans up | None |
| Tests clean up correctly | DONE & VERIFIED | same | None |
| Integration tests exercise real database behavior | DONE & VERIFIED | real PostgreSQL 16 | None |
| Coverage reports are accurate | DONE & VERIFIED | 95.0 % and 85.6 %, same as documented | None |

## Part 16: Performance and scalability


**16.1 API performance.** Where: `docs/performance`, 4 cores, 15 GB, database 256 MB, app 384 MB heap

| Requirement | Status | Evidence | Remaining action |
|---|---|---|---|
| Catalog search | DONE & VERIFIED | p50 9, p95 16 ms with one user | None |
| Listing search | DONE & VERIFIED | p50 8, p95 13 ms | None |
| Product detail | DONE & VERIFIED | p50 7, p95 11 ms | None |
| Price history | DONE & VERIFIED | p50 10, p95 16 ms | None |
| Shopping-list retrieval | IMPLEMENTED — UNVERIFIED | not measured on its own | Add to the load test |
| Optimization | DONE & VERIFIED | p50 26, p95 39 ms (4 items); 9 items: 667 and 697 ms | None |
| Ingestion | DONE & VERIFIED | 113 rows/s new, 224 rows/s new prices, 646 rows/s repeated | None |
| Admin review queue | DONE & VERIFIED | median 9 ms | None |

**16.2 Load behavior.** Where: `LoadTest.java`, 11 s per step

| Requirement | Status | Evidence | Remaining action |
|---|---|---|---|
| Test low concurrency | PARTIAL | 88 requests/s, p95 27 ms, no failure; the tool in the repository no longer runs (DEF-8) | Fix DEF-8 |
| Test moderate concurrency | DONE & VERIFIED | 10 users: 424 requests/s, p95 48 ms | None |
| Test higher concurrency within available hardware | DONE & VERIFIED | 100 users: 567 requests/s, p95 372 ms, no failure | None |
| Test concurrent reads and writes | DONE & VERIFIED | a tenth of the requests write | None |
| Test database connection limits | DONE & VERIFIED | 5 in use, 95 waiting, no timeout | None |
| Test optimizer under concurrent requests | DONE & VERIFIED | 8 at once with 9 items: median 1.5 s, slowest 2.3 s | None |
| Test ingestion while normal users access the catalog | IMPLEMENTED — UNVERIFIED | measured on 2026-12-22, not repeated | None |
| Test behavior when a dependency becomes slow | DEFECT | DEF-5: a dead database blocks every request for 30 s | Fix DEF-5 |
| Identify saturation points | DONE & VERIFIED | about 500 requests/s; more users only wait longer | None |
| Document bottlenecks | DONE & VERIFIED | processor first, then the queue for 5 connections | None |

## Part 17: Observability and failure handling


**17.1 Logs.** Where: application log

| Requirement | Status | Evidence | Remaining action |
|---|---|---|---|
| Structured logging works | IMPLEMENTED — UNVERIFIED | setting exists; not switched on here | None |
| Request IDs are present | DONE & VERIFIED | in the log lines and as `X-Request-Id` | None |
| Ingestion job IDs are present | DONE & VERIFIED | yes | None |
| Errors contain useful context | DONE & VERIFIED | yes | None |
| Sensitive information is excluded | DONE & VERIFIED | see 11.5 | None |
| Logs are not excessively noisy | DONE & VERIFIED | 328 lines for a full test session | None |
| Log levels are appropriate | IMPLEMENTED — UNVERIFIED | by reading | None |

**17.2 Metrics.** Where: `/actuator/metrics`

| Requirement | Status | Evidence | Remaining action |
|---|---|---|---|
| API requests | DONE & VERIFIED | `http.server.requests` | None |
| API latency | DONE & VERIFIED | same, with buckets | None |
| Ingestion jobs | DONE & VERIFIED | `nexora.ingestion.duration` | None |
| Ingestion failures | DONE & VERIFIED | same, by status | None |
| Rows imported | DONE & VERIFIED | `nexora.ingestion.rows` | None |
| Matching outcomes | DONE & VERIFIED | `nexora.matching.decisions` | None |
| Review queue | DONE & VERIFIED | `nexora.matching.review.backlog` | None |
| Stale prices | DONE & VERIFIED | `nexora.listings.stale` | None |
| Cache hits and misses | DONE & VERIFIED | `nexora.cache.requests` | None |
| Cache failures | DONE & VERIFIED | `nexora.cache.failures` | None |
| Optimization runtime | DONE & VERIFIED | `nexora.optimization.duration` | None |
| Optimization search size | MISSING | only in the log and in the stored run; skipped searches are not counted | Add with DEF-1 |
| Alert evaluation failures | DONE & VERIFIED | `nexora.alerts.failures` | None |

**17.3 Health and readiness.** Where: `/actuator/health`

| Requirement | Status | Evidence | Remaining action |
|---|---|---|---|
| Liveness behavior is correct | DONE & VERIFIED | UP while the database was away | None |
| Readiness behavior is correct | PARTIAL | `/actuator/health` turns to 503, which Render and Docker use; the separate readiness address stays UP without a database | Add the database to it with DEF-5 |
| Database health is correct | PARTIAL | right answer, but only after 30 s (DEF-5) | Fix DEF-5 |
| Optional Redis health does not incorrectly make core functionality unavailable | DONE & VERIFIED | UP without Redis | None |
| Mandi source failures are distinguishable from application failures | DONE & VERIFIED | own error text and `lastFetch` | None |
| Health endpoints do not expose sensitive details | DONE & VERIFIED | only UP or DOWN | None |

**17.4 Failure drills.** Where: `docs/failure-drills.md`

| Requirement | Status | Evidence | Remaining action |
|---|---|---|---|
| PostgreSQL unavailable | DEFECT | DEF-4, DEF-5; pages came back 5 s after the database | Fix and add a drill |
| Redis unavailable | DONE & VERIFIED | stopped, started and missing at start | None |
| External source unavailable | DONE & VERIFIED | `aSourceThatStaysDown...` | None |
| Source rate-limited | DONE & VERIFIED | same class | None |
| Malformed CSV | DONE & VERIFIED | see 6.1 | None |
| Interrupted import | DONE & VERIFIED | `kill -9`, then retry: all rows there | None |
| Failed database write | DONE & VERIFIED | see 6.3 | None |
| Failed alert evaluation | DONE & VERIFIED | see 13.1 | None |
| Concurrent review conflict | DONE & VERIFIED | see 5.3 | None |
| Stale price | DONE & VERIFIED | see 8.2 | None |
| No available offer | DONE & VERIFIED | `productWithoutAnyOffer...` | None |
| Deployment restart | DONE & VERIFIED | SIGTERM test | None |
| Expired session | DONE & VERIFIED | browser: login form appears | None |
| Invalid credentials | DONE & VERIFIED | `everyFailedLoginLooksTheSame` | None |

## Part 18: Docker, ci/cd and deployment


**18.1 Docker.** Where: `Dockerfile`, `docker-compose.yml`; checked through the CI job `image` of `c5f9f22`, because this machine cannot reach the Alpine servers

| Requirement | Status | Evidence | Remaining action |
|---|---|---|---|
| Dockerfile builds successfully | DONE & VERIFIED | green | None |
| Multi-stage build is appropriate | DONE & VERIFIED | three stages | None |
| Runtime image is appropriately small | IMPLEMENTED — UNVERIFIED | size not measured here | None |
| Application runs as a non-root user | DONE & VERIFIED | CI checks the user | None |
| No secrets are baked into the image | DONE & VERIFIED | none in the files | None |
| Health checks work | DONE & VERIFIED | `--wait` in CI | None |
| Container shutdown is graceful | PARTIAL | seen without the container | None |
| PostgreSQL health checks work | DONE & VERIFIED | `--wait` in CI | None |
| Optional Redis profile works | DONE & VERIFIED | CI uses it | None |
| Docker Compose starts required services | DONE & VERIFIED | CI uses it | None |
| Docker Compose stops cleanly | IMPLEMENTED — UNVERIFIED | not run here | None |
| Volumes behave correctly | IMPLEMENTED — UNVERIFIED | not run here | None |
| Application works from a clean environment | DONE & VERIFIED | CI starts empty | None |

**18.2 GitHub Actions.** Where: `ci.yml`, run of `c5f9f22`: 3 of 3 jobs green

| Requirement | Status | Evidence | Remaining action |
|---|---|---|---|
| Backend build | DONE & VERIFIED | yes | None |
| Backend unit tests | DONE & VERIFIED | yes | None |
| Backend integration tests | DONE & VERIFIED | yes | None |
| Frontend lint | DONE & VERIFIED | yes | None |
| Frontend build | DONE & VERIFIED | yes | None |
| Docker build | DONE & VERIFIED | yes | None |
| Container startup | DONE & VERIFIED | yes | None |
| API smoke test | DONE & VERIFIED | `smoke-test.mjs` | None |
| End-to-end smoke journey | DONE & VERIFIED | same, over HTTP; no browser | None |
| Redis-enabled verification | DONE & VERIFIED | yes | None |
| Redis-disabled fallback verification | DONE & VERIFIED | yes | None |
| Test report artifacts | PARTIAL | only if a job fails | None |
| Coverage report | DONE & VERIFIED | yes | None |
| Failure logs | DONE & VERIFIED | yes | None |

**18.3 Deployment.** Where: `render.yaml`, `docs/deployment.md`

| Requirement | Status | Evidence | Remaining action |
|---|---|---|---|
| Environment variables are documented | DONE & VERIFIED | `.env.example` | None |
| Production configuration is separated | DONE & VERIFIED | environment variables | None |
| Secrets are externalized | DONE & VERIFIED | typed in at Render | None |
| Database migrations are safe | PARTIAL | run at start; not undone by a rollback, documented | None |
| Startup behavior is predictable | DONE & VERIFIED | 10 to 18 s here | None |
| Health endpoints work | DONE & VERIFIED | live site answers | None |
| Deployment smoke test passes | IMPLEMENTED — UNVERIFIED | last done after PR 43; only read requests in this audit | None |
| Frontend assets are served correctly | DONE & VERIFIED | start page and pictures | None |
| Free-host sleep behavior is documented | DONE & VERIFIED | README and docs | None |
| Session loss on restart is documented | DONE & VERIFIED | `docs/known-limitations.md` | None |
| Single-instance limitations are documented | DONE & VERIFIED | same | None |
| No automatic backup is claimed if none exists | DONE & VERIFIED | says that nothing makes backups by itself | None |
| Rollback procedure is documented | DONE & VERIFIED | `docs/deployment.md` | None |

**18.4 Backups.** Where: `docs/backup.md`

| Requirement | Status | Evidence | Remaining action |
|---|---|---|---|
| Backup command is correct | DONE & VERIFIED | run here | None |
| Restore command is correct | DONE & VERIFIED | run here into a new database | None |
| Backup file integrity can be checked | DONE & VERIFIED | counts and price sum the same: 27,403 prices | None |
| Backup retention is documented | PARTIAL | advice, no fixed rule | Own decision |
| Recovery assumptions are documented | DONE & VERIFIED | written down | None |
| Sensitive backup files are protected | DONE & VERIFIED | "keep it out of Git" | None |
| Backup and restore have been tested where practical | PARTIAL | tested with test data; a copy of the live database is still missing | Owner makes one copy |

## Part 19: Data sources and data honesty


**19.1 Data provenance.** Where: `docs/data-sources.md`, `sources`

| Requirement | Status | Evidence | Remaining action |
|---|---|---|---|
| Every source has a source type | DONE & VERIFIED | column source_type | None |
| Source permission basis is documented | DONE & VERIFIED | table in the document | None |
| Terms/reference URL is recorded where applicable | DONE & VERIFIED | `terms_reference` | None |
| Synthetic data is labelled | DONE & VERIFIED | API and page | None |
| Real data is traceable | DONE & VERIFIED | source, job and line | None |
| Source timestamps are preserved | DONE & VERIFIED | observed_at | None |
| Fetch timestamps are preserved | DONE & VERIFIED | created_at and job times | None |
| Currency is documented | DONE & VERIFIED | INR | None |
| Units are documented | DONE & VERIFIED | per 100 kg is marked as assumed | None |
| Data freshness is documented | DONE & VERIFIED | 24 hours and 7 days | None |
| Invalid source records are rejected | DONE & VERIFIED | see 6.1 | None |
| No prohibited scraping is introduced | DONE & VERIFIED | none | None |
| No synthetic price is presented as a real market price | DONE & VERIFIED | label on every page | None |

## Part 20: Documentation and portfolio readiness


**20.1 README.** Where: `README.md`

| Requirement | Status | Evidence | Remaining action |
|---|---|---|---|
| Problem statement is clear | DONE & VERIFIED | first line | None |
| Project differentiator is clear | DONE & VERIFIED | table 2,018 / 1,812 / 1,790, confirmed by a test | None |
| Architecture is accurate | DONE & VERIFIED | compared | None |
| Tech stack is accurate | DONE & VERIFIED | versions agree | None |
| Setup instructions work | DONE & VERIFIED | same commands as CI | None |
| Environment variables are documented | DONE & VERIFIED | `.env.example` | None |
| Demo journey is documented | DONE & VERIFIED | `docs/demo.md` | None |
| Sample-data disclaimer is visible | DONE & VERIFIED | yes | None |
| Mandi data is explained accurately | DONE & VERIFIED | yes | None |
| API documentation is linked | DONE & VERIFIED | yes | None |
| Test commands are documented | DONE & VERIFIED | `docs/running.md` | None |
| Performance claims are reproducible | DEFECT | the load test stops with 409 (DEF-8) | Fix DEF-8 |
| Limitations are visible | PARTIAL | says the page tells when the search is skipped; not true for DEF-1 | Fix DEF-1 |
| Screenshots reflect the current version | IMPLEMENTED — UNVERIFIED | start page agrees; others not compared one by one | None |

**20.2 Engineering documentation.** Where: `docs/`

| Requirement | Status | Evidence | Remaining action |
|---|---|---|---|
| Architecture documentation | DONE & VERIFIED | `architecture.md` | None |
| ER diagram | DONE & VERIFIED | `data-model.md` | None |
| API reference | DONE & VERIFIED | `api-reference.md` | None |
| API examples | DONE & VERIFIED | `api-examples.md` | None |
| CSV format | DONE & VERIFIED | `csv-format.md` | None |
| Data-source policy | DONE & VERIFIED | `data-sources.md` | None |
| Ingestion documentation | DONE & VERIFIED | `architecture.md` | None |
| Matching documentation | DONE & VERIFIED | `architecture.md` | None |
| Matching accuracy report | DONE & VERIFIED | `matching-accuracy.md` | None |
| Optimization documentation | DONE & VERIFIED | `architecture.md`, README | None |
| Performance report | PARTIAL | numbers from before "groceries only" | Repeat after DEF-8 |
| Failure drills | PARTIAL | no database outage | Add |
| Security documentation | PARTIAL | spread over three files | One page in Phase 5 |
| Redis documentation | DONE & VERIFIED | `architecture.md`, D43 | None |
| Backup documentation | DONE & VERIFIED | `backup.md` | None |
| Deployment documentation | DONE & VERIFIED | `deployment.md` | None |
| Known limitations | DONE & VERIFIED | `known-limitations.md` | None |
| Architecture decisions | DONE & VERIFIED | `DECISIONS.md` | None |
| Troubleshooting guide | MISSING | no such page | Short page in Phase 5 |

**20.3 Documentation accuracy.** Where: `docs/`

| Requirement | Status | Evidence | Remaining action |
|---|---|---|---|
| No obsolete API descriptions | DONE & VERIFIED | 70 operations compared by `OpenApiIT` | None |
| No outdated dependency versions | DONE & VERIFIED | compared | None |
| No incorrect table counts | DONE & VERIFIED | no number is claimed | None |
| No incorrect test counts | DONE & VERIFIED | 473 and 164 agree | None |
| No stale architecture diagrams | DONE & VERIFIED | compared | None |
| No incorrect performance figures | PARTIAL | cannot be repeated until DEF-8 is fixed | Fix DEF-8 |
| No features claimed that are not implemented | PARTIAL | "8 invented stores", the site has 6 (DEF-8) | Fix DEF-8 |
| No unverified guarantees | PARTIAL | "the page says so" (DEF-1) | Fix DEF-1 |
| No fake live-data claims | DONE & VERIFIED | none | None |

## Part 21: Interview ownership and technical defence


**Architecture.** Where: `docs/audit/INTERVIEW_DEFENCE_GUIDE.md` (does not exist yet)

| Requirement | Status | Evidence | Remaining action |
|---|---|---|---|
| Why did you choose a modular monolith? | MISSING | written in Phase 6, together with the lessons | Phase 6 |
| Why PostgreSQL? | MISSING | written in Phase 6, together with the lessons | Phase 6 |
| Why Flyway? | MISSING | written in Phase 6, together with the lessons | Phase 6 |
| Why is Redis optional? | MISSING | written in Phase 6, together with the lessons | Phase 6 |
| Why did you remove Kafka? | MISSING | written in Phase 6, together with the lessons | Phase 6 |
| How are module boundaries enforced? | MISSING | written in Phase 6, together with the lessons | Phase 6 |
| What would change if traffic increased substantially? | MISSING | written in Phase 6, together with the lessons | Phase 6 |

**Ingestion.** Where: `docs/audit/INTERVIEW_DEFENCE_GUIDE.md` (does not exist yet)

| Requirement | Status | Evidence | Remaining action |
|---|---|---|---|
| How does an import work from upload to persistence? | MISSING | written in Phase 6, together with the lessons | Phase 6 |
| What is idempotency? | MISSING | written in Phase 6, together with the lessons | Phase 6 |
| How do you prevent duplicate price observations? | MISSING | written in Phase 6, together with the lessons | Phase 6 |
| Why is each row processed in its own transaction? | MISSING | written in Phase 6, together with the lessons | Phase 6 |
| What happens when an import crashes? | MISSING | written in Phase 6, together with the lessons | Phase 6 |
| How does retry work? | MISSING | written in Phase 6, together with the lessons | Phase 6 |
| How are permanent and transient errors distinguished? | MISSING | written in Phase 6, together with the lessons | Phase 6 |
| What is `FOR UPDATE SKIP LOCKED` doing? | MISSING | written in Phase 6, together with the lessons | Phase 6 |

**Matching.** Where: `docs/audit/INTERVIEW_DEFENCE_GUIDE.md` (does not exist yet)

| Requirement | Status | Evidence | Remaining action |
|---|---|---|---|
| What is a canonical product? | MISSING | written in Phase 6, together with the lessons | Phase 6 |
| What is a listing? | MISSING | written in Phase 6, together with the lessons | Phase 6 |
| Why are they different entities? | MISSING | written in Phase 6, together with the lessons | Phase 6 |
| How does candidate generation work? | MISSING | written in Phase 6, together with the lessons | Phase 6 |
| How is a match score calculated? | MISSING | written in Phase 6, together with the lessons | Phase 6 |
| Why are identity conflicts excluded? | MISSING | written in Phase 6, together with the lessons | Phase 6 |
| What is precision? | MISSING | written in Phase 6, together with the lessons | Phase 6 |
| What is recall? | MISSING | written in Phase 6, together with the lessons | Phase 6 |
| Why is grocery recall low? | MISSING | written in Phase 6, together with the lessons | Phase 6 |
| Why can a barcode still require review? | MISSING | written in Phase 6, together with the lessons | Phase 6 |
| How do you prevent false-positive matches? | MISSING | written in Phase 6, together with the lessons | Phase 6 |

**Price intelligence.** Where: `docs/audit/INTERVIEW_DEFENCE_GUIDE.md` (does not exist yet)

| Requirement | Status | Evidence | Remaining action |
|---|---|---|---|
| Why preserve every price observation? | MISSING | written in Phase 6, together with the lessons | Phase 6 |
| How is the current price determined? | MISSING | written in Phase 6, together with the lessons | Phase 6 |
| What happens when an old observation arrives? | MISSING | written in Phase 6, together with the lessons | Phase 6 |
| What is freshness? | MISSING | written in Phase 6, together with the lessons | Phase 6 |
| How do you prevent stale prices from misleading the optimizer? | MISSING | written in Phase 6, together with the lessons | Phase 6 |
| Why use BigDecimal? | MISSING | written in Phase 6, together with the lessons | Phase 6 |

**Optimization.** Where: `docs/audit/INTERVIEW_DEFENCE_GUIDE.md` (does not exist yet)

| Requirement | Status | Evidence | Remaining action |
|---|---|---|---|
| Why is the lowest price per item not always the cheapest shopping plan? | MISSING | written in Phase 6, together with the lessons | Phase 6 |
| How is effective cost calculated? | MISSING | written in Phase 6, together with the lessons | Phase 6 |
| How do coupons affect the optimization? | MISSING | written in Phase 6, together with the lessons | Phase 6 |
| What is the complexity of exhaustive assignment search? | MISSING | written in Phase 6, together with the lessons | Phase 6 |
| Why is the search bounded? | MISSING | written in Phase 6, together with the lessons | Phase 6 |
| How is correctness independently verified? | MISSING | written in Phase 6, together with the lessons | Phase 6 |
| Why can the single-store strategy miss a better choice? | MISSING | written in Phase 6, together with the lessons | Phase 6 |
| What happens when the multi-store search is skipped? | MISSING | written in Phase 6, together with the lessons | Phase 6 |
| How would you improve the optimizer without losing correctness? | MISSING | written in Phase 6, together with the lessons | Phase 6 |

**Database and performance.** Where: `docs/audit/INTERVIEW_DEFENCE_GUIDE.md` (does not exist yet)

| Requirement | Status | Evidence | Remaining action |
|---|---|---|---|
| What are the important indexes? | MISSING | written in Phase 6, together with the lessons | Phase 6 |
| How did you use EXPLAIN ANALYZE? | MISSING | written in Phase 6, together with the lessons | Phase 6 |
| What was the slow query? | MISSING | written in Phase 6, together with the lessons | Phase 6 |
| What improved it? | MISSING | written in Phase 6, together with the lessons | Phase 6 |
| How do you avoid N+1 queries? | MISSING | written in Phase 6, together with the lessons | Phase 6 |
| How do you handle concurrent updates? | MISSING | written in Phase 6, together with the lessons | Phase 6 |

**Security and reliability.** Where: `docs/audit/INTERVIEW_DEFENCE_GUIDE.md` (does not exist yet)

| Requirement | Status | Evidence | Remaining action |
|---|---|---|---|
| Why session authentication? | MISSING | written in Phase 6, together with the lessons | Phase 6 |
| How is CSRF handled? | MISSING | written in Phase 6, together with the lessons | Phase 6 |
| How do you prevent IDOR? | MISSING | written in Phase 6, together with the lessons | Phase 6 |
| How are user roles refreshed? | MISSING | written in Phase 6, together with the lessons | Phase 6 |
| What happens when Redis goes down? | MISSING | written in Phase 6, together with the lessons | Phase 6 |
| What happens when PostgreSQL goes down? | MISSING | written in Phase 6, together with the lessons | Phase 6 |
| What are the current single-instance limitations? | MISSING | written in Phase 6, together with the lessons | Phase 6 |

## Part 23: Final release gates


**Gate A — Correctness.** Where: see defects

| Requirement | Status | Evidence | Remaining action |
|---|---|---|---|
| Critical business logic tests pass | DONE & VERIFIED | 637 of 637 | None |
| Optimizer correctness is independently verified | DONE & VERIFIED | 12,879 lists, no difference while the search runs | None |
| Money calculations are correct | DONE & VERIFIED | same | None |
| Matching safeguards work | PARTIAL | no unlike sizes linked; names that hide the difference are | Known limit |
| Database constraints work | DONE & VERIFIED | yes | None |
| Ingestion idempotency works | PARTIAL | yes, but DEF-2 breaks the current price | Fix DEF-2 |
| Ownership and role tests pass | DONE & VERIFIED | yes | None |

**Gate B — Reliability.** Where: see defects

| Requirement | Status | Evidence | Remaining action |
|---|---|---|---|
| Import failure recovery works | PARTIAL | DEF-4 | Fix DEF-4 |
| Retry works | DONE & VERIFIED | yes | None |
| Concurrent operations are safe | DEFECT | DEF-2, DEF-6 | Fix them |
| Redis fallback works | DONE & VERIFIED | yes | None |
| Database failure behavior is documented | MISSING | not documented | Add |
| Failure drills pass | PARTIAL | existing ones pass, a database outage does not | Fix DEF-4, DEF-5 |

**Gate C — Performance.** Where: this audit

| Requirement | Status | Evidence | Remaining action |
|---|---|---|---|
| Relevant queries are measured | DONE & VERIFIED | yes | None |
| Optimizer performance is measured | DONE & VERIFIED | yes | None |
| Ingestion performance is measured | DONE & VERIFIED | yes | None |
| API performance is measured | DONE & VERIFIED | yes | None |
| Benchmark methodology is documented | PARTIAL | documented, tool broken (DEF-8) | Fix DEF-8 |
| No fabricated metrics exist | DONE & VERIFIED | none found | None |

**Gate D — Delivery.** Where: this audit

| Requirement | Status | Evidence | Remaining action |
|---|---|---|---|
| Clean clone works | DONE & VERIFIED | CI | None |
| Clean database migration works | DONE & VERIFIED | yes | None |
| Docker works | DONE & VERIFIED | CI | None |
| CI is green | DONE & VERIFIED | run of `c5f9f22` | None |
| Main user journey works | PARTIAL | yes for short lists, not for long ones (DEF-1) | Fix DEF-1 |
| Deployment smoke test passes where applicable | IMPLEMENTED — UNVERIFIED | last after PR 43 | None |
| Documentation matches the code | PARTIAL | DEF-8 | Fix DEF-8 |

**Gate E — Portfolio credibility.** Where: this audit

| Requirement | Status | Evidence | Remaining action |
|---|---|---|---|
| Project purpose is immediately understandable | DONE & VERIFIED | one sentence and one table | None |
| The whole-cart optimizer is demonstrated | DONE & VERIFIED | start page | None |
| Synthetic and real data are clearly separated | DONE & VERIFIED | yes | None |
| Matching limitations are honest | DONE & VERIFIED | yes | None |
| Known limitations are documented | DONE & VERIFIED | yes | None |
| Architecture decisions are defensible | DONE & VERIFIED | yes | None |
| No fake performance or scale claims exist | DONE & VERIFIED | none found | None |
| The owner can explain important code paths | BLOCKED | only Logapriya can show this; lessons start on 25 December | None |
