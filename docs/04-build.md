# Stage 4 · Build

Stage 3 approved. Milestone 4.1 is verified. The previously failed Homebrew installation was resolved by manual vendor installations.

## Milestone 4.1 · Environment check

| Check | Observed December 3, 2026 | Disposition |
| --- | --- | --- |
| Host | macOS 27.0.1, Apple Silicon arm64 | Select ARM64 installers and container images. |
| Java | OpenJDK and javac 26.0.1. Java inventory lists only 26.0.1. | Add JDK 21 alongside the existing installation and select it in the project shell. |
| Maven | No global `mvn`. Wrapper smoke test returned Apache Maven 3.9.16 using Java 26.0.1. | Repo-local Wrapper 3.3.4 pins Maven 3.9.16 and its SHA-256. Recheck under JDK 21 before backend development. |
| Node and npm | Node 26.13.1, npm 11.20.0. Node reports darwin arm64. | Vite 8.4.1 metadata declares `^20.19.0 || >=22.12.0`; Node 26.13.1 satisfies this range and installed npm executed successfully. Package installation and a React/Tailwind build remain pending frontend scaffolding. [Vite prerequisites](https://vite.dev/guide/) |
| Containers | Docker and `psql` absent from PATH. Docker.app absent at the standard system and user Applications paths. | Docker Desktop supplies the engine and Compose. Use containerized PostgreSQL. |
| Other tools | Git 2.54.0, Homebrew 6.0.5, Python 3.9.6. | No global Maven, native PostgreSQL or Python changes needed. |

## Approved installation attempt

The Mac reported an Apple M5 (arm64), macOS 27.0.1 build 26A434, 24 GB RAM and 336 GiB available on the data volume. Homebrew 6.0.5 ran from /opt/homebrew, retrieved metadata and fetched OpenJDK 21.0.13.1 and its dependency bottles over HTTPS with checksum verification. No certificate error was observed during those downloads.

Homebrew classified this macOS 27 build as prerelease and Tier 2. The approved JDK installation exited with `unknown install step: run` during Fontconfig post-installation. Homebrew reported seven dependency packages present afterward, including Fontconfig. The JDK formula was absent. Java and javac outside the project still reported 26.0.1. Node 26.13.1 and npm 11.20.0 were unchanged. No package cleanup or security changes were made.

Docker Desktop for Apple Silicon meets the architecture and memory requirements. Docker documents support for generally available macOS releases, and support for this particular build could not be confirmed. The cask fetch was stopped after the JDK failure and Docker Desktop was not installed. [Docker Mac requirements](https://docs.docker.com/desktop/setup/install/mac-install/) · [Docker support policy](https://docs.docker.com/support/)

## Manual installation and verification

Install Eclipse Temurin JDK 21 for macOS AArch64 using its official installer. For Docker Desktop, use Docker's official Apple Silicon installer and complete first-run setup manually. If the installer or the engine rejects the macOS build, stop and use a vendor-supported macOS environment before continuing. [Temurin 21 downloads](https://adoptium.net/temurin/releases/?version=21&os=mac&arch=aarch64) · [Docker Desktop installer](https://docs.docker.com/desktop/setup/install/mac-install/)

After installation, select JDK 21 in the current project shell to preserve the existing Java 26 default:

```sh
export JAVA_HOME="$(/usr/libexec/java_home -v 21)"
export PATH="$JAVA_HOME/bin:$PATH"
java -version
javac -version
./mvnw --version
docker --version
docker compose version
docker info --format '{{.ServerVersion}}'
```

The user completed both manual installations. The project launcher `scripts/with-java21` selected Temurin 21.0.13.1 for Java, javac and the Maven Wrapper (3.9.16). Outside the launcher, Java remained 26.0.1. Node 26.13.1 and npm 11.20.0 were unchanged. Docker CLI was accessed through the app bundle in the project shell. Docker Engine 29.10.1 (arm64), context desktop-linux and Compose v5.8.1 were verified. The sandbox denied access to the engine socket; the normal approval path allowed verification.

Compose pins PostgreSQL 17.12 by tag and digest, publishes only to loopback and uses an authenticated health check. The local `.env` was created with a random password, mode 600, and confirmed ignored. `docker compose config --quiet` and `docker compose up -d --wait` passed. Authenticated SQL returned PostgreSQL 17.12, database cashback_detective and query value 1. To initialize a fresh local configuration, copy the example with restrictive permissions and fill the blank password with a unique random value before starting Compose.

## Repository configuration and checks

- `mvnw` and `mvnw.cmd` are Apache Maven Wrapper 3.3.4 script-only launchers. The wrapper downloads the pinned Maven release on first use. The upstream wrapper ZIP was checked against Maven Central's published SHA-1. The Maven archive was checked against its published SHA-512 before recording its SHA-256 in the properties file. [Apache Maven Wrapper](https://maven.apache.org/tools/wrapper/)
- `.env.example` declares the proposed local runtime contract with a blank database password, loopback service address, ignored private data directory and proposed upload limits. The application and Compose wiring come in later milestones. Keep the populated `.env` out of Git.
- `sh -n mvnw`, wrapper version smoke test in temporary storage, Node and npm version and engine checks, and Git ignore checks ran successfully. Initial sandboxed artifact download failed DNS resolution. The escalated download initially found no wrapper SHA-512 sidecar, then used the available published checksums. The smoke test used Java 26, so Java 21 verification, Docker engine and Compose checks remain open.

No application was compiled, tested or started in Milestone 4.1 so far. There is no local application URL yet.

## Milestone 4.2 · Backend development

### Implemented backend slice

Spring Boot 3.5.16 runs on Java 21. Flyway migrations provision accounts, cards, statement uploads and source rows, ledger entries and immutable revisions, plus minimal audit events. Spring JDBC keeps SQL, composite ownership constraints and transaction boundaries explicit. The backend implements JSON session and CSRF handling, card creation and listing, multipart imports, preview and confirmation, ledger lists and corrections, and reauthenticated deletion.

Import is asynchronous. A database row lock claims one queued job at a time. The transaction is rolled back on interruption, so a job can be retried with its staged file. Input is bounded and placed under a private generated filename. The raw file is removed after parsing commits, including failed imports. Expired drafts and orphaned uploads are swept. Exact repeats use a card-scoped keyed digest. Matching references can share an existing ledger record only when the normalized original values agree. Ambiguous overlap is held for review and a user may explicitly confirm a distinct row. Ledger amounts use BigDecimal and NUMERIC(19,2). Purchases are positive and cashback and refund credits are negative.

### Supported input contract

Use synthetic INR data. Columns, in order, are `posted_on,purchase_on,description,amount,kind,reference`. Purchase date and reference may be empty. Posted and purchase dates use ISO format, amounts allow up to two decimal places, and kinds are PURCHASE, CASHBACK_CREDIT, REFUND_CREDIT, REVERSAL and OTHER. Supported format variants in this milestone are UTF-8 RFC 4180 CSV, XLSX with one sheet and ISO date strings, and a text PDF with the same pipe-delimited header on each page. Example synthetic row:

```text
2026-11-09,2026-11-08,Synthetic Books,100.10,PURCHASE,demo_1
```

The PDF layout has only been verified with a generated fixture. No issuer layout was inferred. The current Excel scope is XLSX. Scans, encrypted PDFs, workbook formula cells, macros and indirect external links are outside the supported input contract. Unparseable rows require correction or exclusion. An excluded row prevents a complete coverage assertion.

### Local API workflow

1. GET `/api/v1/session`, retain the session cookie and set the returned CSRF token in its named header for the login POST. After login, refresh the token.
2. POST `/api/v1/cards` with a SYNTHETIC product key and nickname. POST multipart `file` to `/api/v1/cards/{card}/statements`, optionally supplying both coverage dates. Poll the statement URL and list its rows once it reaches PREVIEW.
3. PATCH a row with the latest statement revision and a corrected entry or exclusion. POST `/api/v1/statements/{id}/confirm` with that revision and optional `coverageComplete`. If an overlap is uncertain, correct or exclude it, or provide explicitly confirmed `distinctRows`.
4. Query `/api/v1/cards/{card}/transactions`. Corrections use the current transaction revision and a reason. Lists currently use UUID cursors and filter transactions by date bounds.
5. DELETE an unconfirmed statement to discard it. DELETE a confirmed statement or a card with a JSON `password` for reauthentication and a CSRF token. Deletion completes synchronously with 204. A confirmed statement whose original row is referenced by another import returns a conflict; card-level deletion removes the full ledger and historical revisions.

### Observed verification

On December 4, 2026, `CASHBACK_RUN_DB_TESTS=1 scripts/with-java21 ./mvnw -B -ntp clean verify` passed with 10 tests, zero failures, zero errors and zero skips. Five parser cases covered CSV/XLSX/PDF, decimal preservation, masking, formula rejection, invalid rows and row limits. Five Spring/PostgreSQL cases covered CSRF, ownership, format rejection, quarantine cleanup, review revisions, exact and ambiguous duplicate handling, and deletion with reauthentication. Integration tests create and remove a dedicated synthetic schema. A packaged-JAR smoke test applied both migrations on loopback and observed HTTP 200 for session state and 401 for anonymous card access. The smoke server was stopped afterward. PostgreSQL remains available in Compose.

### Boundaries for subsequent milestones

Milestone 4.2 implements the import and ledger foundations. Rule configuration and cashback calculations belong to 4.3. Refund matching, dashboards, complaint drafts, reports, account deletion jobs, frontend, and monthly reconciliation remain pending. The backend has no issuer rules or real document fixtures. Parser limits cover size, rows, page count, PDF output and XLSX expansion. Strong process isolation and public-facing abuse controls remain necessary before hosted private-data intake. Local Compose credentials are for development; a hosted database requires a separate least-privilege application role.

## Milestone 4.3 · Cashback and refund reconciliation

### Implemented

Flyway V3 adds account-scoped rule versions, merchant evidence, refund expectations, reviewed credit links, immutable reconciliation runs, published cycle pointers, findings and one-credit-per-run allocation constraints. The engine uses Java `BigDecimal` and the API returns computed monetary fields as decimal strings. Each cashback finding reports an aggregate cycle status with per-purchase expected calculations, separate observed credits and source IDs. Refund findings report the expectation, due date basis, linked credits and unresolved candidates.

### API additions

All paths are under `/api/v1`. Use the existing session cookie and CSRF token. Configure `CASHBACK_LOCAL_CURATOR=true` for the explicit local account if it should create and approve synthetic rules. Restart and sign in again to refresh the role. No issuer rule activation exists in this milestone.

| API | Behavior |
| --- | --- |
| GET/POST `/rules`; GET/POST `/rules/{id}/versions`; POST `/rules/{id}/versions/{version}/approval` | List account rule sets and versions. Curator writes, half-open date ranges, source and review note. |
| PUT `/cards/{card}/transactions/{transaction}/classification` | Review merchant and category evidence for a ledger revision, with optional explicit exclusion. |
| GET/POST `/cards/{card}/refunds`; PATCH `/refunds/{id}` | View expectations and current findings. Set expected amount, optional due date, timing basis and evidence. One case per purchase. |
| GET `/cards/{card}/credit-links`; PUT `/cards/{card}/credit-links/{credit}` | Review one ledger credit UUID and its revision. Stage 3 used the proposed revision ID in the path; the implementation takes the existing ledger UUID in the path and its numeric `ledgerRevision` in the body. `revision: 0` creates a decision. Supply CASHBACK with a cycle start-date subject, REFUND with a refund UUID, PURCHASE_ADJUSTMENT with a purchase UUID, or EXCLUDED with no subject key. |
| POST `/cards/{card}/runs`; GET `/runs/{id}`; GET `/runs/{id}/results` | Run one canonical cycle with `periodStart`, `periodEndExclusive`, `asOf` and an `Idempotency-Key` header. New run returns 202 with a completed state and poll URL. Equivalent input returns the existing run with 200. Reusing a key for a different request returns 409. |
| GET `/results/{id}`; GET `/discrepancies`; GET `/discrepancies/{id}`; GET `/dashboard` | Fetch explainable findings and current summaries. Dashboard keeps cashback and refund totals separate and counts unknown expected amounts. |
| POST `/complaint-drafts` | Accept `resultIds` from one card's currently published overdue shortfalls. Return editable subject, body and masked supporting evidence. |

### Observed verification

On December 4, 2026, `CASHBACK_RUN_DB_TESTS=1 scripts/with-java21 ./mvnw -B -ntp clean verify` passed on Java 21 and PostgreSQL 17.12. **25 passed, 0 failed, 0 errors, 0 skipped**. This includes 13 reconciliation unit tests, 7 PostgreSQL-backed API tests and 5 parser tests. The integration suite applied V1–V3 to an isolated synthetic schema and exercised the full [synthetic dataset](../fixtures/synthetic/reconciliation/README.md), including the INR 1,768.00 shortfall, repeat-run identity, stale decisions, authorization, CSRF, draft generation and deletion of derived results. A JVM warning about Mockito's dynamic test agent was observed. Compilation and packaging succeeded.

### Remaining limits

Only labeled synthetic policies can be approved. This milestone does not verify actual Flipkart Axis Bank rules or statement layouts. It supports one INR card cycle per run, monthly caps and posted-date rules. Cross-cycle review uses multiple runs and whole credit entries; splitting one credit across separate subjects is deferred. Synchronous runs are bounded to 5,000 ledger entries. Later milestones cover the React UI, scheduled reconciliation, downloadable reports and production-readiness checks.

## Milestone 4.4 · Frontend development

### Implemented

The frontend uses React 19.3.1, TypeScript 6.0.3, Vite 8.4.1, Tailwind 4.3.5 and Lucide icons. Direct dependencies and the npm lockfile are pinned. Verified the installed Node 26.13.1 and npm 11.20.0 with the engine constraint, package installation and build. The React workspace uses hash routes and a same-origin Vite proxy at `http://127.0.0.1:5173/` with target `http://127.0.0.1:8080`.

The site includes landing and sign-in, overview and monthly chart, statement upload and review, transaction ledger, cashback analysis, refund tracking, discrepancy findings and details, complaint drafts, rules and settings. It supports upload progress, conservative import confirmation, row revision handling, evidence links, reviewed credit matching and reauthenticated deletion. The demo imports existing fixtures and drives actual rules, ledger and reconciliation API calls. It requires a local curator and labels fictional data. An issuer-policy case intentionally shows insufficient information.

CSRF values are kept in memory and refreshed after login. The server session cookie follows existing controls. The web client clears its workspace on session expiry. The existing GET `/session` now includes one additive `canCurate` capability. Server-side role checks remain authoritative.

### Verification commands

With PostgreSQL running, start the backend as documented in the [README](../README.md#local-development-prerequisites). Browser tests require a local synthetic curator account. Set `CASHBACK_TEST_CREDENTIAL_FILE` to an owner-only file outside Git with JSON keys `login` and `password`. The suite creates or changes synthetic records, so use a disposable development schema. Set `CASHBACK_BROWSER_CHANNEL=chrome` to use installed Chrome. Otherwise provision Playwright Chromium with `npx playwright install chromium` if it is unavailable.

```sh
cd frontend
npm ci
npm run typecheck
npm run lint
npm test
npm run build
```

For screenshots, explicitly set `CASHBACK_CAPTURE_EVIDENCE=1` when running browser tests. The desktop and mobile screenshots are stored under the ignored `evidence/screenshots` directory. They show synthetic data only.

### Remaining limits

The demo is an authenticated local workflow. A public demo profile and production packaging of the static bundle with Spring Boot remain pending. Account deletion, password changes, scheduled reconciliation and report downloads have no user-facing actions in this milestone. Issuer approval is unavailable. Browser verification covered Chrome. Automated accessibility checks cover specific rendered screens and do not establish full WCAG conformance or replace screen-reader testing.

### Observed verification

On December 4, 2026, frontend type checking, ESLint and the Vite production build succeeded. The final bundle measured 310.56 kB of JavaScript and 20.83 kB of CSS before gzip. Chrome 158.0.8127.107 ran eight Playwright tests against a real Spring Boot process and disposable PostgreSQL 17.12 schema. Final result was **8 passed, 0 failed, 0 skipped**. The backend clean verification compiled, packaged and ran **25 tests with 0 failures, 0 errors and 0 skips**. It also checked the session capability for curator and regular accounts.

The browser suite verified sign-in, expiry, import validation, row correction, duplicate files, card deletion, all four cashback states, refunds, draft copying, and recovery from network and server errors. No horizontal overflow was observed at 390 or 320 pixels. The scoped axe WCAG 2.0/2.1 A/AA audits found zero violations on the landing page and the populated desktop and mobile overview. An earlier audit caught a visible-brand and accessible-name mismatch, which was corrected. Test servers stopped and the isolated browser schema and temporary credentials were removed afterward.

Local screenshots are `evidence/screenshots/milestone-4.4-dashboard-desktop.png` at 1440 × 1050 and `evidence/screenshots/milestone-4.4-dashboard-mobile.png` at 390 × 2639 from a 390 × 844 viewport.

## Milestone 4.5 · Production integration

### Packaging and startup

The Maven `production` profile runs `npm ci` from the committed lockfile, type-checks and builds Vite output under `target/frontend`, then embeds only the HTML shell and generated JavaScript and CSS under `BOOT-INF/classes/web/`. Spring Boot serves the shell from `/` and the fingerprinted assets from `/assets/`. Hash routes survive reload without a server-side catch-all. The root has a revalidation cache policy. Fingerprinted assets have public immutable caching. API responses use the existing session, CSRF and security cache behavior.

The frontend and backend verification commands and the packaged startup and shutdown are in the [README](../README.md#build-and-start-the-packaged-application). The packaged application is at `http://127.0.0.1:8080/`.

### Verification modes

Use the synthetic curator and owner-only credential file described in the Milestone 4.4 browser setup. Start the packaged JAR against a disposable PostgreSQL schema. From `frontend`, set `CASHBACK_PACKAGED_URL=http://127.0.0.1:8080` and run `npm test` to exercise the complete browser suite and packaged-only assertions. Without that variable, the suite uses Vite. `CASHBACK_TEST_VITE_PORT` overrides the development verification port if needed.

Only the public build artifacts are served. Default Spring static resource mappings are disabled. The HTML CSP allows same-origin scripts, styles, images and API connections with frame, object and base restrictions. API and asset responses retain a restrictive CSP. No inline-script exception, source maps, database credential file, or private storage is served or shipped in the JAR.

### Observed verification

On December 4, 2026, two clean production builds on Java 21 and the pinned npm dependencies produced byte-identical JARs. SHA-256 was `a0ba5f05007e27acc39fd7e0882d95e93cc41e1afe4e930c96439c139dcb2607`. The JAR inventory contained the HTML shell and two hashed frontend assets as its only public UI resources. It had no environment files, private-data files, loose financial fixtures or source maps.

| Check | Observed |
| --- | --- |
| Frontend typecheck, ESLint and production build | Passed. |
| Backend clean verification | 25 passed, 0 failed, 0 errors, 0 skipped. |
| Vite browser regression | 8 passed, 0 failed, 0 skipped. |
| Isolated packaged accessibility audit | 1 passed in 2.2 seconds overall. The test itself took 954 ms. |
| Final packaged browser suite | 10 passed, 0 failed, 0 skipped in 6.4 seconds. |
| Database and demo | Authenticated PostgreSQL 17.12 query verified Flyway V1–V3. The persisted February synthetic cashback finding was POTENTIAL_DISCREPANCY with INR 1,768.00 expected, INR 0.00 credited and INR 1,768.00 difference. |

The packaged browser tests exercised uploads, review and confirmation, the synthetic reconciliation workflow, refunds and complaint drafts. They also verified hash-route reload, same-origin asset and API loading, CSP, cache behavior, HttpOnly and SameSite=Lax session cookies, rejection without CSRF and 404s for attempted private configuration and data paths. The first packaged security test looked for a new Set-Cookie header after the client had already received and stored the session cookie. It now inspects the stored cookie.

### Accessibility timeout diagnosis

The intermittent timeout at AxeBuilder frame evaluation coincided with macOS idle sleep at 13:54:10 IST and a wake at 14:04:11 IST, the same time the test failure was logged. The process check found no orphaned Playwright worker from that run. The existing scoped audit passed once before the resumed investigation and again in a fresh context under a temporary macOS `caffeinate -i` assertion. The isolated run had a 60-second external deadline and the subsequent full suite had a 90-second external deadline. Playwright's 45-second test timeout and every axe assertion were preserved. On macOS, `caffeinate -i npm test` can prevent idle sleep for the duration of a browser run.

The packaged test instance was stopped, and its disposable schema and temporary credentials were removed. The existing PostgreSQL service remained healthy. The verified runtime is local loopback HTTP. Hosted HTTPS, release deployment, report downloads and scheduled reconciliation remain outside this integration. Issuer policies remain unverified.

## Milestone 4.6 · Final Build verification

The packaged application passed 25 backend tests, 8 Vite browser tests and 10 packaged browser tests. Type checking, linting and the frontend build passed. Two clean production builds produced an identical executable JAR. The packaged browser verified the synthetic workflow and PostgreSQL confirmed the persisted INR 1,768.00 potential shortfall. Desktop and mobile screenshots were captured through the packaged Spring Boot URL and remain Git-ignored.

See the [Stage 4 completion report](04-completion.md) for commands, observed results, artifact checksum and evidence locations. The [requirements traceability matrix](04-traceability.md) distinguishes six verified requirements and ten partial requirements within the approved scope. Stage 5 approval is pending.
