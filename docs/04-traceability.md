# Stage 4 requirements traceability

This matrix compares the [approved requirements](01-understand.md), [release plan](02-plan.md) and [Stage 3 design](03-design.md) with the tested local package. **Verified** means the behavior was demonstrated within the stated scope. **Partial** means at least one approved acceptance criterion remains unmet or unverified. **Open** means the feature is absent or no evidence exists. See the [completion report](04-completion.md) for the run record.

## Functional requirements

| Requirement | Implementation | Verification evidence | Status and boundary |
| --- | --- | --- | --- |
| F01 · Statement import | [StatementParser](../src/main/java/com/cashbackdetective/StatementParser.java), [Quarantine](../src/main/java/com/cashbackdetective/Quarantine.java), [statement UI](../frontend/src/statements.tsx) | Parser tests generate synthetic CSV, XLSX and text PDF. The packaged browser uploads CSV, corrects a row, confirms import and detects a repeat file. | **Partial.** Supported layouts work. A genuine Flipkart Axis Bank text-PDF layout has yet to be verified. ZIP, page and row checks exist, but broader negative format coverage remains. |
| F02 · Normalized ledger and review | [StatementService](../src/main/java/com/cashbackdetective/StatementService.java), [ledger migration](../src/main/resources/db/migration/V1__statement_ledger.sql), [correction provenance](../src/main/resources/db/migration/V2__correction_provenance.sql) | PostgreSQL tests exercise overlapping references, independent identical-looking entries, stale revisions, correction and masked numeric rows. The browser saves a correction before confirmation. | **Verified** for synthetic INR records and the supported formats. Uses normalized, masked descriptions and row locators. |
| F03 · Versioned and sourced rules | [ReconciliationService](../src/main/java/com/cashbackdetective/ReconciliationService.java), [rules UI](../frontend/src/settings.tsx), [reconciliation migration](../src/main/resources/db/migration/V3__reconciliation.sql) | Tests verify curator authorization, overlap rejection, effective-date selection, immutable snapshots and insufficient information for unverified issuer terms. | **Partial.** Synthetic rules can be approved. Issuer drafts remain inactive pending verified terms and layout evidence. |
| F04 · Eligible cashback calculations | [ReconciliationEngine](../src/main/java/com/cashbackdetective/ReconciliationEngine.java), [engine tests](../src/test/java/com/cashbackdetective/ReconciliationEngineTest.java) | Golden cases exercise minimum spend, rates, exclusions, cap, half-cent rounding, version boundaries, linked reversals, partial refunds and deterministic retry. | **Partial.** Supports posted-date rules, anchored monthly caps and calendar-day settlement. Issuer-specific date bases, working-day calendars, cap restoration and separate cap scopes remain unverified or unimplemented. |
| F05 · Compare expected and credited cashback | [ReconciliationEngine](../src/main/java/com/cashbackdetective/ReconciliationEngine.java), [allocation constraints](../src/main/resources/db/migration/V3__reconciliation.sql), [finding UI](../frontend/src/reconciliation.tsx) | Exact, partial and excess credits, ambiguous windows and reviewed placement were checked. SQL confirmed a published INR 1,768.00 shortfall. | **Verified** for whole-credit allocation within supported groups. An aggregate credit provides cycle evidence. Split allocation and issuer-specific individual matching are outside this scope. |
| F06 · Four outcome states | [ReconciliationEngine](../src/main/java/com/cashbackdetective/ReconciliationEngine.java), [status UI](../frontend/src/ui.tsx) | Packaged browser displays all four statuses. Unit tests cover inclusive deadline, missing coverage, no approved terms and unknown refund timing. | **Verified** for the supported scope. |
| F07 · Refund tracking | [ReconciliationApi](../src/main/java/com/cashbackdetective/ReconciliationApi.java), [refund UI](../frontend/src/reconciliation.tsx) | Verified full refunds, partial credits, delayed cases, cross-cycle credits, ambiguous matches, stale reviews and missing due dates. | **Verified** for one expectation per purchase and reviewed whole-credit links. |
| F08 · Dashboard and drill-down | [Dashboard](../frontend/src/dashboard.tsx), [analysis UI](../frontend/src/reconciliation.tsx) | Packaged browser verified card and billing-cycle filters, chart rendering and values, finding status filters and evidence details. | **Partial.** Status filtering is on the findings screen. Dashboard controls expose card and cycle. INR is the supported currency. |
| F09 · Complaint and supporting report | [ComplaintService](../src/main/java/com/cashbackdetective/ComplaintService.java), [draft UI](../frontend/src/reconciliation.tsx) | Browser copied the backend-generated draft. API tests validated masking, stale and uncertain-finding checks and owner isolation. | **Partial.** Draft and on-screen supporting evidence are available. Downloadable reports remain open. |
| F10 · Manual and monthly reconciliation | [ReconciliationApi](../src/main/java/com/cashbackdetective/ReconciliationApi.java), [run persistence](../src/main/java/com/cashbackdetective/ReconRepository.java) | PostgreSQL verifies one result set on repeated input and an idempotency conflict for changed requests. Browser operates on published results. | **Partial.** Manual reconciliation is implemented. Monthly scheduling, schedule status history and notifications are absent. The statement import worker does not schedule reconciliation. |

