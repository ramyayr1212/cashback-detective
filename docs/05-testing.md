# Stage 5 · Functional and financial accuracy testing

Cashback Detective · Milestone 5.1 · December 4, 2026

This is a QA checkpoint for the approved local synthetic scope. Reviewed [requirements](01-understand.md), [release plan](02-plan.md), [architecture](architecture.md), [API](api-design.md), [reconciliation design](reconciliation-engine.md), [Stage 4 traceability](04-traceability.md) and [Stage 4 closure](04-completion.md). Stage 4's six verified requirements remain regression-covered. The ten partial requirements retain their gaps unless the evidence below explicitly closes one.

## Requirements gap priorities

Critical gaps block the associated use. High gaps threaten the approved competition scope. Medium gaps affect completeness or breadth. Low gaps may follow the submission. The submission column distinguishes an approved MVP requirement from a capability needed only for an issuer-specific claim or private-data hosting.

| Requirement | Priority | Remaining gap and submission decision |
| --- | --- | --- |
| F01 · Import | High | Verify a representative issuer statement layout before claiming real Flipkart Axis Bank compatibility. The synthetic three-format scope can be submitted with the supported schemas disclosed. |
| F03 · Rule versions | High | Obtain source-backed issuer terms and verify periods before enabling issuer calculations. Keep the unverified policy state explicit for a synthetic submission. |
| F04 · Eligibility math | High | Issuer-specific date bases, working-day rules, cap scopes and reversal policy require verified terms and separate acceptance cases. Keep the synthetic policy scope explicit. |
| F08 · Dashboard | Medium | Status filtering is on the findings page. A direct dashboard filter remains open. Multi-currency views are low priority outside the approved INR focus. |
| F09 · Complaint and report | High | Downloadable report is an approved MVP deliverable. Complete it before claiming the full planned submission scope, or obtain an explicit scope decision. |
| F10 · Reconciliation jobs | High | Monthly scheduling, durable job status and its retry evidence are approved MVP deliverables. Complete them or obtain an explicit scope decision before submission. |
| N01 · Confidentiality | Critical for real-data hosting | Hosted TLS, encrypted storage and backups, retention and whole-account deletion need verification before accepting real documents outside local development. The submission should use synthetic data only and disclose the gap. |
| N02 · Upload safety | High for real-data hosting | Stronger parser isolation, abuse controls and wider malformed input coverage are open. Disable real uploads on any public demo until those controls are verified. |
| N04 · Accessibility | Medium | Complete a keyboard walkthrough of the competition workflow and document issues before submission. Add full screen-reader and broader cross-browser coverage before claiming accessibility conformance. |
| N05 · Operations and evidence | High | Add clean-checkout CI for the locked build and main test suites before submission. A release rehearsal and evidence checklist are necessary. Application container packaging is low priority for a local JAR submission. Backup restoration, load testing and hosted operations remain open. |

Submission gates for the synthetic competition build are a clean-checkout runnable package, reproducible test evidence, a verified synthetic walkthrough and visible issuer limitations. The approved report and scheduling deliverables remain high-priority P0 work unless the user approves a narrower submission. Public access to real documents and real issuer claims each require their own evidence. The remaining competition lifecycle definitions have yet to be supplied.

## Independent financial acceptance cases

The case inputs and expected amounts in [FinancialAcceptanceTest](../src/test/java/com/cashbackdetective/FinancialAcceptanceTest.java) are literal synthetic values. Expectations were calculated independently and pinned before the engine was run. The API cases run against the real persistence layer in [LedgerIntegrationTest](../src/test/java/com/cashbackdetective/LedgerIntegrationTest.java).

| Cases | Independent expectation | Observed after fix |
| --- | --- | --- |
| Percentage and decimal precision, 8 cases | 127.35 × 2.75% = 3.502125 → 3.50. 123.45 × 7.125% = 8.7958125 → 8.80. Half-up results just below, at and above half a paise are 0.50, 0.51, 0.51. Half-even ties produce 0.50 and 0.52. Rounding down 0.78125 produces 0.78. | All 8 matched the raw and two-decimal values. |
| Minimum spend and exclusion precedence, 2 cases | At minimum 100.00, the amounts 99.99, 100.00 and 100.01 yield 0.00, 10.00 and 10.00. For 200.00 purchases the 12.5% override yields 25.00, eligible default earns 10.00 and two excluded purchases earn 0.00. | 20.00 and 35.00 totals, with exclusion reasons. |
| Monthly cap, non-calendar anchor and rule version, 1 case | The day-17 cycle awards 10.00 and 2.00 from a cap of 12.00. June 17 starts a new cap and selects the 20% version. A 50.00 purchase earns 10.00. | Matched at 12.00 and 10.00 in separate cycles, one actual credit per cycle. |
| Settlement, missing, partial, exact and excess credit, 6 cases | A 500.00 purchase at 5% earns 25.00. No credit leaves 25.00. A 9.25 credit leaves 15.75. A 25.00 credit matches. A 25.01 credit leaves −0.01 difference. April 3 is inclusive. | Status and signed difference matched all 6 expectations. |
| Statement gap and unverified rule selection, 2 cases | A one-day gap across the settlement interval withholds the overdue difference despite a known 25.00 expectation. Unapproved synthetic and issuer-policy absence withhold the expected amount. | Insufficient information where expected. Adding adjacent coverage restored a 25.00 potential discrepancy. |
| Partial, ambiguous and full refund, 1 case | Of 89.90 expected, one reviewed credit of 40.10 is known. The unreviewed 49.80 credit requires review. Once linked, 89.90 settles fully even without a deadline. | Insufficient information before review and matched afterward. |
| Revised purchase date invalidates refund timing, 1 case | A March 10 deadline preceding a corrected March 12 posting date cannot establish a delayed refund of 80.00. | Insufficient information with a purchase-change reason and no shortfall. |
| Deterministic rerun and duplicates, 1 engine case plus API | 100.00 and 129.99 at 7.5% hit a 16.00 cap. One 8.00 credit leaves 8.00 regardless of fact order. Separately, 320.00 × 6.25% = 20.00. A repeated 12.30 credit with the same reference is counted once, leaving 7.70. | Shuffled facts produced an identical trace. PostgreSQL returned the same run on repeat, one allocation and matching dashboard totals. |

