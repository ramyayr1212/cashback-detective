# Stage 5 · Performance and reliability testing

Cashback Detective · Milestone 5.4 · December 4, 2026

This local benchmark used the packaged Spring Boot JAR, Java 21, PostgreSQL 17.12 in Docker Desktop and Google Chrome 158.0.8127.108. The host was an Apple M5 MacBook Air (Mac17,3), 10 CPU cores, 24 GB RAM, arm64, macOS 27.0.1. The application and database listened on loopback. Test data, sessions and database schema were disposable. No hosted deployment or concurrent-user capacity test was run.

Reviewed [requirements](01-understand.md), [architecture](architecture.md), [financial QA](05-testing.md), [security QA](05-security-testing.md) and [accessibility QA](05-accessibility-testing.md). The existing design sets strict statement and reconciliation input bounds. The targets below are proposals for a future hosted deployment.

## Method and data

Generate the benchmark fixtures with `python3 fixtures/synthetic/performance/generate.py /tmp/cashback-performance-fixtures`. Each CSV contains February purchases of ₹100 and one March cashback credit of ₹10. The approved test-only synthetic policy earns 2% on eligible purchases and has a ₹25,000 cap. For each measured card, one purchase was subsequently given a ₹20 user-entered refund expectation with a known deadline and zero refund credits. The coverage declaration spans the earning and settlement windows. No Flipkart Axis Bank terms were involved.

- Startup is process launch to the first successful session HTTP response, sampled with a short polling interval.
- API timing is client wall-clock through the response body on loopback, including response transfer. Read medians use 15 calls after two warm-up requests. Upload receipt, time from receipt to terminal parser status and confirmation are logged separately. The receipt-to-preview interval includes scheduling, parse, database writes and polling. A separate parser-only sample uses the production CSV parser directly.
- The browser measures authenticated navigation from Statements to the populated dashboard in five warm Chrome visits per supported size. This includes Playwright scheduling and renderer work.
- Reconciliation measurements use one fresh cashback-only run and a subsequent run including the refund expectation. The API calculates both subjects together when refunds are present, so the latter timing is for the combined run. Refund list latency is measured separately. No refund-only API timing is inferred by subtraction.
- The large fixture is rejected as a single 10,000-row file at the hard 1,000-row parser limit, despite fitting the byte limit. Ten valid 1,000-row chunks import into one card. Calculations are verified at the 5,000-fact checkpoint. A 10,000-fact run must fail with `RECONCILIATION_INPUT_LIMIT`. The dashboard then shows no current publication for that card after additional imports, with no partial findings.

| Transactions | Expected cashback | Credited | Potential gap | Expected refund / credited |
| ---: | ---: | ---: | ---: | ---: |
| 100 | ₹198.00 | ₹10.00 | ₹188.00 | ₹20.00 / ₹0.00 |
| 1,000 | ₹1,998.00 | ₹10.00 | ₹1,988.00 | ₹20.00 / ₹0.00 |
| 5,000 | ₹9,990.00 | ₹50.00 | ₹9,940.00 | ₹20.00 / ₹0.00 |
| 10,000 | Run rejected by limit | — | No publication | — |

The cashback amounts were checked from purchase counts × ₹2 and the independent sums of ₹10 credits. The refund deadline had passed, so the known ₹20 gap remained a potential discrepancy. The incomplete-coverage control produced `INSUFFICIENT_INFORMATION`.

## Database review

PostgreSQL showed a sequential scan during the per-row overlap check, touching 477 shared buffers for the referenced-row miss in the baseline schema. Confirmation calls this lookup for each row. Migration V5 adds a partial index on the confirmed row footprint. The SQL uses an explicit `issuer_reference is null` predicate for lookups where the incoming row has a reference. The unreferenced path still checks matches regardless of the prior row's reference. Regression tests verify both forms still require a distinct decision, and verify rollback of an earlier inserted row on a later reference conflict.

The bounded reconciliation query used one application SQL call, with PostgreSQL making 10,000 indexed latest-revision lookups in the baseline plan. The query took 9.224 ms in that observed plan. List endpoints use UUID cursor pagination with up to 100 items per page, and the measured 25-row ledger page stayed small. The browser still fetches one paged result feed per published run in batches of six. Broad dashboard and refund reads also materialize detailed findings. These add work as history grows. Retain the input and pagination limits pending representative multi-cycle data and hosted benchmarks. No new queue or cache was introduced.

## Reliability checks

| Scenario | Observed behavior |
| --- | --- |
| Same request key and identical snapshot under a new key | Existing run IDs returned without duplicate publications. Two simultaneous same-key requests also returned the same run. |
| Simultaneous duplicate uploads | Two clients uploaded identical bytes. One received 202 and the other 200, both referencing one statement. |
| Interrupted upload | Closed a local socket halfway through a small request body. The statement list and existing totals stayed unchanged. |
| Confirmation rollback | A valid first row preceded a conflicting reference. Confirmation returned 409, the statement stayed in preview, the prior ledger count and publication stayed intact, and the first row link rolled back in the integration test. |
| Invalid and incomplete input | Invalid CSV failed with zero rows. A confirmed statement with incomplete coverage produced insufficient information. |
| Restart | A fresh Java process reconnected to the same disposable schema and returned the same published totals after login. |
| Database unavailability and recovery | Closed a dedicated loopback relay between the test app and PostgreSQL, leaving the shared Docker service untouched. API returned a sanitized 503. Restoring the relay restored the same results without another application restart. |

