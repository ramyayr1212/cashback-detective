# Stage 5 · Testing completion

Cashback Detective · Milestone 5.5 · December 4, 2026

Stage 5 closes for the local synthetic scope. Review the [baseline requirements](01-understand.md) and [updated traceability](04-traceability.md#stage-5-verification-update) for the six verified, eight partial and two externally blocked requirements. Outstanding deliverables and hosted release gates are listed below.

## Consolidated verification

| Check | Passed | Failed | Skipped | Evidence |
| --- | ---: | ---: | ---: | --- |
| PostgreSQL backend | 62 | 0 | 0 | 5.4 clean production build, unchanged application and test code |
| Packaged Chrome 158 | 17 | 0 | 0 | 5.4 verified suite |
| Packaged Firefox 159 | 17 | 0 | 0 | 5.5 full suite with scratch wrapper |
| Packaged WebKit 27.2 | 17 | 0 | 0 | 5.4 verified suite |
| Vite Chrome | 15 | 0 | 0 | 5.4 verified suite |
| **Canonical suite executions** | **128** | **0** | **0** | Repeated cases across platforms count separately |

Frontend type checking, lint and the clean production build passed in 5.4. On resumption, those results were reused per instruction because production sources, dependencies, build configuration and assertions were unchanged. The Firefox command used temporary `caffeinate -i` with a 150-second browser deadline, keeping existing test limits. Browser, accessibility and rollback checks use synthetic data only. The focused packaged Firefox dashboard case also passed. A direct PostgreSQL numeric comparison found one published February row with INR 1,768.00 expected, 0.00 credited and 1,768.00 difference.

- **Financial accuracy** — Independent boundary tests cover decimal precision, caps, effective dates, coverage and exact credit allocation. The February packaged workflow showed ₹1,768 expected, zero credited and a ₹1,768 potential discrepancy. The package renders a synthetic cycle-level finding. [Functional and financial QA](05-testing.md)
- **Security and privacy** — Local isolation, session rotation, expiry, CSRF, supported reauthenticated deletion, response headers, input guards and redaction regression cases passed. The prior dependency scan recorded zero npm findings and three remaining Spring runtime matches. [Security QA](05-security-testing.md)
- **Browser and accessibility** — Chrome, Playwright Firefox and Playwright WebKit exercised five widths from 320 to 1440 CSS pixels. Scoped axe audits had zero violations in tested states and keyboard regressions passed. Native Safari, physical mobile devices, screen readers and full WCAG conformance remain unverified. [Browser matrix and screenshot inventory](05-accessibility-testing.md)
- **Performance and reliability** — Local readiness was 1.51 s. Dashboard browser medians were 103–204 ms across supported sizes. Median 1,000-row confirmation across ten chunks fell from 1,148 to 806 ms after V5. Ten chunks imported 10,000 transactions. The 5,000-fact reconciliation guard rejected the larger run without a publication. Duplicate, rollback, restart and connection recovery passed locally. These are bounded local measurements. [Performance QA](05-performance-testing.md)

The reproducible macOS invocation from `frontend` is `CASHBACK_BROWSER_ENGINE=firefox caffeinate -i ../scripts/with-firefox-scratch npm test`, with the packaged URL and owner-only credential file configured as in the [5.3 instructions](05-accessibility-testing.md#reproduce-the-checks). The cleanup check found zero known disposable schemas and no matching Firefox or WebKit test processes. The focused run also verified no quarantined upload originals, removal of its runtime directory and credentials, and shutdown of its application process. Legacy scratch directories created by the earlier defective harness were removed separately.

## Consolidated defect register

| Finding | Severity | Status | Reproduction, resolution and regression |
| --- | --- | --- | --- |
| False overdue refund after purchase date correction | High | Resolved | Move a purchase after its existing refund deadline. Engine and PostgreSQL cases reproduced the incorrect overdue claim. Revalidate timing and withdraw affected current results through V4. Regression covers insufficient information, publication withdrawal and draft denial. [5.1](05-testing.md#defect-and-fix) |
| Masking missed formatted account-like numbers | High | Fixed for new inputs; legacy remediation open | Import a fictional account-like value with tabs and Unicode separators. Normalize before masking and inspect the resulting preview and ledger. Parser and persisted API regression passed. [5.2](05-security-testing.md#findings-and-remediation) |
| Dependency advisories | High release priority | Mitigated; three remain | Stage 5.2 OSV runtime inventory fell from 24 to three matches after patch upgrades. Closure reviewed the remaining three advisory prerequisites and resolved artifact versions. A supported patched framework baseline and new audit remain release work. |
| Mobile navigation Escape and same-route focus | Medium | Resolved | Open by keyboard and press Escape or activate the current link. Restore focus to the toggle. Three-engine keyboard regression passed. [5.3](05-accessibility-testing.md#defects-and-fixes) |
| Inline deletion focus and expanded state | Medium | Resolved | Open deletion and cancel by keyboard. Expanded state is announced and focus returns to the trigger. Three-engine form regression passed. [5.3](05-accessibility-testing.md#defects-and-fixes) |
| Empty packaged URL broke Vite test navigation | Low | Resolved | Pass an empty packaged URL. Treat it as unset. Complete Vite regression passed. |
| Sequential scan in per-row overlap check | Medium | Resolved for measured workload | Confirm ten individually supported chunks. V5 adds a partial index and changes the predicate without changing overlap semantics. Verify both reference directions and transaction rollback. [5.4](05-performance-testing.md#database-review) |
| Firefox disposable scratch cleanup | Medium | Resolved | Launch Firefox with an initially empty scratch home on macOS. OS-provisioned directories carry deny-delete ACLs. The test wrapper creates the folders before launch under an owner-only scratch root and removes the root on exit. Packaged Firefox passed with the wrapper. |
| Missing abuse, parser and account lifecycle controls | High before private-data hosting | Open | Review current limits, quarantine and scoped deletion. Per-account limits, process isolation, account erasure, password changes and full retention controls remain pending. [5.2](05-security-testing.md#findings-and-remediation) |
| Hosted transport, storage and backup controls | Critical real-data release gate | Open | The local profile is loopback HTTP. Verify hosted HTTPS, secure cookies, encrypted data and backups, least privilege, retention and restoration before accepting real documents. |

### Legacy redaction and dependencies

The redaction patch affects normalization and supported editing paths going forward. A legacy value could remain in staged rows or historical transaction revisions and other masked-text fields written before the fix. The code review examined those write paths and complaint masking. No real historical records were inspected or modified. Before allowing private or previously imported data, inventory affected fields with a count-only scan, plan a provenance-preserving scrub or authorized deletion including retained copies, and test duplicate matching, published evidence, drafts and backup retention. Current masking patterns do not cover every form of personal data.

The executable JAR still resolves Spring Web and Web MVC 6.2.19. The reviewed paths use JSON validation codes, packaged static resources and JSON APIs. The affected HTML-escaped field rendering, functional plain-text SSE and XSLT view paths were absent. The vendor rates the three advisories Medium, Low and Medium respectively, and lists 6.2.20 as enterprise-only. Stage 5.5 changed no dependency pins. Re-audit when selecting the release framework, before adding affected paths or exposing the application. [Escaped field errors](https://spring.io/security/cve-2026-59281/) · [SSE](https://spring.io/security/cve-2026-59313/) · [XSLT views](https://spring.io/security/cve-2026-47884/)

## Stage 6 improvement backlog

| Priority and boundary | Item | Acceptance evidence |
| --- | --- | --- |
| P0 · Competition | Downloadable reconciliation reports | Authenticated owner-only export with masked identifiers, clear uncertainty, accurate amounts and accessible structure. |
| P0 · Competition | Automated monthly reconciliation | Persist scheduled job outcomes, support idempotent retries and show missing-input prerequisites. Verify late imports can trigger a traceable rerun. |
| P0 · Competition | GitHub Actions CI | Clean checkout builds the locked toolchain, runs PostgreSQL and browser gates and publishes only safe synthetic evidence. |
| P0 · Before any public demo | Synthetic-only deployment controls | Fixture-only public mode, arbitrary uploads blocked server-side, isolated resettable demo data, restricted configuration and no real issuer claims. Keep the loopback release while this gate is open. |
| P1 · Competition | Dashboard status filtering | Filter totals, chart context and findings consistently. Verify all four labels and keyboard operation. |
| P0 · Before real data | Account deletion and password changes | Reauthenticate sensitive operations, invalidate affected sessions and verify deletion and retention across active records and backups. Include legacy redaction remediation. |
| P0 · Before real data or public uploads | Rate limiting and parser resource isolation | Bounded login and upload retries, per-account quotas, isolated parsers, time and memory budgets, cleanup and retry evidence. |
| P0 · Before hosted release | Remaining advisories | Select a supported patched framework baseline and repeat dependency, behaviour and packaging verification. |
| P0 · Before real data | Hosting controls and issuer verification | Prove HTTPS, storage and backup encryption, retention and restore. Verify issuer terms and representative statement layouts before enabling issuer-specific claims. |

Stage 6 has not started. Local synthetic verification does not establish readiness for real financial data.
