# Cashback Detective

Build a web application for reconciling credit card cashback and refunds. The project's Understand-stage requirements are in [docs/01-understand.md](docs/01-understand.md).

## Lifecycle

- Stages 1–3 are approved. [Milestone 4.1 environment setup](docs/04-build.md) is verified. Milestones 4.2 and 4.3 provide the import, ledger and reconciliation APIs. Milestone 4.5 provides the integrated web application and API package. Milestone 4.6 verified the local package. See the [completion report](docs/04-completion.md) and open requirements. Milestone 5.1 functional and financial QA is complete. See [testing results and submission gaps](docs/05-testing.md). Milestone 5.2 local security and privacy verification is documented in the [security testing report](docs/05-security-testing.md). Milestone 5.3 browser and accessibility coverage is documented in the [accessibility testing report](docs/05-accessibility-testing.md). Milestone 5.4 local benchmarks and reliability results are documented in the [performance testing report](docs/05-performance-testing.md). Stage 5 local synthetic QA is closed in the [testing completion report](docs/05-testing-completion.md). Milestone 6.1 local reconciliation downloads are documented in the [review report](docs/06-review.md). Milestone 6.2 monthly reconciliation and recovery are verified in the [review report](docs/06-review.md#milestone-62--automated-monthly-reconciliation). Milestone 6.3 dashboard filters are verified in the [review report](docs/06-review.md#milestone-63--dashboard-filtering-and-usability). Milestone 6.4 synthetic demo controls and security limits are documented in the [review report](docs/06-review.md#milestone-64--security-hardening-and-synthetic-demo). Stage 6 is closed for the local synthetic scope in the [review completion report](docs/06-review-completion.md). Milestone 7.1 release packaging and loopback synthetic verification are documented in the [deployment guide](docs/07-deployment.md). Obtain approval before installing additional system software, starting Milestone 7.2, or publishing the repository or deployment.
- Add the official eight stage names and definitions when the user supplies them. Record approvals and decisions in the evidence pack.
- Keep commits focused and document architecture, tests, security and deployment as the project advances.

## Engineering

- Use Java 21, Spring Boot, React, Tailwind CSS, PostgreSQL, Apache PDFBox, Apache POI, Docker and GitHub Actions.
- Use deterministic decimal arithmetic, versioned and sourced bank rules, traceable reconciliation inputs and explicit handling of insufficient information.
- Preserve transaction identity and make imports and scheduled runs safe to retry. Test date, cap, rounding, refund, matching and authorization boundaries.
- Validate changes through normal entry points. Record exact commands and observed outcomes. Mark unexecuted checks explicitly.

## Data handling

- Use exclusively synthetic financial data in development, tests, CI and public demos. Clearly label fictional rules.
- Never commit real financial documents, card numbers, credentials or API keys. Keep financial data out of logs and evidence.
- Obtain explicit user consent before sending financial documents to an external AI service. Propose AI features only when a measurable benefit can be verified.
- Generate complaint drafts for user review. Sending a message requires explicit authorization.

## Evidence

Use [the evidence template](docs/evidence/template.md) for each stage or meaningful work session. Record model identity and reasoning effort only if observable. Describe why the model was selected if known. Keep missing evidence visible and avoid claiming unobserved test, release or deployment outcomes.

## First issuer integration

- Focus on the Flipkart Axis Bank credit card and INR. Use issuer-published terms with verified effective dates and copies or references suitable for review. Never infer eligibility from a merchant description alone when the issuer requires information the statement omits.
- Require the user to supply an expected refund and a basis for its timing before reporting it as delayed. Show missing statement coverage and uncertain credit matches in the reconciliation trace.
- Keep private statements and generated reports outside the repository. Use the dedicated synthetic fixture directory for reviewed test files. Before committing, inspect staged files for sensitive data and credentials. Treat local evidence screenshots as private pending review.
- Maintain [the Codex usage log](evidence/codex-usage-log.md) alongside stage evidence. Capture verbatim prompts when safe, or label excerpts and redactions.