## Measured results after V5

All times below are local wall-clock milliseconds, rounded where indicated. The Docker VM reported 10 CPUs and 8,319,438,848 bytes of RAM. Java was Eclipse Temurin 21.0.13.1.

| Supported dataset | Enqueue / preview / confirm, one upload | CSV parse only median (15) | Fresh cashback run (1) | Combined cashback and refund run (1) | Dashboard API median / maximum (15) | Refund list median (15) | Ledger API median (15) | Chrome dashboard median / maximum (5) |
| ---: | ---: | ---: | ---: | ---: | ---: | ---: | ---: | ---: |
| 100 | 17.91 / 361.74 / 138.95 | 1.390 | 31.67 | 11.52 | 3.09 / 4.47 | 3.17 | 2.26 | 103 / 106 |
| 1,000 | 10.58 / 510.04 / 886.69 | 3.926 | 28.75 | 26.57 | 6.78 / 10.24 | 6.46 | 1.38 | 104 / 113 |
| 5,000 | Five 1,000-row chunks | 1,000-row sample above | 87.27 | 79.21 | 23.03 / 25.03 | 24.90 | 1.27 | 204 / 221 |

The cashback-only run precedes the combined run, so JVM warm-up and caching can make the second sample faster. Replay of the existing request key took 4.05, 4.96 and 8.29 ms for 100, 1,000 and 5,000 rows, respectively. A fresh key for the unchanged snapshot took 8.06, 9.81 and 22.45 ms.

- **10,000 rows.** The 780,054-byte single file failed within 177.69 ms from receipt to observed parser failure, with zero staged rows. Parser-only median to reject at the row limit was 4.562 ms (15 samples). The ten accepted chunks totaled 10,000 confirmed transactions. Median enqueue, receipt-to-preview and confirmation across those chunks were 4.13, 914.11 and 806.04 ms. Their phase timings summed to 17.00 seconds across sequential uploads, excluding time spent measuring the 5,000-fact checkpoint. The guarded 10,000-fact reconciliation returned 422 in 18.76 ms. The unpublished dashboard read at this size had a median of 1.07 ms across 15 calls.
- **Index impact.** Median confirmation across the ten equal chunks went from 1,147.61 ms to 806.04 ms (about 30% lower). The tenth confirmation went from 1,423.04 to 802.03 ms. The post-migration overlap plan used the new index with 3 shared buffer hits and 0.014 ms execution time. The baseline plan had 477 hits and 1.353 ms. This was one before/after plan comparison and one batch trial per version. Queue wait varied between trials, so the index comparison is based on the confirmation phase.
- **Startup and memory.** First launch and restart reached the session endpoint in 1.509 and 1.500 seconds. The Java process RSS was 304,256 KiB at readiness and 445,776 KiB after the datasets. G1 heap used was 88,127 and 64,430 KiB at those snapshots, with 233,472 and 241,664 KiB committed. These are process snapshots rather than peak memory or a leak test.
- **Artifact sizes.** The executable JAR was 53,372,541 bytes. JavaScript was 310,887 bytes raw and 92,321 bytes with gzip level 9. CSS was 20,856 bytes raw and 5,814 bytes gzipped.
- **Recovery.** The outage produced a 503 with `DATA_UNAVAILABLE` in 10.16 ms. The first successful read came 226.41 ms after the relay was ready. The app returned the same published totals. This measured a single connection interruption with the database process still running.

## Regression verification

| Suite | Passed | Failed | Skipped |
| --- | ---: | ---: | ---: |
| Complete PostgreSQL backend | 62 | 0 | 0 |
| Packaged Chrome | 17 | 0 | 0 |
| Packaged Firefox | 17 | 0 | 0 |
| Packaged WebKit | 17 | 0 | 0 |
| Vite Chrome | 15 | 0 | 0 |
| **Total test executions** | **128** | **0** | **0** |

Executed the clean production build with `CASHBACK_RUN_DB_TESTS=1 scripts/with-java21 ./mvnw -B -ntp -Pproduction clean verify`, frontend lint, and the [packaged matrix and Vite tests](05-accessibility-testing.md). The Maven production build includes frontend type checking. The benchmark and regression suites used temporary `caffeinate -i` protection, with limits of 210 seconds per benchmark, 30 seconds for the parser probe, 240 seconds for the build, and 150 seconds per browser suite. All suites exited successfully. The browser harness then hit an OS-protected Firefox scratch-directory cleanup error. The test server and schema had already been removed. The disposable credential and quarantine files were removed separately. No security settings were changed.

## Proposed production targets

| Measure | Target to validate on the chosen host |
| --- | --- |
| Readiness | Within 10 seconds with a ready database |
| Dashboard and typical read APIs | Browser p95 under 1.5 seconds and API p95 under 300 ms |
| Supported CSV import | 1,000 rows previewed within 5 seconds and confirmed within 3 seconds at p95 |
| Reconciliation | 5,000 facts with typical refund workload within 2 seconds at p95 |
| Database recovery | Bounded sanitized errors during failure, with consistent published results after recovery |
| Memory | Measure peak RSS, heap and GC under representative data and concurrent accounts before setting memory limits |

There is no production throughput or capacity estimate from this run. Large PDF and XLSX timings, long multi-cycle histories, sustained concurrency, database-process failover, and peak memory were outside the measured workload. The current input limits still apply. The [security and privacy release gates](05-security-testing.md) remain open.