## Non-functional requirements

| Requirement | Implementation | Verification evidence | Status and boundary |
| --- | --- | --- | --- |
| N01 · Confidentiality | [Session security](../src/main/java/com/cashbackdetective/SessionApi.java), [packaged routes](../src/main/java/com/cashbackdetective/WebUi.java), [deletion service](../src/main/java/com/cashbackdetective/StatementService.java) | Cross-account API access is denied. Packaged tests verify HttpOnly and SameSite, CSRF, private route 404s and secured destructive actions. Tracked-file and JAR inventory checks passed. | **Partial.** Local loopback HTTP was tested. Hosted TLS and encrypted storage, backup retention and whole-account erasure are unverified or absent. |
| N02 · Safe uploads | [Quarantine](../src/main/java/com/cashbackdetective/Quarantine.java), [parser constraints](../src/main/java/com/cashbackdetective/StatementParser.java) | Tests exercise format rejection, bad rows and headers, formula rejection, row limits and raw file cleanup. | **Partial.** A separate hardened parser process, broader adversarial fixtures and hosted abuse controls remain open. |
| N03 · Financial integrity | [Deterministic engine](../src/main/java/com/cashbackdetective/ReconciliationEngine.java), [run and allocation persistence](../src/main/resources/db/migration/V3__reconciliation.sql) | Decimal golden cases and PostgreSQL run-repeat tests passed. The demo output came from the persisted backend calculation. | **Verified** within the supported synthetic INR policy scope. |
| N04 · Accessibility | [UI patterns](../frontend/src/ui.tsx), [responsive styles](../frontend/src/styles.css), [browser checks](../frontend/tests/workspace.spec.ts) | Scoped axe assertions passed on the landing page and populated desktop/mobile dashboard. Tested navigation and horizontal overflow at 390px and 320px. | **Partial.** Full WCAG conformance, screen-reader testing, broader keyboard walkthrough and export accessibility remain open. |
| N05 · Quality and operations | [Production Maven profile](../pom.xml), [Compose database](../compose.yaml), [startup and shutdown](../README.md) | Clean Java/Node build, 25 backend tests, 8 Vite browser tests, 10 packaged browser tests and byte-identical JARs. Flyway V1–V3 booted on a fresh schema. | **Partial.** GitHub Actions, an application container image, backup/restore rehearsal, load testing and hosted deployment remain open. Local PostgreSQL is containerized. |
| N06 · AI and synthetic data | [Project data rules](../AGENTS.md), [fixtures](../fixtures/synthetic/reconciliation/README.md), [demo integration](../frontend/src/demo.ts) | Entire verification used synthetic records. Package probes and tracked-file review checked private data boundaries. Reconciliation is deterministic and runs locally. | **Verified** for the local build. No external AI or bank service is integrated. A public demo is pending. |

