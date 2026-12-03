# Stage 1 · Understand

*Every transaction. Every reward. Accounted for.*

Codex 1-Month Build Challenge · Workshop December 3, 2026 · Submission January 2, 2027

Status: proposed for user approval. The user identified Stage 1 as Understand. The remaining official stage names and definitions are pending.

## Local development environment

Observed December 3, 2026 on macOS 27.0.1 (arm64) in a workspace without a Git repository. The first inspection found an empty workspace. The follow-up found Stage 1 documentation and a local evidence screenshot that was left untouched.

| Check | Observed | Impact |
| --- | --- | --- |
| Git | Apple Git 2.54.0 | CLI available. Repository and remote setup are pending. |
| Java and compiler | Java and javac launchers on PATH. Default Java and only JDK reported by macOS is OpenJDK 26.0.1. | Install and select JDK 21 before building. |
| Node and npm | Node 26.13.1 and npm 11.20.0 | Available. Validate against the selected frontend tooling before pinning a version. |
| Python | `python3` 3.9.6. No `python` command on PATH. | Optional for fixture or reporting utilities. The proposed application and CI have no Python runtime dependency. |
| Docker and Compose | Docker CLI missing from PATH. Compose and daemon checks could not run. | Needed for the planned container workflow and local containerized PostgreSQL. |
| Maven and Gradle | Neither executable on PATH. No wrapper in the empty workspace. | Adopt a Maven Wrapper during setup to pin the build tool. |
| PostgreSQL | `psql` and `pg_isready` absent from PATH. | Local server availability is unknown. A native install is optional if Compose supplies PostgreSQL. |
| GitHub CLI and Homebrew | `gh` absent from PATH. Homebrew 6.0.5 available. | GitHub CLI is optional. |
| Application dependencies | No manifests or source files. | Spring Boot, React, Tailwind CSS, PDFBox and POI will be resolved through build manifests. GitHub Actions configuration and remote access are pending. |

## Problem statement

Credit card users can see transactions, credits and refunds on their statements but may lack a clear way to determine whether cashback was calculated correctly, credited within the applicable window, or reversed after a refund. Manual reconciliation is difficult when reward terms vary by purchase date, merchant category and billing cycle. Cashback Detective should show the user what the available evidence supports, explain uncertainty and help them assemble a dispute when warranted.

## Objectives

- Automatically flag potentially missing cashback and delayed merchant refunds once the user supplies supported statements and the evidence needed to assess them.
- Deliver an initial Flipkart Axis Bank credit card workflow for INR statements, with a trace from each result to its inputs, issuer terms and matching decision.
- Demonstrate the full import-to-report workflow by January 2, 2027 using synthetic financial data and verified issuer terms where applicable.
- Record release evidence across all eight lifecycle stages as their definitions and approvals become available.

## Target users

| Persona | Situation | Needs |
| --- | --- | --- |
| Everyday cardholder | Checks one or two statements each month | A quick view of cashback received, still pending and potentially missing. |
| Rewards optimizer | Uses multiple cards with overlapping categories and caps | Traceable calculations with rule versions, input data, exclusions and cap usage. |
| Refund tracker | Follows a return or cancellation across statement cycles | A visible outstanding amount, linked partial credits and a reviewable complaint draft. |

## Functional requirements, user stories and acceptance criteria

These criteria describe future verification. They have not been executed.

| ID | User story and required behavior | Acceptance criteria |
| --- | --- | --- |
| F01 | As a cardholder, I can import a supported PDF, CSV or Excel statement. | Representative synthetic Flipkart Axis Bank PDF fixtures and documented CSV and Excel import fixtures import with a preview and row counts. Unsupported, corrupt and password-protected files receive actionable feedback. Ambiguous rows appear for review. Reimporting the same statement does not duplicate confirmed ledger entries. |
| F02 | As a cardholder, I can inspect normalized transactions and correct ambiguous input. | Records retain source references, stable account and transaction identity, transaction/posting dates when supplied, signed amounts, currency, original description and transaction type. Missing category or date is visible. User corrections are traceable. |
| F03 | As a rewards optimizer, I can configure versioned cashback terms backed by source material. | Each version stores its source, effective period and approval state. Conflicting effective periods for equivalent applicability are flagged. Superseded versions remain reproducible. Missing or unresolved terms prevent a definitive calculation. |
| F04 | As a rewards optimizer, I can reproduce eligible cashback. | Approved rules select the applicable date basis, merchant category, exclusions, limit and billing cycle. Fixtures verify boundary dates, category exclusions, cap exhaustion, refunds and rounding. Identical inputs and rule versions yield identical results. |
| F05 | As a cardholder, I can compare expected cashback with reported credits. | The comparison supports documented individual or aggregate credit behavior. A credit is never allocated twice. The view shows expected amount, credited amount, difference, matching window and evidence for the decision. Ambiguous allocations are reviewable. |
| F06 | As a cardholder, I can distinguish confirmed matches, pending rewards, potential discrepancies and insufficient information. | A supported match is confirmed. An unmatched expectation within the applicable window is pending. An evidenced overdue, short or excess credit is a potential discrepancy. Missing terms, incomplete statement coverage or ambiguous inputs are insufficient information where they prevent a conclusion. |
| F07 | As a refund tracker, I can record an expected refund and follow it across cycles. | I can record the purchase, expected amount and a documented or user-entered due date. Matched and partial credits update the outstanding balance. Ambiguous candidates require review. A missing due date remains visible and does not produce an overdue claim. |
| F08 | As a cardholder, I can explore a dashboard and drill into a result. | Filters cover card, cycle and status. Dashboard totals reconcile with the filtered records and separate currencies. A result opens its supporting transactions, rule and status explanation. Empty states explain what input is needed. |
| F09 | As a cardholder, I can prepare an editable complaint email and supporting report. | Draft and export show the discrepancy, amounts, dates and masked card reference, with unresolved facts identified. The user can review the draft before using it. The app never sends the email automatically. |
| F10 | As a cardholder, I can run reconciliation manually or on a monthly schedule against imported data. | The scheduler records success or failure, prerequisites and the inputs used. Retries do not create duplicate results or notifications. Missing statements appear as missing inputs. Late imports can be reconciled again with traceable results. |

