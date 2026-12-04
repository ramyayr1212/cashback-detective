# Cashback Detective

Intelligent Cashback and Refund Reconciliation

*Every transaction. Every reward. Accounted for.*

Cashback Detective is a planned web application that checks imported credit card statements for potential missing cashback and delayed refunds. The first release focuses on the Flipkart Axis Bank credit card and will explain each result using the available statement data and applicable issuer terms.

## Project status

The Codex 1-Month Build Challenge workshop began December 3, 2026. Submission is due January 2, 2027. Stage 1 is approved and committed. Stages 1–3 are approved. Milestones 4.1 and 4.2 cover the verified local environment and the Spring Boot import and ledger API. Milestone 4.3 adds synthetic cashback and refund reconciliation and complaint drafts. Milestone 4.5 packages the web workspace and API into a single executable JAR. Milestone 4.6 verified the local synthetic workflow and packaged JAR. Stage 5 awaits approval.

- [Stage 1 brief, Mac audit and recommended stack](docs/01-understand.md)
- [Stage 2 roadmap and release plan](docs/02-plan.md)
- [Stage 3 design and requirement traceability](docs/03-design.md)
- [Stage 4 build and verification](docs/04-build.md)
- [Stage 4 completion report](docs/04-completion.md)
- [Stage 4 requirements traceability](docs/04-traceability.md)
- [Project instructions](AGENTS.md)
- [Codex usage log](evidence/codex-usage-log.md)
- [Evidence entry template](docs/evidence/template.md)

## Local setup

Use JDK 21, Node.js and npm, Docker Compose, and the repository's Maven Wrapper. See the [Build guide](docs/04-build.md#manual-installation-and-verification) for Mac-specific setup. If the Docker CLI is missing from PATH on macOS, add `/Applications/Docker.app/Contents/Resources/bin` to the current shell.

Create an ignored `.env` from `.env.example`, restrict its permissions and fill in a unique database password. For a local sign-in, supply `CASHBACK_LOCAL_LOGIN` and a unique `CASHBACK_LOCAL_PASSWORD` of at least 16 characters. To load the synthetic demo, set `CASHBACK_LOCAL_CURATOR=true` for that account before startup. The local profile seeds the account once and stores a password hash.

## Build and start the packaged application

Run from the repository root:

```sh
scripts/with-java21 ./mvnw -B -ntp -Pproduction clean package
docker compose up -d --wait
scripts/with-java21 java -jar target/cashback-detective-0.1.0-SNAPSHOT.jar
```

Open [Cashback Detective](http://127.0.0.1:8080/). Spring Boot serves the React UI and API on the same origin. The JAR runs with Java and PostgreSQL. Node and npm are used to build it. Sign in and select **Synthetic demo** → **Load synthetic demo**.

Stop the application with **Ctrl+C** in the Java terminal. Run `docker compose down` to stop PostgreSQL while retaining the database volume.

## Development and verification

For frontend development, run the backend with `scripts/with-java21 ./mvnw spring-boot:run`, then run `npm ci` and `npm run dev` in `frontend`. The Vite URL is `http://127.0.0.1:5173/` and proxies the API to port 8080.

Run frontend typecheck, lint and build from `frontend`. To include the PostgreSQL-backed backend tests, set `CASHBACK_RUN_DB_TESTS=1` and run `scripts/with-java21 ./mvnw -B -ntp -Pproduction clean verify` from the root while PostgreSQL is running. See the [Build guide](docs/04-build.md#milestone-45--production-integration) for browser verification and the production artifact boundaries.

## Synthetic reconciliation demo

The [synthetic dataset](fixtures/synthetic/reconciliation/README.md) and [reconciliation API guide](docs/04-build.md#api-additions) show how to reproduce the ₹1,768 cashback shortfall, matched and pending rewards, and delayed refunds. To configure the synthetic policy locally, set `CASHBACK_LOCAL_CURATOR=true` for the local account and sign in after restart. Flipkart Axis Bank terms remain unverified.

## Data handling

Use synthetic financial data in development, tests, CI and demonstrations. Keep real statements, card numbers, generated financial reports and credentials outside the repository. Any issuer rules used for a real card must be verified against official terms for the relevant dates. Complaint drafts stay under the user's control.
