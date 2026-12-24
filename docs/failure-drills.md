# Failure drills

What was made to fail, what happened, and what to do. Each one is an automated test that runs in CI; tests ending in `IT` use a real PostgreSQL.

| Failure | What happens | Recovery | Test |
|---|---|---|---|
| Source is slow, unreachable, answers 429 or 5xx | The page is read up to 4 times with growing pauses, or after the time the source asks for | None needed if it recovers. Otherwise the job is `FAILED`, nothing is saved, and **Retry this import** works | `SourceFetchIT.temporaryFailuresAreRetriedWithinTheJob`, `aSourceThatStaysDownFailsTheJobSavesNothingAndCanBeRetriedLater` |
| Bad row in a CSV | Only that row is rejected, with line, code and message; the job is `PARTIALLY_FAILED` | Correct the row and upload the file again | `IngestionApiIT.importIsPartialOnBadRowsAndIdempotentOnRerun` |
| File with a wrong header or encoding | The job is `FAILED` and nothing is saved | Correct the file | `CsvSourceAdapterTest.missingRequiredColumnsFailTheFile`, `anotherEncodingFailsTheFileInsteadOfDamagingTheText` |
| The same feed twice, also at the same time | Every row counts as a duplicate | None needed | `IngestionApiIT.concurrentImportsOfTheSameFileNeverDuplicate` |
| Two imports with different prices for the same listing at the same time | The second waits for the first; the newer price stays, the older one goes to the history | None needed | `IngestionApiIT.anOlderPriceNeverReplacesANewerOneSavedAtTheSameTime` |
| The database refuses a write | That row is rolled back completely, the others stay | Retry the job; only missing rows are written | `IngestionApiIT.failedRowRollsBackCompletelyAndARerunOnlyAddsWhatWasMissing` |
| The database goes away | Pages answer 503 "please try again" within 5 seconds and nobody is logged out | None needed: pages work again within seconds of its return | `DatabaseOutageIT.withoutADatabaseTheAnswerIsTryAgainAndNotAnError` |
| The database goes away during an import | Saved rows stay. The job gets its result as soon as the database is back, without a restart | Retry the job | `IngestionApiIT.aJobWhoseEndCannotBeSavedIsFailedLaterWithoutARestart` |
| The server stops during an import | Saved rows stay; the job is marked `FAILED` at the next start | Retry the job | `IngestionApiIT.interruptedJobIsFailedAtStartupAndCanBeRetried` |
| Checking a price alert fails | The price is saved; the failure is stored with its reason | Checked again every minute, five times at most | `PriceAlertIT.aFailingAlertDoesNotLoseThePrice`, `aCheckThatKeepsFailingIsGivenUp` |
| A wrong file is waiting in the queue | **Cancel this import** removes it before it starts | Upload the right one | `IngestionApiIT.aWaitingJobCanBeCancelledOnceAndNeverRuns` |
| A listing was matched to the wrong product | A reviewer moves it; both products' alerts are checked again | None needed | `IngestionApiIT.aWrongMatchCanBeMovedToAnotherProduct` |
| Unclear match | The listing waits in the review queue and is not on the product page | A reviewer decides | `IngestionApiIT.variantsAreMatchedConservatively` |
| Two reviewers decide at once | The first wins, the second gets 409 | Reload | `ReviewAuditIT.onlyOneOfTwoSimultaneousDecisionsWins` |
| Two administrators rename one category | The first wins, the second gets 409 with the current name | Rename again | `CatalogAdminIT.ofTwoRenamesAtTheSameMomentTheSecondIsRefused` |
| Old prices | Marked aging or stale; alerts ignore stale prices; a comparison warns or leaves them out | Import newer prices | `PriceCalculationsTest.freshnessWindows`, `ShoppingOptimizerTest.staleOffersCanBeExcluded` |
| No shop can supply the list | The run is `INFEASIBLE` and names the item | Change the list | `ShoppingListOptimizationIT.productWithoutAnyOfferIsStoredAsAnInfeasibleRunThatNamesIt` |
| Redis is down or hangs | Pages come from PostgreSQL and are as slow as without a cache; imports go on; the health check stays UP | None needed: asked again every 10 s | `RedisCacheIT.whenRedisStopsAnsweringPagesAndImportsWorkWithoutIt` |