## Non-functional requirements

| ID | Requirement and verification |
| --- | --- |
| N01 · Confidentiality | Authenticate access and enforce record ownership across imports, exports and scheduled jobs. Encrypt traffic and stored sensitive data, including backups. Tests cover cross-account access and redaction in logs and exports. Configure retention and deletion for originals, derived records and backups. |
| N02 · Safe uploads | Validate format and content, enforce size and processing limits, isolate parser execution as appropriate and clean up temporary files after failure. Test malformed files and resource limits with synthetic fixtures. |
| N03 · Financial integrity | Use decimal arithmetic, currency-specific precision and documented rounding. Reconciliation records its transaction snapshot and rule version with a trace showing eligibility, allocation and status. Retrying the same reconciliation preserves consistent results. |
| N04 · Accessibility | Import, review, dashboard and export flows support keyboard navigation, visible focus and labels. Status is conveyed in text as well as color. Verify core flows with automated and manual accessibility checks. |
| N05 · Quality and operations | Cover parsing, calculations, access control, scheduled processing and end-to-end flows with automated tests. CI builds and tests a clean checkout. Container startup, migrations and backup restore are documented and rehearsed before a hosted release. Operational logs exclude statement contents. |
| N06 · AI and data handling | Development, CI and public demonstrations use synthetic data. The reconciliation engine is deterministic. Financial documents stay within the application unless the user explicitly consents to an external AI service. Any proposed AI feature needs a measured benefit over a deterministic baseline and its own review. |

## Scope and limitations

- The first issuer integration covers the Flipkart Axis Bank credit card in INR. Prioritize one supported text-PDF layout and explicitly documented CSV and Excel input schemas. Add additional issuers and layouts after the competition release.
- Collect the card's official terms and revision notices for the demo period before encoding rules. Verify applicability by effective date, including merchant identification, exclusions, dates, caps, billing periods, reversal treatment and credit timing. The bank publishes product information and historical revision notices. These are discovery references. The rule catalogue has yet to be validated. [Axis Bank card page](https://cug.axisbank.com/cards/credit-card/flipkart-axisbank-credit-card) · [Axis Bank revision notice](https://www.axisbank.com/docs/default-source/default-document-library/credit-card-tnc/terms-and-conditions-for-flipkart-credit-card.pdf)
- The absence of a refund transaction alone cannot establish that a refund was promised. Track expected refunds from explicit user-supplied evidence and match them against later statement credits. Refund timing comes from that evidence or a user-entered due date.

- Initial scope covers documented statement layouts and Excel extensions selected using synthetic fixtures, versioned rule configuration, reward and refund reconciliation, dashboard, complaint drafts, and monthly runs over uploaded data. Synthetic demonstration rules are explicitly labeled fictional.
- Scanned PDFs that require OCR, unsupported layouts, live bank feeds, automatic complaint submission, and currency conversion are outside the initial release. Statement text can omit merchant category codes or how an issuer batches reward credits. These omissions can prevent reconciliation.
- Actual cashback means credits found in user-supplied evidence. Missing coverage, payment entries or uncertain merchant identity cannot establish a bank error.
- Deliver a reproducible containerized release by the target date. A live deployment depends on verified hosting access and privacy controls. Keep public demonstrations limited to synthetic data.
- Initialize and maintain a meaningful Git history during authorized repository setup. Keep the evidence pack and architecture, testing, security and deployment documentation current as the project progresses. Add official lifecycle documentation after the definitions arrive.