## Stage 4 milestones and scope

| Milestone or competition obligation | Implementation and evidence | Status |
| --- | --- | --- |
| 4.1 · Toolchain and environment | [Setup record](04-build.md#milestone-41--environment-check), pinned Maven Wrapper, npm lockfile, Docker Compose and PostgreSQL 17.12. | **Verified.** Manual vendor installs resolved the original Homebrew failure. |
| 4.2 · Backend | [Backend record](04-build.md#milestone-42--backend-development), Flyway, local sessions, import, review and ledger. | **Verified** for the supported slice. |
| 4.3 · Rules and reconciliation | [Reconciliation record](04-build.md#milestone-43--cashback-and-refund-reconciliation), versioned rules, refunds and complaint drafts. | **Verified** for synthetic policy. Real issuer coverage remains open. |
| 4.4 · Frontend | [Frontend record](04-build.md#milestone-44--frontend-development), responsive React pages and tests. | **Verified** for supported endpoints in Chrome. |
| 4.5 · Production packaging, demo and integration | [Packaged integration](04-build.md#milestone-45--production-integration), one executable JAR, synthetic demo through the real API. | **Partial** against the earlier Stage 4 roadmap because report downloads were not implemented. Single-URL packaging and the scope approved for Milestone 4.5 were verified. |
| 4.6 · Final verification and closure | [Completion report](04-completion.md), clean builds, security hygiene review, test results and local screenshots. | **Verified.** Documents the open product requirements above. |
| Evidence, model records and meaningful Git history | [Usage log](../evidence/codex-usage-log.md), milestone commits and approved stage documentation. | **Partial.** Only observable model information is recorded. Exact model variant, reasoning effort and the remaining official lifecycle definitions were unavailable. |
| Competition release and hosting | Executable local JAR plus pinned PostgreSQL container. | **Partial.** A globally accessible deployment and production operations gates remain open. |
| Stage 1 measurement targets | Golden and duplicate/retry tests ran. Scoped access, privacy and browser tests ran. | **Partial.** Five-user usability study, p95 dashboard and import benchmarking, comprehensive vulnerability assessment and backup restore were not performed. |

## Stage 5 verification update

The Stage 4 tables above are the historical Build record. This table supplies the latest status for each of the 16 baseline requirements. **Fully verified** applies to the supported local synthetic scope. **Partially implemented** means at least one approved acceptance criterion remains open. **Blocked by external verification** means issuer evidence is required to close the requirement. Absent deliverables within partial requirements are listed explicitly below. See the [Stage 5 closure report](05-testing-completion.md) and [functional acceptance cases](05-testing.md).

| ID | Stage 5 status | Verification and remaining boundary |
| --- | --- | --- |
| F01 | **Blocked by external verification** | Synthetic CSV, XLSX and text PDF parser paths passed. Packaged CSV upload, review, duplicate handling, failure and rollback passed. Representative Flipkart Axis Bank statement layout still needs verification. |
| F02 | **Fully verified** | Normalized synthetic ledger, correction provenance, both overlap directions, duplicate and rollback cases passed. |
| F03 | **Blocked by external verification** | Versioned synthetic policy, curator access, effective dates and unverified-rule fallback passed. Issuer activation requires verified terms and effective dates. |
| F04 | **Partially implemented** | Independent exact results through 5,000 facts and boundary cases passed. Issuer-specific calendars, date bases, cap scope and refund treatment need verified terms and implementation where required. |
| F05 | **Fully verified** | Exact, partial and excess credits, duplicate prevention and ambiguous whole-credit review passed within supported allocations. The browser and database checks cover the ₹1,768 cycle-level finding. |
| F06 | **Fully verified** | All four status labels were exercised in packaged browsers. Missing evidence and invalid deadlines withhold an overdue conclusion. |
| F07 | **Fully verified** | Full and partial refunds, ambiguous links, due-date rules and cross-cycle evidence passed. A corrected purchase date cannot create a false overdue finding. |
| F08 | **Partially implemented** | Card and cycle filters, totals, chart alternative and evidence drill-down passed at five widths across three browser engines. Direct dashboard status filtering is unimplemented. INR remains the supported currency. |
| F09 | **Partially implemented** | Backend masked draft and on-screen evidence passed. Downloadable reconciliation reports are unimplemented. |
| F10 | **Partially implemented** | Manual run, repeat and concurrent idempotency, and recovery tests passed. Monthly scheduler, durable schedule status and notifications are unimplemented. |
| N01 | **Partially implemented** | Local access controls, reauthentication, scoped deletion, masking and packaging checks passed. Legacy redaction, account lifecycle, retention and verified hosting protections remain open. |
| N02 | **Partially implemented** | Bounded format, size, interrupted upload, quarantine and malformed input checks passed. Rate limiting, isolation and hosting abuse controls are unimplemented. |
| N03 | **Fully verified** | Independent decimal fixtures, snapshot consistency, repeat and rollback checks passed in the supported synthetic scope. |
| N04 | **Partially implemented** | Scoped axe, keyboard and viewport checks passed. Native Safari, real screen-reader verification, and export accessibility remain open. |
| N05 | **Partially implemented** | Clean packaged build, Flyway through V5, browser matrix and local recovery verified. GitHub Actions, hosted operations, backup restore and target load tests remain open. |
| N06 | **Fully verified** | Fixtures, reconciliation, test accounts and demos were synthetic. The application uses deterministic calculations and no external AI integration. |

The matrix records six fully verified, eight partially implemented and two blocked baseline requirements. No entire baseline requirement is absent. The explicitly unimplemented acceptance items are downloadable reports, monthly job and scheduling controls, dashboard status filtering, self-service account deletion and password changes, parser isolation and abuse controls, and GitHub Actions CI. Public demo restrictions and hosted data controls also await implementation or verification. The [Stage 6 backlog](05-testing-completion.md#stage-6-improvement-backlog) records their priorities.

## Milestone 6.1 verification update

| ID | Current status | New evidence |
| --- | --- | --- |
| F09 | **Fully verified for the supported local synthetic scope** | Downloadable PDF and CSV now complement the editable masked complaint draft. The packaged browser saved both, the API tests extracted the persisted figures and trace, and access checks rejected unauthenticated, cross-account and stale requests. [Report verification](06-review.md) |
| N01 | **Partially implemented** | Report ownership, no-store, masking, private-input exclusion and formula-safe CSV are verified. Hosted and account-lifecycle controls remain open. |
| N04 | **Partially implemented** | Keyboard report download and accessible feedback are verified in the browser. PDF/UA tagging and screen-reader testing remain open. |

The latest baseline count is seven fully verified, seven partially implemented and two blocked by external issuer verification. The Stage 4 and Stage 5 records above preserve the status as of those stages.

## Milestone 6.2 verification update

| ID | Current status | New evidence |
| --- | --- | --- |
| F10 | **Fully verified for the supported local synthetic scope** | Opt-in monthly scheduling, durable status and retries, manual overlap, restart recovery, missing-input handling and February synthetic results are covered. Manual late-import reruns remain available. No external notifications are sent. [Automation verification](06-review.md#milestone-62--automated-monthly-reconciliation) |
| N01 | **Partially implemented** | Schedule reads and writes are owner-scoped and updates preserve CSRF. Hosted confidentiality and full account lifecycle requirements remain open. |
| N05 | **Partially implemented** | The PostgreSQL-backed worker and V6 migration are verified locally. CI and hosted operational gates remain open. |

The latest baseline count is eight fully verified, six partially implemented and two blocked by external issuer verification.

## Milestone 6.3 verification update

| ID | Current status | New evidence |
| --- | --- | --- |
| F08 | **Fully verified for the supported local INR scope** | Overview supports card, cycle, inclusive cycle-start range, subject status and scoped merchant filters. Browser tests verify whole-cycle amounts, status and empty states, reset, return from evidence and responsive controls. [Dashboard verification](06-review.md#milestone-63--dashboard-filtering-and-usability) |
| F05, F09, F10 | **Fully verified within their supported scope** | The February synthetic amount is unchanged in the dashboard, persisted result, report export and scheduled workflow. |
| N01 | **Partially implemented** | Merchant lookup is owner-scoped, read-only and returns finding references only. Hosted privacy and account lifecycle requirements remain open. |
| N04 | **Partially implemented** | Keyboard controls, result announcements, scoped axe checks and responsive layouts verified. Native assistive-technology coverage and PDF tagging remain open. |

The latest baseline count is nine fully verified, five partially implemented and two blocked by external issuer verification. Multi-currency dashboards remain outside the INR release.

## Milestone 6.4 verification update

| ID | Current status | New evidence |
| --- | --- | --- |
| N01 | **Partially implemented** | Versioned session revocation, reauthenticated password changes, isolated disposable demo accounts, report ownership and masked exports verified locally. Whole-account erasure, legacy redaction and hosted controls remain release blockers. |
| N02 | **Partially implemented** | Demo multipart denial, bundled-only preview, upload/login budgets, JSON limits and a dedicated local parser thread are verified. OS process isolation and hosted quotas remain open. |
| N06 | **Fully verified for the local synthetic scope** | Both profiles preserve deterministic synthetic verification. Demo mode seeds only bundled fixtures, restricts direct writes and deletes disposable visitor data under its documented policy. No public deployment was made. |
| F05, F09, F10 | **Fully verified within their supported synthetic scope** | The competition workspace retains the February ₹1,768 result, report downloads and scheduled reconciliation. |

The baseline count remains nine fully verified, five partially implemented and two blocked by external issuer verification. See [Milestone 6.4](06-review.md#milestone-64--security-hardening-and-synthetic-demo).

## Stage 6 closure

| Classification | Requirements | Verification and boundary |
| --- | --- | --- |
| **Fully implemented and verified in the local synthetic scope** | F02, F05–F10, N03, N06 | Import provenance, calculation findings and refunds, filters, masked reports/drafts, monthly execution and synthetic-only operation passed. Stage 6.5 verifies the end-to-end packaged competition workflow. |
| **Partially implemented** | F04, N01, N02, N04, N05 | Approved synthetic calculations, ownership, local parser bounds, accessible browser controls and local packaging passed. Issuer-specific calculation variants, hosted data protection, PDF tagging, native assistive technology and CI/operations remain open. |
| **Blocked by external verification** | F01, F03 | The supported synthetic import schemas and rule versioning passed. Real issuer activation awaits representative statement layout, terms and effective-date evidence. |
| **Unimplemented acceptance items** | Within N01, N02, N04 and N05 | Whole-account erasure, historical masking remediation, process-level parser isolation, hosted abuse controls, accessible PDF tagging, GitHub Actions CI and hosted release verification. No complete baseline requirement is absent. |

Coverage stays at nine fully verified, five partial and two externally blocked baseline requirements. See [Stage 6 closure and release readiness](06-review-completion.md).

## Stage 7.1 release packaging

| Requirement | Status | Milestone 7.1 evidence |
| --- | --- | --- |
| F02, F05–F10, N06 | Fully verified within the synthetic scope | The Compose-packaged application passed the demo workflow in Chrome, Firefox and WebKit, including the February result, both report downloads and scheduled execution recovery. |
| N01, N02 | Partially implemented | The loopback release verified non-root, read-only application execution, database role and network isolation, private mounts and synthetic upload restrictions. The Stage 6 real-data and hosted safeguards remain open. |
| N05 | Partially implemented | Local image packaging, startup, health, migration and restart recovery verified. Hosted HTTPS and operations, CI, and independent hosted restore remain open. |

Baseline coverage stays at nine fully verified, five partial and two externally blocked requirements. See [the deployment verification](07-deployment.md#verification).

## Stage 7.3 competition release verification

| Requirement | Status | Evidence |
| --- | --- | --- |
| F02, F05–F10, N06 | Fully verified in the local synthetic scope | Three packaged browser workflows passed from an independent public clone. Included the February ₹1,768 finding, PDF/CSV, visitor isolation, automatic reconciliation and reset. |
| N01, N02 | Partially implemented | Independent startup preserved loopback-only application access, restricted data handling and rejection of arbitrary uploads. Hosted and real-data controls remain open. |
| N05 | Partially implemented | Clean Docker build, executable JAR, versioned source archive and checksum verification prepared. Native platform coverage beyond Apple Silicon, hosted operations and CI remain open. |

Baseline coverage remains nine fully verified, five partial and two externally blocked requirements. See [release verification](07-deployment.md#milestone-73--runnable-competition-release).

## Stage 7.4 closure

| Requirement | Status | Final release evidence |
| --- | --- | --- |
| F02, F05–F10, N06 | Fully verified in the local synthetic scope | Public v1.0.0 release and judge guide are accessible. Reviewed evidence ties the release to three independent browser workflows, including the ₹1,768 finding, reports, scheduling and workspace isolation. |
| N01, N02 | Partially implemented | Reconfirmed loopback, private PostgreSQL networking, non-root and read-only runtime. Hosted safeguards and real-data privacy controls remain open. |
| N05 | Partially implemented | Reconfirmed artifact access and integrity evidence. CI, hosted operations and additional platform validation remain open. |
| F01, F03 | Externally blocked | Issuer-specific validation still requires verified statement formats and terms. The release uses fictional fixtures and rules. |

Coverage remains nine fully verified, five partial and two externally blocked. See the [Stage 7 completion report](07-deployment-completion.md).

## Stage 8.1 CI preparation

| Requirement | Status | Milestone 8.1 evidence |
| --- | --- | --- |
| N05 | Partially implemented | CI workflow prepared with PostgreSQL backend tests, frontend checks, browser matrix, production JAR transfer and synthetic Compose verification. GitHub-hosted results and hosted operation are pending. |
| F02, F05–F10, N03, N06 | Fully verified in the documented local synthetic scope | Proposed CI reuses existing packaged checks, including exact February CSV amounts, privacy boundaries, duplicate prevention and scheduler tests. Baseline scope is unchanged. |
| N01, N02 | Partially implemented | Automation uses generated credentials and disposable synthetic databases. Hosted and real-data controls remain open. |

Coverage stays at nine fully verified, five partial and two externally blocked. See [automation preparation](08-automation.md).

### First hosted CI results

N05 remains partial. On Ubuntu x64, the package job, Chromium, Firefox and synthetic Docker smoke test passed. WebKit passed the ordinary profile and failed to open the synthetic workspace over HTTP. A test-only HTTPS correction has passed the unchanged workflow in a local Linux WebKit container and awaits an approved hosted run. Application functionality and baseline coverage remain unchanged. See [hosted CI evidence](08-automation.md#first-hosted-run).

### Corrected hosted attempt

N05 remains partial. Hosted run 47386292188 verified frontend checks and safe synthetic Compose startup. Maven Wrapper download failed before backend execution, and the dependent browser matrix did not run. Local verification passed 90 tests after the proposed bounded retry and confirmed a corrupted archive still fails closed. Hosted verification of the retry and the WebKit HTTPS correction remains pending. See [second hosted run](08-automation.md#second-hosted-run-and-maven-bootstrap-correction).

### Milestone 8.1 hosted verification complete

N05 remains partial overall, with the CI acceptance item now verified. [Hosted run 47387270826](https://github.com/ramyayr1212/cashback-detective/actions/runs/47387270826) passed all five jobs and 153 tests. It covered Java 21 and PostgreSQL, frontend checks, packaged ordinary and synthetic browser workflows, and the loopback Docker release. The three browser engines each verified the February ₹1,768 result. Hosted application operation, additional host-platform checks and image vulnerability scanning remain open. Baseline coverage is unchanged. See the [CI closure record](08-automation.md#successful-hosted-verification-and-milestone-81-closure).

## Stage 8.2 quality and security automation

| Requirement | Status | Milestone 8.2 evidence |
| --- | --- | --- |
| N05 | Partially implemented | Source, dependency, workflow, package and public release verification are prepared and locally verified. The new GitHub-hosted jobs await approved publication. |
| N01, N02 | Partially implemented | Tracked source and synthetic Compose gates passed. Free dependency and image scanning returned blocking advisories. Hosted and real-data controls remain open. |
| N06 | Fully verified in the local synthetic scope | The immutable v1.0.0 release passed independent tag, asset, checksums, source archive, JAR and tagged instruction verification. Synthetic restrictions remain unchanged. |

Baseline coverage is unchanged. See the [quality and security verification record](08-automation.md#milestone-82--quality-security-and-release-integrity-preparation).

### Milestone 8.2 focused remediation review

N01, N02 and N05 remain partial. The proposed synthetic PostgreSQL 17.12 image uses published Trixie security fixes without a PostgreSQL or distro upgrade. The frozen Linux arm64 scan moved from 456 to 413 findings and from 122 to 114 blockers. A disposable existing data volume, isolated Compose deployment and 153 local backend and browser tests passed. There is no compatible public Spring 6.2 patch for the four tracked advisories. Security gates remain separate from functional results and the immutable release stayed unchanged. See the [assessment and publication decision](08-automation.md#focused-security-assessment-and-remediation).

### Milestone 8.2 hosted verification complete

N05 remains partial overall. On [GitHub Actions run 47459881417](https://github.com/ramyayr1212/cashback-detective/actions/runs/47459881417) the targeted same-commit package rerun passed 90 backend and 63 browser tests. The source policy and patched Compose smoke passed. The Java dependency and container vulnerability gates completed and failed on their actual blockers. N01 and N02 remain partial for security and real-data hosting. N06 remains verified within the synthetic scope, and an independent unauthenticated release verification confirmed the immutable v1.0.0 assets. See [functional and security verification](08-automation.md#milestone-82-hosted-verification-and-closure).

## Stage 8.3 final automation closure

| Classification | Requirements | Final verification boundary |
| --- | --- | --- |
| Fully verified in the local synthetic scope | F02, F05–F10, N03, N06 | Existing synthetic workflows, including cashback and refund reconciliation, filter evidence, reports, scheduled work and reset, verified in local and hosted functional suites. The downloadable release remains independently verifiable. |
| Partially implemented | F04, N01, N02, N04, N05 | Documented calculation, privacy, parser, accessibility and operational gaps remain open. N05's CI and integrity checks are verified. Two latest hosted vulnerability gates correctly fail on unresolved findings. |
| Blocked by external verification | F01, F03 | Verified real issuer formats and effective-dated terms remain necessary. |

Final baseline coverage is **9 fully verified, 5 partial and 2 externally blocked**. The latest hosted run has 153 functional passes and two failed vulnerability gates. Closure verified unchanged GitHub deliverables and reused the completed tests and full asset downloads. See the [Stage 8 completion report](08-automation-completion.md).
