# Stage 5 · Security and privacy testing

Cashback Detective · Milestone 5.2 · December 4, 2026

Testing was limited to the local packaged application, disposable PostgreSQL schemas and synthetic records. Reviewed [project instructions](../AGENTS.md), [security design](security-design.md), [requirements traceability](04-traceability.md) and [Milestone 5.1 findings](05-testing.md). Dependency services received package names and versions only. This report covers observed local controls and release restrictions.

## Findings and remediation

| Finding | Severity and evidence | Resolution |
| --- | --- | --- |
| Formatted account-like number escaped redaction | **High** if real documents are processed. Before remediation, the synthetic upload security test showed that a fictional number separated by tabs, Unicode spaces and dashes survived normalizing the description. The old order redacted before converting control characters into spaces. | Normalize control characters first and recognize Unicode separators. The parser and PostgreSQL API regressions verify masking both at preview and in persisted ledger responses. The complaint check verifies the masked last four and omission of raw identifiers. Existing stored text was not retrospectively scrubbed. |
| Maven runtime dependency advisories | **Critical and high** entries appeared in the initial dependency inventory. Advisory severity is package-level evidence. Applicability depends on runtime features and configuration. | Pinned compatible Tomcat, Jackson, pgJDBC, Commons Lang and Log4j patch versions. Reran OSV and application regressions. Three Spring Framework advisories remain, with the applicable feature paths absent in reviewed code. |
| Parser and request abuse controls | **High before hosting.** Input limits and cleanup exist. The scheduled parser shares the application process and the project has no verified resource-isolated worker, per-account import quota or login throttling. | Added bounded limit fixtures, an oversized description guard before redaction, and tests of upload and cleanup behavior. Require process isolation and request throttling before public or private-data hosting. |
| Local retention and account lifecycle | **High before processing real data.** Card and supported statement deletion are verified. Whole-account erasure, self-service password changes and a complete retained-data purge workflow are absent. | Keep the app on loopback with synthetic data. Implement account deletion, password change, retention, and backup recovery controls before hosting. |
| Hosted TLS and storage | **Critical release gate for real documents.** The tested local profile uses loopback HTTP. TLS termination, encrypted database storage and backups, and backup deletion were outside this test environment. | Require independently verified HTTPS, secure cookies over HTTPS, storage and backup encryption, least-privilege access and backup retention before accepting private data. |

## Local verification and reproduction

| Area | Local synthetic procedure | Expected and observed behavior |
| --- | --- | --- |
| Authorization and tenant separation | Sign in as two test accounts. Create a fixture card, import, finding and draft on one account. Read the protected resources or request deletion as the other. | Anonymous API requests receive 401. Foreign resources and deletion return 404. Curator-only mutations deny an ordinary account. The unauthorized user receives no financial record. |
| Session rotation, invalidation and expiry | Use the embedded HTTP test to obtain a session before login, sign in, then retry the original cookie. Sign out and retry the authenticated cookie. In the test server only, set inactivity to two seconds and retry after an idle interval. | Login rotates the identifier. The old ID, logged-out cookie and server-expired cookie return 401. The configured thirty-minute application default was preserved. |
| CSRF and reauthentication | Submit authenticated mutations without the CSRF token, then repeat with the valid token. Try owner deletion using the wrong password before using the correct one. | Missing CSRF returns 403. Wrong reauthentication returns 403. Correct reauthentication removes the card, supported statements, transactions and derived runs. |
| Password storage and SQL input | Verify a BCrypt cost-10 hash in the integration test database. Authenticate a synthetic account whose name contains an apostrophe using the normal HTTP login path. Review JDBC value bindings. | A BCrypt hash is stored. Exact quoted input is treated as account data. No unmatched record or raw credential is returned. |
| Type, size and parsing limits | Submit mismatched extension/content, unsupported extension, missing or empty multipart, corrupt PDF/XLSX/CSV, a 10,000,001-byte synthetic upload, a 65-byte fixture against a 64-byte test limit, a 26-page blank PDF and an archive with 129 tiny parts. | Unsupported intake and oversized uploads are rejected. Malformed supported formats fail asynchronously without accepted rows. Bounded PDF and archive fixtures hit limits. Suspicious filename input cannot select a filesystem destination. |
| Formula and markup handling | Use the generated XLSX formula fixture. Enter harmless HTML-like text in a synthetic transaction correction and inspect the rendered ledger. | Formula cells are rejected in XLSX. The browser shows the markup literally and creates no element. Downloadable spreadsheet exports remain absent. Future exports require formula-safe output handling. |
| Private file cleanup | Observe the app-generated quarantine location for failed parsers and explicit discard/deletion. | Failed uploads leave no generated original. The private directory uses owner-only access. Originals are outside the static asset root. A confirmed statement that shares provenance requires card-level deletion. |
| Error and header sanitization | Send malformed JSON carrying a fictional marker. Inspect the HTTP result, packaged CSP and response headers. Probe the documented private paths using a local test account. | API sends a stable problem code and request ID without the payload or exception trace. Packaged tests confirm same-origin CSP, DENY frame protection, nosniff, HttpOnly and SameSite=Lax. Private file requests return 404. |
| Privacy canaries and package | Inspect application logs after processing a bounded synthetic CSV with a distinct content marker. Inspect the JAR file inventory and its own packaged resources. | The browser fixture’s synthetic merchant text and the malformed-input marker were absent from the captured server log. Packaged application resources excluded local environment files, configured local secrets, private input storage and source maps. This sample does not establish that every code path redacts logs. The app serves the generated shell and assets only. |