## Functional acceptance

| Case | Expected | Observed |
| --- | --- | --- |
| Upload validation | Missing part is 400, a zero-byte file is 422 and an unsupported extension is 415. Malformed CSV and a header-only file fail asynchronously without creating ledger entries. | API assertions passed. Both failed imports rejected confirmation. Browser also showed a useful zero-byte file error. |
| Import and review | CSV upload, correction, confirmation and duplicate prevention work. PDF and XLSX follow the supported parser schemas. | Browser and backend assertions passed. PDF and XLSX were verified at the parser layer. |
| Card, findings, refunds and deletion | Authenticate, add a card, view dashboard totals, open evidence, copy a masked draft and reauthenticate for supported deletion. | Existing packaged and development browser regression workflows passed. PostgreSQL tests also exercised confirmed deletion, ownership, stale revisions and ambiguous import overlap. |
| Correct and review invalid refund timing | A valid expected deadline produces pending. Corrections that put the purchase after the deadline invalidate the overdue claim and prevent a complaint. Reviewing the deadline can restore pending. | API regression passed through the transaction correction, new run, draft rejection, refund update and rerun. |
| Persisted legacy findings | Withdraw only publications that contain a contradictory refund deadline, preserving run history and unrelated published cycles. Prevent draft generation from a withdrawn run. | V4 ran on the fresh schema. The API regression recreated a legacy finding, applied V4 and verified selective withdrawal and draft rejection. |

## Defect and fix

**Incorrect overdue refund after transaction date correction.** The first acceptance run reproduced the wrong POTENTIAL_DISCREPANCY status in the pure engine test. A separate run reproduced it through the real PostgreSQL API. The due date had been valid at refund creation, then the corrected purchase posting date fell after it. The evaluation rechecked transaction kind and amount but omitted the date constraint.

The engine now invalidates that deadline during reconciliation and emits INSUFFICIENT_INFORMATION. The engine identifier changed to `synthetic-cycle-v2` so a fresh request recomputes the run. The V4 migration removes affected runs from current dashboard and complaint-draft eligibility while preserving historical snapshots. Historical audit endpoints can still show their original result. Review the refund timing and rerun before acting.

No issuer data or actual Flipkart Axis Bank policy was introduced.

## Final regression record

Verified on Java 21.0.13.1, Maven 3.9.16, Node 26.13.1, npm 11.20.0 and PostgreSQL 17.12. The clean Maven production profile rebuilt the executable JAR. The runs were protected by command-scoped `caffeinate -i` and bounded by external deadlines without changing test timeouts.

| Run | Passed | Failed | Errors | Skipped |
| --- | ---: | ---: | ---: | ---: |
| `CASHBACK_RUN_DB_TESTS=1 scripts/with-java21 ./mvnw -B -ntp -Pproduction clean verify` (240 s limit) | 50 | 0 | 0 | 0 |
| Packaged Playwright Chrome suite (100 s limit) | 10 | 0 | 0 | 0 |
| Vite Playwright Chrome suite (90 s limit) | 8 | 0 | 0 | 0 |
| **Total executions** | **68** | **0** | **0** | **0** |

The backend total includes 22 new engine acceptance cases and three new PostgreSQL API cases. The existing browser upload case now also verifies empty-file feedback. The two browser modes repeat eight shared cases. Frontend type checking, linting and the production bundle passed. Both browser suites were run against an isolated synthetic account and PostgreSQL schema, then the schema and temporary credentials were removed. The packaged SQL check observed Flyway V1–V4 and the persisted February synthetic finding with 1,768.00 expected, 0.00 credited and 1,768.00 difference.

Before the fix, the targeted engine suite ran 22 cases with one failure, and the targeted API run ran three cases with one failure. Both reproduced the same refund timing defect. The final totals above describe the post-fix regression runs.

## Remaining limitations

This milestone exercised local synthetic INR rules, whole-credit allocation, reviewed refund links and Chrome workflows. The priority table records the open issuer, scheduling, report and operations requirements. The browser upload path exercised CSV. XLSX and the supported text PDF remain tested through generated parser fixtures. Resource isolation under hostile or high-volume uploads, real statement layouts, and hosted data controls remain unverified. The scope ends at Milestone 5.1.
