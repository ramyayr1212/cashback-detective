# Stage 6 · Review and feature improvements

Cashback Detective · Milestone 6.1 · December 4, 2026

## Downloadable reconciliation reports

In **Cashback analysis**, select a card and a published billing cycle, then choose **Download PDF report** or **Download CSV report** below the finding. The controls support keyboard activation, display preparation and download-start status, and report stale results or other errors in the view. A cycle without a published result offers no download.

Both formats read the same persisted, current run and apply the same projection. The report contains the selected cycle, UTC generation date, masked card reference, expected and credited amounts, supported potential shortfalls and excesses, refund evidence, pending and insufficient-information findings, rule verification status, calculation lines and internal evidence references. Known and unknown amounts are kept distinct. The PDF uses searchable text, repeated page headers and section titles, and two-column INR summary tables. The CSV uses RFC 4180 section, field and value columns.

In the February synthetic example, a fictional eligible ₹17,680.00 purchase at 10% yields ₹1,768.00 with zero credited. The export shows **INR 1,768.00** as a potential cycle-level discrepancy. The same cycle includes ₹850.00 in refund expectations, ₹200.00 credited and ₹650.00 in potential refund shortfalls. Synthetic approvals do not verify Flipkart Axis Bank terms.

## API and data handling

`GET /api/v1/reports/reconciliation?runId=<UUID>&format=PDF|CSV` returns an attachment. CSV is the default. The report includes all findings in the selected snapshot, including pending and incomplete findings. The previous design's optional status filtering is outside this milestone. The read is session-authenticated and checks ownership before revealing the existence or publication state of a run. Missing and cross-account records return 404. Unauthenticated requests return 401. Withdrawn runs return 409 and an empty current run returns 422.

The lookup uses one repeatable-read transaction and rendering occurs after the transaction. Downloads use `Cache-Control: no-store`. The application builds them in memory and writes no persistent report file. The projection excludes card nicknames, free-text descriptions and reviews, raw issuer references and statement originals. CSV neutralizes formula-like cells before escaping. Credentials are never used as report data.

