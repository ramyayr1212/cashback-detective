# Cashback Detective

Intelligent Cashback and Refund Reconciliation

*Every transaction. Every reward. Accounted for.*

Cashback Detective is a planned web application that checks imported credit card statements for potential missing cashback and delayed refunds. The first release focuses on the Flipkart Axis Bank credit card and will explain each result using the available statement data and applicable issuer terms.

## Project status

The Codex 1-Month Build Challenge workshop began December 3, 2026. Submission is due January 2, 2027. Stage 1 is approved and committed. Stages 1–3 are approved. Stage 4 is at Milestone 4.1 environment setup, with manual installation and verification pending after a Homebrew failure.

- [Stage 1 brief, Mac audit and recommended stack](docs/01-understand.md)
- [Stage 2 roadmap and release plan](docs/02-plan.md)
- [Stage 3 design and requirement traceability](docs/03-design.md)
- [Milestone 4.1 environment setup and verification](docs/04-build.md)
- [Project instructions](AGENTS.md)
- [Codex usage log](evidence/codex-usage-log.md)
- [Evidence entry template](docs/evidence/template.md)

## Local setup

See the [Build guide](docs/04-build.md#manual-installation-and-verification) for Apple Silicon installation and verification commands. With JDK 21 selected, run `./mvnw --version` from the repository root. The wrapper pins Maven 3.9.16. Use `.env.example` as the local configuration template once runtime wiring is available. Application startup instructions will be added after implementation.

## Data handling

Use synthetic financial data in development, tests, CI and demonstrations. Keep real statements, card numbers, generated financial reports and credentials outside the repository. Any issuer rules used for a real card must be verified against official terms for the relevant dates. Complaint drafts stay under the user's control.
