# Stage 2 · Plan

Cashback Detective · Codex 1-Month Build Challenge

Workshop December 3, 2026 · Submission January 2, 2027

Stage 1 is approved and recorded in the initial Stage 1 commit. See the [publication history note](07-deployment.md#publication-identity-correction) for commit correspondence. This plan is pending approval. The dates below are planning targets. Stage 3, software installation and implementation require user approval. The remaining official lifecycle definitions are pending, so the milestones below are delivery milestones.

## MVP and release boundaries

Deliver one auditable INR workflow for the Flipkart Axis Bank credit card. Import synthetic statements using one declared text-PDF layout and documented CSV and XLSX schemas. Normalize purchases, credits and reversals with row provenance, allow review of uncertain fields, and reconcile cashback against actual statement credits using approved rule versions. Expose confirmed, pending, potential discrepancy and insufficient information statuses. Track explicitly expected refunds and match later full or partial credits. Show the underlying transactions and matching rationale, prepare editable complaint drafts with a masked supporting export, and run monthly reconciliation against imported statements.

Build the first vertical slice from a synthetic statement through an explained result and draft. All fixtures are synthetic. Test-only rule fixtures are labeled fictional and isolated from issuer configuration. Issuer-mode calculation requires published terms that are verified for the applicable dates. If verification is incomplete, show insufficient information and retain a synthetic demonstration. Final submission should name the supported transaction periods, formats and unresolved issuer coverage.

Defer additional issuers, OCR, live bank feeds, automatic email, campaign or promotional rule support that cannot be verified, and AI-assisted extraction. Unsupported rules or layouts must be surfaced explicitly.

## Roadmap

| Target | Work | Exit evidence |
| --- | --- | --- |
| Dec 3–6 | Close planning and approval. Collect official Axis Bank terms, revision notices and coverage dates. Agree on supported fixtures and provision build tools after approval. | Approved plan, dependency versions, rule-source matrix and synthetic fixture inventory. |
| Dec 7–13 | Build the first import-to-reconciliation slice, normalization, source-linked rule versions and calculation tests. Establish CI. | Supported PDF fixture reconciles end to end. Initial calculation and ownership checks pass on a clean checkout. |
| Dec 14–20 | Add CSV and XLSX, credit allocation, refunds and filtered dashboard. Exercise cross-cycle and duplicate cases. | Golden tests cover all four statuses, partial refunds, cap boundaries and ambiguous aggregate credits. |
| Dec 21–27 | Add monthly jobs, draft and supporting export. Harden upload, tenancy, retention and logging. Exercise backup and restore. | Scheduler retry and overlapping job tests pass, exports are reviewed, and privacy checks are recorded. |
| Dec 28–Jan 2 | Freeze scope, run release checks, rehearse a clean install, prepare demo and evidence pack. Use Dec 28–30 for recovery and keep Jan 1–2 for submission verification. | Versioned runnable release, synthetic demo, verified setup commands, release evidence and optional live URL. |

If the schedule slips, defer dashboard polish, richer reporting and live hosting first. Preserve financial correctness, explicit uncertainty, privacy, all three declared input formats and a runnable release. Use a manual run to verify reconciliation while arranging recovery for scheduler work. Report any unmet release criterion in the evidence pack.

## Feature backlog

| Priority | Deliverable | Stage 1 trace | Verification |
| --- | --- | --- | --- |
| P0 | Synthetic fixtures, text-PDF import, duplicate detection and row review | F01–F02 | Compare normalized rows and source pointers to independently authored expectations. |
| P0 | Versioned issuer terms and deterministic calculation | F03–F04 | Verify sources and effective dates before enabling production issuer rules. Golden cases cover date basis, eligibility, caps, rounding and reversals. |
| P0 | Compare rewards, allocate credits and explain status | F05–F06 | A credit is allocated at most once. Missing windows or incomplete statement coverage do not create an overdue finding. |
| P0 | Expected refund and partial-credit tracking | F07 | Reconcile split credits across cycles. Keep uncertain matches for review. |
| P0 | CSV/XLSX adapters and a minimal dashboard | F01, F08 | Each format matches its documented schema. Filters reconcile with the underlying records. |
| P0 | Draft and masked export, monthly scheduler with durable state | F09–F10 | Draft is reviewable. Failed and overlapping runs recover without duplicate results. |
| P0 | Access controls, safe uploads, clean release and evidence | N01–N06 | Cross-account and upload-limit checks pass. A clean checkout starts the synthetic demo. |
| P1 | Dashboard polish, richer exports, hosted synthetic demo | F08–F09, N05 | Proceed when release gates and schedule permit. |
| Later | More cards and layouts, OCR, live feeds | Future scope | Each has a separate support and privacy review. |

## Technology stack evaluation

| Decision | Evaluation |
| --- | --- |
| Java 21, Spring Boot and Maven Wrapper | One modular backend owns import, rule review, reconciliation and scheduling. A wrapper pins Maven. Splitting these into services adds deployment and operational work for a small release. |
| React, TypeScript, Vite and Tailwind CSS | A small typed client supports import review and dashboard filters. Keep state local where possible and avoid a second application tier. |
| PostgreSQL and Flyway | Relational constraints and transactions support duplicate detection, credit allocation and scheduler concurrency. Use PostgreSQL for local integration, CI and deployment so data behavior is exercised consistently. |
| PDFBox, Apache Commons CSV and Apache POI | Dedicated format parsers make limits and supported layouts explicit. Review ambiguous rows and reject unsupported inputs. OCR remains deferred. |
| Java BigDecimal, rule versions and a Spring scheduler | Use currency-aware decimal rounding at documented stages. Store reconciliation input identity, rule version and durable run state. A broker or external scheduler adds operational work beyond the initial needs. |
| Docker Compose and GitHub Actions | Package the application and database workflow reproducibly. Confirm supported dependency versions and pin toolchains when setup is authorized. |

**Dependency order.** JDK 21 and a pinned Maven Wrapper are required for backend builds. Verify Node and npm compatibility before pinning the frontend toolchain. Docker and Compose are needed by the selected local PostgreSQL, Testcontainers and release workflow. A global Maven install, native PostgreSQL client or server, Python upgrade, GitHub CLI and live hosting can be deferred.

## Testing strategy

- **Financial golden cases.** Independently specify the fixture inputs, source references and expected amounts and classifications. Cover instant and delayed credits, statement and rule effective-date boundaries, rounding, category exclusions, caps, reversals, partial refunds, missing periods and ambiguous aggregate credits. Require all golden cases to pass before release.
- **Parser and persistence tests.** Verify PDF, CSV and XLSX results against fixtures, including malformed and oversized input, duplicate or overlapping statements, and corrections. Use PostgreSQL integration tests for migrations, rollback, duplicate credit protection and concurrent scheduler runs.
- **Browser and accessibility checks.** Exercise import, review, filters, reconciliation details and draft export with Playwright. Verify keyboard navigation and text statuses. Measure the import, dashboard and usability targets from Stage 1 on a recorded reference environment.
- **Security and release checks.** Cover denied cross-account access, upload limits, masked exports and log redaction. Exercise clean startup, migrations, backup restoration and rollback. Store command output, versions, sample sizes and failures in the evidence pack. No application checks were run during planning.

## Security plan

- Require authentication and enforce account ownership server-side for documents, derived transactions, results, schedules and exports. Job processing must preserve the initiating account boundary.
- Limit upload type, size and parsing resources. Store uploads outside the web root, remove temporary data on success and failure, and keep only the raw inputs necessary for the retention policy. Protect transport, storage and backups. Document and test deletion.
- Avoid full card numbers and statement text in logs, telemetry, screenshots and reports. Use masked identifiers and synthetic data in fixtures, CI and public demonstrations. Review staged changes and run credential scanning in CI. Store secrets outside source control and restrict CI and deployment permissions.
- Keep issuer terms under review with effective dates and revision sources. Keep reconciliation deterministic. Sending financial documents to an external AI service requires explicit user consent. The MVP has no external AI integration.

## Deployment strategy

Package a versioned application image and Compose configuration for a local release with PostgreSQL. Document startup, database migrations, health checks and sample data load. CI should build, test and publish only from an approved release revision. Verify a clean startup and restore a synthetic backup before release. Document rollback to the prior application image and database restoration for incompatible migrations.

A live demo is optional. After hosting access and privacy controls are confirmed, deploy an isolated synthetic-only environment with HTTPS and resettable data. Disable collection of real statements on the public instance. If hosting is unavailable, submit the runnable release, synthetic walkthrough and exact verified startup instructions.

## Risk register

| Risk | Likelihood / impact | Response and trigger |
| --- | --- | --- |
| Applicable issuer terms or effective dates are unresolved | High / High | Verify published revisions before enabling issuer mode. Mark insufficient information for uncovered dates. |
| Statements omit merchant identifiers or overlap billing periods | High / High | Preserve provenance and coverage. Escalate ambiguities to review instead of assigning eligibility or duplicating credits. |
| Refund timing or aggregate credit allocation is unclear | High / High | Require evidence of the expected refund and timing. Explain candidate matches and retain uncertain results. |
| Upload processing exposes sensitive data or exhausts resources | Medium / High | Bound processing, isolate private data, validate authorization and verify redaction and deletion. Block public release for unresolved high-severity findings. |
| Setup, official stage definitions or hosting are delayed | Medium / High | Keep local release deliverable independent of hosting. Record missing tools and definitions, and track approval at each boundary. |
| End-of-month schedule compresses testing | Medium / High | Keep release buffer and defer P1 work. Flag any failed release criterion in submission evidence. |

## Approval

Approve the MVP boundaries, roadmap and planned dependencies before proceeding to Stage 3. Software installation and application implementation remain subject to explicit approval.
