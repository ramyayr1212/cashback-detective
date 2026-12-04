# Cashback Detective

Intelligent Cashback and Refund Reconciliation

*Every transaction. Every reward. Accounted for.*

Cashback Detective is a planned web application that checks imported credit card statements for potential missing cashback and delayed refunds. The first release focuses on the Flipkart Axis Bank credit card and will explain each result using the available statement data and applicable issuer terms.

## Project status

The Codex 1-Month Build Challenge workshop began December 3, 2026. Submission is due January 2, 2027. Stage 1 is approved and committed. Stages 1–3 are approved. Milestones 4.1 and 4.2 cover the verified local environment and the Spring Boot import and ledger API. Milestone 4.3 adds synthetic cashback and refund reconciliation and complaint drafts. Milestone 4.4 adds the web workspace. Milestone 4.5 awaits approval.

- [Stage 1 brief, Mac audit and recommended stack](docs/01-understand.md)
- [Stage 2 roadmap and release plan](docs/02-plan.md)
- [Stage 3 design and requirement traceability](docs/03-design.md)
- [Milestone 4.1 environment setup and verification](docs/04-build.md)
- [Project instructions](AGENTS.md)
- [Codex usage log](evidence/codex-usage-log.md)
- [Evidence entry template](docs/evidence/template.md)

## Local setup

See the [Build guide](docs/04-build.md#manual-installation-and-verification) for installation and verification. From the repository root use `scripts/with-java21 ./mvnw --version`. Prepare an ignored `.env` from `.env.example` with a random database password, then run `docker compose up -d --wait`. For a synthetic-only local login, set `CASHBACK_LOCAL_LOGIN` and a unique `CASHBACK_LOCAL_PASSWORD` of at least 16 characters in the ignored `.env` before the first boot. The backend creates the account once and stores a password hash.

```sh
CASHBACK_RUN_DB_TESTS=1 scripts/with-java21 ./mvnw -B -ntp clean verify
scripts/with-java21 java -jar target/cashback-detective-0.1.0-SNAPSHOT.jar
```

The default API base is `http://127.0.0.1:8080/api/v1`. See the [Build guide](docs/04-build.md#milestone-42--backend-development) for input schemas and API workflow. On Apple Silicon, add `/Applications/Docker.app/Contents/Resources/bin` to the current shell's PATH if the Docker CLI is unavailable.

## Start the web workspace

Start PostgreSQL and the backend using the commands above. For the synthetic demo, set `CASHBACK_LOCAL_CURATOR=true` in your ignored `.env` before starting the backend.

In a separate terminal:

```sh
cd frontend
npm ci
npm run dev
```

Open [the local web workspace](http://127.0.0.1:5173/). Vite proxies `/api` to the loopback backend on port 8080. Sign in with the local account you configured, then choose **Synthetic demo** and **Load synthetic demo**. The preloaded policy is fictional, and the displayed amounts come from the backend.

Run `npm run typecheck`, `npm run lint` and `npm run build` in `frontend`. Browser tests and their local credential-file setup are documented in the [Build guide](docs/04-build.md#milestone-44--frontend-development).

## Synthetic reconciliation demo

The [synthetic dataset](fixtures/synthetic/reconciliation/README.md) and [reconciliation API guide](docs/04-build.md#api-additions) show how to reproduce the ₹1,768 cashback shortfall, matched and pending rewards, and delayed refunds. To configure the synthetic policy locally, set `CASHBACK_LOCAL_CURATOR=true` for the local account and sign in after restart. Flipkart Axis Bank terms remain unverified.

## Data handling

Use synthetic financial data in development, tests, CI and demonstrations. Keep real statements, card numbers, generated financial reports and credentials outside the repository. Any issuer rules used for a real card must be verified against official terms for the relevant dates. Complaint drafts stay under the user's control.