## Success metrics

Proposed release targets. Measure them with synthetic fixtures and publish the environment, sample sizes and results in the evidence pack.

| Metric | Proposed target |
| --- | --- |
| Import accuracy | All expected transactions and reward/refund credits normalized correctly in the declared support matrix. Unsupported or ambiguous fixtures surface an explicit review state. |
| Calculation and classification | 100% of independently specified financial and status golden cases pass, including dates, caps, rounding, aggregate credits, partial refunds and missing coverage. |
| Usability | At least four of five representative trial users can import a statement, explain a flagged item and prepare a draft within ten minutes without assistance. |
| Responsiveness | p95 dashboard response within two seconds and supported statement import within 30 seconds for up to 1,000 rows and 10 MB, measured on a documented reference environment. |
| Automation and privacy | Scheduled retry tests create zero duplicate reconciliation results. Zero known unresolved critical or high-severity security findings or sensitive-data leaks in release checks. |
| Release reproducibility | A clean checkout can be built, tested and started using the documented commands. The evidence pack records the release commit and verification output. |

## Risk register

| ID | Risk | Likelihood / impact | Mitigation and trigger |
| --- | --- | --- | --- |
| R01 | Statement layout changes or omits data | High / High | Declare supported layouts, preserve source references and route unknown layouts or ambiguous rows to review. |
| R02 | Issuer terms change or are unavailable | High / High | Require sourced effective dates and explicit approval. Mark the result insufficient when applicable terms cannot be verified. |
| R03 | Delayed or aggregated credits produce false flags | High / High | Require documented windows and adequate coverage. Validate partial, aggregate and cross-cycle cases before release. |
| R04 | Reimport or retry duplicates a credit or run | Medium / High | Use stable identities, database constraints and transactional updates. Test retries and overlaps. |
| R05 | Financial data leaks through logs, exports, backups or Git | Medium / High | Use synthetic data in development, enforce ownership, minimize retention, redact logs and scan release artifacts. |
| R06 | Malformed uploads exhaust resources or expose parser bugs | Medium / High | Bound resource use, keep dependencies maintained and use safe fixture-based failure testing. |
| R07 | Hosting, official stage definitions or rule sources arrive late | Medium / High | Keep the local release independent of hosting. Track approvals and missing official inputs explicitly. |
| R08 | Month-end dates, currency precision or rounding skew totals | Medium / High | Use explicit dates, currency-aware decimals and issuer-specific rounding with boundary fixtures. |

## Recommended stack

| Layer | Recommendation | Rationale |
| --- | --- | --- |
| Application | Java 21, Spring Boot, Maven Wrapper | A modular monolith keeps upload, rules, reconciliation and access controls in one deployable backend. Select and pin a supported Spring Boot release during setup. [Spring Boot system requirements](https://docs.spring.io/spring-boot/system-requirements.html) |
| Interface | React with TypeScript, Vite and Tailwind CSS | A single web interface covers import review, dashboard filters and traceable reconciliation details. Pin a compatible Node version during setup. |
| Data and imports | PostgreSQL with Flyway, Apache PDFBox for text PDFs, Apache Commons CSV and Apache POI for spreadsheets | Database transactions and versioned migrations support repeatable imports. Format-specific parsers keep the declared support matrix testable. |
| Financial logic | Java BigDecimal, versioned rule records and a Spring scheduler with database-backed run state | Explicit rounding, source-linked rules and durable run records support repeatable calculations and monthly retries without a separate job platform. |
| Delivery and verification | Docker Compose, GitHub Actions, JUnit, Testcontainers and Playwright | Run local and CI checks against PostgreSQL, then exercise import through report export in a browser. Host a synthetic-data demo if feasible. |

Sequence the work after approval around a synthetic end-to-end workflow first, followed by verified issuer coverage, then the dashboard, automation and release checks. Prioritize PDF import and the reconciliation trace if schedule pressure appears, while retaining CSV and Excel as release requirements.

## Major decisions for approval

- Use approved, versioned rules and deterministic decimal calculations. This gives each disputed amount a reproducible explanation tied to the terms in effect.
- Treat uncertainty as an explicit result. Delays, partial coverage and ambiguous matches can otherwise turn normal activity into false discrepancy flags.
- Support known statement layouts first. A declared support matrix gives the team a measurable import contract within the challenge window.
- Keep complaint drafts under user control and monthly runs dependent on supplied statements. This avoids implying access to issuer systems or making unsupported claims on the user's behalf.
- Use containerized PostgreSQL and propose a Maven Wrapper when setup is authorized. This limits native dependencies and gives contributors and CI a reproducible baseline.
- Prioritize a verified runnable release and make hosting conditional. The public demonstration can use the same reconciliation workflow with fictional rules and synthetic statements.