A run with more than 501 findings is rejected with a clear error, preserving the integrity of totals. Up to five coverage IDs per finding appear with the total count, and ambiguous credit candidates appear as counts. The finding view retains the full evidence. The PDF does not provide PDF/UA tagging. Real issuer policies and private-data hosting remain outside the verified scope. See [Stage 5 release gates](05-testing-completion.md#stage-6-improvement-backlog).

## Verification and evidence

| Final test suite | Passed | Failed | Skipped |
| --- | ---: | ---: | ---: |
| Complete backend with PostgreSQL 17.12 | 72 | 0 | 0 |
| Packaged Chrome | 18 | 0 | 0 |
| Packaged Firefox | 18 | 0 | 0 |
| Packaged WebKit | 18 | 0 | 0 |
| Vite Chrome | 16 | 0 | 0 |
| **Total executions** | **142** | **0** | **0** |

Frontend type checking, lint and the clean production build passed. The build and each browser run used bounded subprocesses under temporary macOS idle-sleep protection. The final run executed build and browser tasks sequentially after an earlier development run overlapped an npm clean install and lost the Playwright executable. Backend assertions cover both attachments, owner isolation, synthetic masking, pending and unknown amounts, stale and empty states, and formula-like CSV inputs. All browsers saved both files, asserted CSV amounts and verified stale error feedback. PostgreSQL independently confirmed the February publication, and the disposable runtime and schema were removed.

The final February PDF was rendered with the packaged PDFBox engine and inspected on all three pages. The first layout had a single-row trailing page. Row spacing was adjusted, and the three-page sample is covered by the PDF test.

Local Git-ignored evidence from the packaged Chrome run:

- `evidence/exports/milestone-6.1-february.pdf` and `evidence/exports/milestone-6.1-february.csv`
- `evidence/screenshots/milestone-6.1-report-download.png` and `evidence/screenshots/milestone-6.1-report-preview.png`

Milestone 6.2 approval is pending.

## Milestone 6.2 · Automated monthly reconciliation

Select a card on **Overview** and open **Monthly reconciliation**. Enable the schedule, set a day from 1 to 28, choose the local time and enter an IANA time zone. The proposed defaults are **disabled**, day **7**, **09:00**, **Asia/Kolkata**. The approved requirements specify monthly automation and durable state. They do not prescribe a day or imply that an issuer settles by then. The panel displays the latest 25 attempts, next due time or retry, last status and the selected dashboard cycle's potential cashback shortfall. Use **Refresh history** to fetch updated attempts and **Run manually** for the existing reconciliation form.

### Execution and recovery

- A slot chooses the latest billing cycle closed on its local scheduled date. The approved rule anchor determines cycle boundaries. In the absence of an approved policy, the existing day-one observation window is a placeholder and issuer-specific calculations remain unknown. That scheduled local date is the as-of date, including during catch-up. Processing uses current committed evidence whose transaction dates fall within the snapshot. A later manual run can reconcile updated evidence. Existing publication rules prevent an older as-of result from replacing a newer current publication.
- The same engine calculates cashback and refunds. Missing coverage, ambiguous evidence and unverified terms stay subject to the existing insufficient-information rules. A scheduled execution is marked insufficient when any finding has that status. A successful execution can still contain pending or potential discrepancy findings.
- Flyway V6 persists per-card settings and execution attempts. Manual and scheduled paths acquire the same owner and card locks. A scheduled transaction commits the snapshot, execution history and next slot together. A savepoint around engine work rolls back writes before a failed attempt can be recorded. The normal snapshot digest deduplicates manual and scheduled runs on identical inputs.
- A failed attempt retries after 15 minutes, up to three recorded attempts per slot. Then the schedule advances. An unavailable database can leave the attempt unrecorded. On recovery, its due slot remains eligible. Changes to the schedule set a future slot. An unchanged save preserves the existing schedule and retry.
- The application processes overdue slots after restart, at most one slot per card and 20 cards per poll. While the application is stopped, jobs do not execute. No emails, complaints or external notifications are sent. Schedule state and history are removed by supported card deletion.

### Local configuration and API

The Spring worker polls every 60 seconds, starting 10 seconds after startup. Operators can set `CASHBACK_AUTOMATION_WORKER_ENABLED=false` to pause the worker across all cards without changing saved schedules. `CASHBACK_AUTOMATION_POLL_MS` and `CASHBACK_AUTOMATION_INITIAL_DELAY_MS` control polling. Keep the default delays for normal local operation. The dashboard continues to show saved settings while the worker is paused. To see figures from new results, revisit Overview. The recently executed jobs list has a manual refresh.

The authenticated endpoints are `GET /api/v1/cards/{cardId}/schedule` and CSRF-protected `PUT /api/v1/cards/{cardId}/schedule`. Update fields are `enabled`, `zoneId`, `monthlyDay`, and `localTime` (HH:mm). Both responses include the settings, next slot, next retry, latest execution and up to 25 history items. Another account receives 404. Status errors are safe codes. History references runs but contains no raw financial documents, card numbers or counterparty information.

Missed schedules can take multiple polling intervals to catch up. The worker shares Spring's local scheduler with statement processing. High-volume schedules and prolonged outages have not been capacity-tested. Automatic re-runs of earlier slots after late imports, historical paging and hosted monitoring are outside this milestone. Issuer rules remain unverified.

### Scheduled workflow evidence and regression results

| Final suite | Passed | Failed | Skipped |
| --- | ---: | ---: | ---: |
| Backend with PostgreSQL 17.12 | 79 | 0 | 0 |
| Packaged Chrome | 19 | 0 | 0 |
| Packaged Firefox | 19 | 0 | 0 |
| Packaged WebKit | 19 | 0 | 0 |
| Vite Chrome | 17 | 0 | 0 |
| **Total suite executions** | **153** | **0** | **0** |

Clean Java 21 production packaging, frontend type checking and lint passed. Verification commands were bounded and used temporary macOS idle-sleep protection for the long-running suites. The full Chrome suite was rerun after narrowing a dashboard amount selector to its original summary cards, because the new section also displays the amount. A separate focused packaged case passed for the live scheduled workflow.

- **Financial proof** — Using the controlled integration clock, concurrent workers produced one February scheduled execution. Manual reconciliation with identical inputs returned the same run. The scheduled cash result was ₹1,768.00 expected, ₹0.00 credited and a ₹1,768.00 potential discrepancy. The same run checked the verified synthetic refund cases.
- **Live scheduler proof** — The browser saved the schedule. The harness then moved its next slot to a synthetic past date in the disposable schema. The packaged Spring worker picked up the slot on its own. PostgreSQL verified the published February result joined to its successful execution history.
- **Rollback and recovery** — A temporary PostgreSQL constraint rejected publication after earlier writes. No run or publication survived. A second worker recovered the same slot after its retry threshold. A separate packaged check placed an overdue slot in the database while the first JVM was stopped and verified catch-up on restart. A private database relay then interrupted connectivity briefly. The running worker left the slot due and published it once after reconnection. The shared database stayed up.
- **Isolation and cleanup** — Unauthenticated, foreign-account and missing-CSRF test requests were rejected. The disposable schema, test credentials, quarantine and application processes were cleaned up.

The initial SQL proof ran after a later browser suite had reseeded and replaced the current demo publication. The successful focused proof ran before reseeding and checked the scheduled record while it was still published.

Git-ignored browser evidence is in `evidence/screenshots/milestone-6.2-automation-history.png` and `evidence/screenshots/milestone-6.2-automation-mobile.png`. Milestone 6.3 approval is pending.

## Milestone 6.3 · Dashboard filtering and usability

The existing **Active card** selector remains the card filter. On **Overview**, filter published findings by billing cycle, inclusive cycle-start date range, cashback status, refund status, or reviewed merchant. Each status selector offers Matched, Pending, Potential discrepancy and Insufficient information. Status filters apply independently to their respective finding types. **Reset dashboard filters** clears these refinements and preserves the active card. The dashboard retains refinements when the user goes to an evidence page and returns. Changing the active card clears the cycle selection.

The date filters include whole cycles whose start dates fall within the selected range. Merchant search is a case-insensitive literal substring of saved merchant classifications in persisted run snapshots. A cashback match includes its whole cycle finding. A refund match uses the associated purchase evidence. Neither filter derives individual merchant cashback from aggregate credits. The authenticated search endpoint returns finding IDs within the owner's published results, optionally scoped to the selected card. It does not return the raw merchant evidence or change reconciliation data.

Totals, the monthly chart and the findings panel use the same filtered set. The dashboard labels the subset and INR currency, excludes unknown expectations from known totals, and uses a dash for an absent subject. Discrepancies remain reviewable findings. An empty filter result suggests widening or resetting the filters. A workspace without published data explains how to confirm a statement and reconcile a cycle. The automation panel shows its three most recent attempts, with earlier entries available in a disclosure. Reports, downloads and manual and scheduled reconciliation retain their existing workflow.

Merchant search only covers reviewed classifications. Some statements have no such evidence. The dashboard shows up to 25 matching findings and prompts the user to narrow larger sets. The monthly chart shows at most six included months. Currency scope remains INR. Full assistive-technology conformance and real issuer compatibility remain unverified.

### Verification

| Final suite | Passed | Failed | Skipped |
| --- | ---: | ---: | ---: |
| Complete backend with PostgreSQL | 79 | 0 | 0 |
| Packaged Chrome | 20 | 0 | 0 |
| Packaged Firefox | 20 | 0 | 0 |
| Packaged WebKit | 20 | 0 | 0 |
| Vite Chrome | 18 | 0 | 0 |
| **Total suite executions** | **157** | **0** | **0** |

The clean production build, TypeScript checking and lint passed. Long-running verification used temporary macOS idle-sleep protection with bounded subprocesses. Initial browser attempts exposed an ambiguous search selector, and an expectation that assumed a cashback filter also hid refunds. The regression now verifies independent filtering and checks the combined empty state. An earlier Firefox suite passed its assertions but hit a protected scratch `Documents` directory at cleanup. The wrapper now creates that directory ahead of launch inside its private scratch home.

Packaged tests exercised login, statement upload and review, reconciliation, report downloads, and automation. Filter tests exercised keyboard search and reset, status combinations, inclusive dates, empty search, result totals, and restoration after viewing evidence. Scoped axe checks passed. The filter controls fit 320, 390, 768, 1024 and 1440 CSS-pixel viewports in all three packaged engines. No actual screen reader or native Safari was used.

PostgreSQL integration tests verified cross-account rejection, literal search and unchanged published findings after filtering. The scheduled February run, dashboard and report checks agreed on INR 1,768.00 expected, INR 0.00 credited and INR 1,768.00 potential shortfall. A separate packaged scheduled test confirmed that the same figures were published by the running scheduler in its disposable database.

Local Git-ignored screenshots show the applied February filters and amount at `evidence/screenshots/milestone-6.3-dashboard-1440.png` and `evidence/screenshots/milestone-6.3-dashboard-390.png`. Milestone 6.4 approval is pending.

## Milestone 6.4 · Security hardening and synthetic demo

### Isolated competition profile

The ordinary local workflow keeps account sign-in and supported document imports. The explicit `synthetic-demo` Spring profile starts a separate, cookie-isolated workspace for each visitor. Entry seeds two fictional cards, a reviewed statement, cashback and refund findings, and an unverified-policy example. The application's public shell and workspace show a synthetic-data banner. Anonymous visitors use a CSRF-protected demo entry rather than a shared password. Guest access expires after two hours and the ordinary session inactivity timeout remains 30 minutes. The worker removes expired workspaces in batches of five per minute. The instance limits retained demo accounts to 100.

The server allows reads and selected demo actions only. Multipart requests are denied in the demo, including against the bundled-fixture endpoint. Account and card creation, raw upload, review edits, card deletion, credential login and rule mutations are blocked by server authorization. A controlled import uses the classpath CSV, shows a preview on a practice card and confirms a fixed set of rows. The scheduled and manual algorithms still use the same existing reconciliation engine. A visitor can reset only their workspace. Reset recreates the fixtures and retains the visitor's synthetic audit events. The two-hour expiry policy deletes the disposable workspace and its synthetic audit records. Ordinary accounts are outside that policy.

### Local configuration and deployment controls

- **Local development.** Keep `SPRING_PROFILES_ACTIVE=local` on loopback. Set unique bootstrap credentials through an ignored owner-only configuration file or environment variables. Cookie Secure is relaxed only in this profile for local HTTP.
- **Synthetic demonstration.** Use `SPRING_PROFILES_ACTIVE=synthetic-demo` by itself, a dedicated database and role, and a PostgreSQL schema such as `demo_competition` for both Flyway and the application connection. Set `SPRING_FLYWAY_DEFAULT_SCHEMA`, `SPRING_FLYWAY_SCHEMAS` and `SPRING_DATASOURCE_HIKARI_SCHEMA` to that schema or select it via the JDBC URL. The profile refuses a schema without the `demo_` prefix, a schema with ordinary accounts, mixed use with `local`, or insecure session cookie settings.
- **Credentials and storage.** The profile defaults to the separate `cashback_demo` database URL and `./demo-data` working directory. Override the URL via `CASHBACK_DEMO_DB_URL` or `SPRING_DATASOURCE_URL`, set role credentials via `SPRING_DATASOURCE_USERNAME` and `SPRING_DATASOURCE_PASSWORD`, and use a separate owner-only `CASHBACK_DEMO_DATA_DIR` if needed. The ordinary statement import worker is disabled in this profile. Keep database ports loopback-only or private and restrict role privileges to the demo schema. Bootstrap passwords, credentials, generated files and screenshots remain outside tracked Git content.
- **Hosted boundary.** Keep the application on a private interface behind controlled HTTPS termination. Serve only the single application origin, keep Secure, HttpOnly and SameSite cookies, and apply authenticated proxy/network restrictions and edge rate limits. The application deliberately ignores forwarded client-IP headers. A reverse proxy therefore shares the application IP budget unless the deployment adds trusted edge controls. No public deployment was performed.

### Abuse controls, masking and session revocation

Login has per-IP and per-account fixed windows, defaulting to 30 and 10 attempts per minute. Uploads have a default 10-attempt per-account window. Demo starts have a 12-attempt per-IP window. MFA and distributed abuse controls remain open. Limit responses are sanitized HTTP 429 with `Retry-After`; the counters are bounded, local to the JVM and reset at restart. Demo entry is rate limited per client. The active session scopes resets and fixture imports to its own workspace, with a per-account budget.

JSON bodies are limited to 64 KiB, including requests without a declared content length. Ordinary multipart requests retain file and request limits, private staging, and bounded parser input. CSRF tokens are accepted through the established request header, so disallowed form bodies are not parsed to discover a token. Local PDF, XLSX and CSV parsing runs on its own single-thread scheduler, with the prior file, row, page and archive bounds. This isolates statement scheduling from monthly jobs. OS process isolation, CPU or memory quotas and hosted parser supervision remain release blockers.

Local password change requires the current password and a different password of at least 16 characters within BCrypt's 72-byte limit. A credential version is advanced with the hashed password, invalidating existing sessions on their next API request. The current session ends immediately, and a metadata-only audit event is retained. Whole-account deletion remains pending an explicit audit, retention, restoration and erasure policy. The previous redaction fix covers new input. Existing private data would need a scoped inventory and verified remediation for historical revisions, retained copies, reports and backups. No real records were accessed.

### Dependency and release gates

The pinned Spring Framework 6.2.19 advisories remain open. The vendor lists the compatible 6.2.20 fix as enterprise-only, and the public Maven Central coordinate returned HTTP 404 during verification. The reviewed application still does not render escaped Spring validation errors as HTML, XSLT views, or functional plain-text SSE. No framework or dependency upgrade was made. [Escaped errors](https://spring.io/security/cve-2026-59281/) · [SSE](https://spring.io/security/cve-2026-59313/) · [XSLT views](https://spring.io/security/cve-2026-47884/)

Before private-data hosting, resolve the remaining advisory baseline, legacy redaction, whole-account erasure, stronger parser isolation, hosted abuse controls, TLS, at-rest encryption, backup retention and restoration. Verified issuer policies and formats remain separate requirements. Verification is confined to the local synthetic scope.

### Verification and evidence

The PostgreSQL suite exercised fail-closed upload handling, cross-account reads, isolated reset, owned synthetic audit retention, raw and bundled import boundaries, request limits, login and upload budgets, password reauthentication and multi-session invalidation. It also verified the demo scheduled run and both report formats. The February finding remained INR 1,768.00 expected, INR 0.00 credited and a potential INR 1,768.00 shortfall.

An initial clean build failed because the pinned Spring Security CSRF handler is final. The implementation was changed to delegate through the request-handler interface. A later demo test launch used the new dedicated database default. Its test configuration now explicitly points to the isolated test PostgreSQL schema. Neither recovery relaxed the production settings.

Actual packaged demo screenshots are local and Git-ignored:

- `evidence/screenshots/milestone-6.4-synthetic-overview.png`
- `evidence/screenshots/milestone-6.4-bundled-import.png`


| Final suite | Passed | Failed | Skipped |
| --- | ---: | ---: | ---: |
| Complete backend with PostgreSQL | 87 | 0 | 0 |
| Ordinary packaged Chrome, Firefox and WebKit | 60 | 0 | 0 |
| Synthetic demo packaged Chrome, Firefox and WebKit | 3 | 0 | 0 |
| Vite Chrome | 18 | 0 | 0 |
| **Total executions** | **168** | **0** | **0** |

The clean production build, lint and type checking passed. Verification used `CASHBACK_RUN_DB_TESTS=1 scripts/with-java21 ./mvnw -B -ntp -Pproduction clean verify` and the packaged browser matrix, with temporary macOS idle-sleep protection and bounded commands. Run the demo browser test with `CASHBACK_SYNTHETIC_DEMO_TEST=1` and the loopback packaged URL. All three demo engines verified Secure, HttpOnly and SameSite=Lax cookies. The disposable app instances, credentials and PostgreSQL schemas were cleaned up.

Milestone 6.5 approval is pending.