Focused reproductions use [UploadSecurityTest](../src/test/java/com/cashbackdetective/UploadSecurityTest.java), [LedgerIntegrationTest](../src/test/java/com/cashbackdetective/LedgerIntegrationTest.java) and the [packaged browser suite](../frontend/tests/packaged.spec.ts). The pre-fix upload test run had one failure in five cases. The raw input bound is an additional preventive guard for redaction. It keeps extreme raw descriptions out of the redaction matcher while preserving existing normalization for supported fields.

## Dependency audit

npm audit returned zero findings across 218 resolved dependency entries, including development tooling. OSV batch queries covered 69 resolved Maven runtime coordinates. The initial result had 24 package-advisory matches. The post-patch result had three, all on Spring Framework 6.2.19. The audit reports point-in-time matches for the resolved dependency versions. It does not scan the Java runtime, Docker base image OS or the host.

| Package family | Before | After | Post-audit result |
| --- | --- | --- | --- |
| Tomcat embedded | 10.1.55 | 10.1.62 | Seven initial matches cleared for resolved artifacts. [Tomcat advisory list](https://tomcat.apache.org/security-10) |
| Jackson BOM | 2.21.4 | 2.21.7 | Eleven initial matches cleared across core and databind. [Jackson databind advisories](https://github.com/FasterXML/jackson-databind/security/advisories) |
| PostgreSQL JDBC | 42.7.11 | 42.7.12 | One initial match cleared. [pgJDBC security notes](https://jdbc.postgresql.org/security/) |
| Commons Lang | 3.17.0 | 3.18.0 | One initial match cleared. |
| Log4j BOM | 2.24.3 | 2.25.5 | One initial match cleared. |
| Spring Web and MVC | 6.2.19 | 6.2.19 | Three matches remain. The reviewed app routes do not render XSLT views, SSE fragments, or HTML-escaped Spring field errors. The supported 6.2 fixed release requires enterprise access. Plan a supported framework upgrade before hosting. [XSLT advisory](https://spring.io/security/cve-2026-47884/) · [SSE advisory](https://spring.io/security/cve-2026-59313/) · [escaped errors advisory](https://spring.io/security/cve-2026-59281/) |

App-level exploitation of the remaining advisories was not demonstrated. They remain tracked dependency findings. Keep a local synthetic-only deployment and avoid adding the affected framework features until the dependency is patched.

## Verification results

| Check | Passed | Failed | Skipped |
| --- | ---: | ---: | ---: |
| Complete Maven suite with PostgreSQL enabled | 60 | 0 | 0 |
| Packaged Playwright suite | 10 | 0 | 0 |
| Vite Playwright suite | 8 | 0 | 0 |
| Total executions | 78 | 0 | 0 |

The Vite run repeats eight workspace cases against a different frontend serving mode. The clean Maven production build, frontend type check and lint passed. The browser suites finished in 7.7 seconds and 6.3 seconds, respectively. Long-running verification used bounded subprocesses under temporary `caffeinate -i` protection. Git ignore checks confirmed exclusion of the root environment file, frontend local environment file and quarantined statements. A shipped-application resource inventory and local-secret check passed for the executable JAR.

The hosted deployment gates remain open. Keep demonstrations local and synthetic. Before accepting private data, verify hosted transport and storage protections, add abuse controls and account lifecycle workflows, and rerun dependency and runtime checks on the chosen deployment stack.
