# Cashback Detective

Intelligent Cashback and Refund Reconciliation

*Every transaction. Every reward. Accounted for.*

Cashback Detective checks imported credit card statements for potential missing cashback and delayed refunds. The packaged application supports statement review, evidence-based findings, masked reports and drafts, and opt-in monthly reconciliation. The local competition candidate uses fictional data and synthetic rules. Flipkart Axis Bank statement layouts and reward terms remain unverified.

## Project status

The Codex 1-Month Build Challenge workshop began December 3, 2026. Submission is due January 2, 2027. Milestone 7.1 verified release packaging and loopback deployment for the synthetic competition scope. See the [Stage 6 completion report](docs/06-review-completion.md) for verified features, remaining risks and the Stage 7 checklist. Hosted deployment and real financial-data use remain gated.

- [Stage 1 brief, Mac audit and recommended stack](docs/01-understand.md)
- [Stage 2 roadmap and release plan](docs/02-plan.md)
- [Stage 3 design and requirement traceability](docs/03-design.md)
- [Stage 4 build and verification](docs/04-build.md)
- [Stage 4 completion report](docs/04-completion.md)
- [Requirements traceability](docs/04-traceability.md)
- [Stage 5 testing closure](docs/05-testing-completion.md)
- [Stage 6 feature and verification record](docs/06-review.md)
- [Project instructions](AGENTS.md)
- [Codex usage log](evidence/codex-usage-log.md)
- [Evidence entry template](docs/evidence/template.md)

## Docker competition release

Use the [Milestone 7.1 deployment guide](docs/07-deployment.md) to generate local Compose secrets, build the Java 21 and React image, and start the isolated PostgreSQL stack. The default URL is [http://127.0.0.1:8088/](http://127.0.0.1:8088/). This stack accepts bundled synthetic financial data only.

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

## Synthetic competition profile

The ordinary loopback profile supports sign-in and the curator's synthetic fixture workflow. The separately configured **synthetic-demo** profile creates a disposable workspace per visitor. Its server accepts bundled fictional statements and denies arbitrary uploads. Use a dedicated PostgreSQL database and restricted role with a matching Flyway and JDBC schema prefixed with `demo_`. Supply the database URL and credentials through the environment and use a separate private data directory. Set `SPRING_PROFILES_ACTIVE=synthetic-demo` without `local`. Full local configuration is in the [synthetic profile guide](docs/06-review.md#local-configuration-and-deployment-controls).

Open the loopback URL and choose **Open synthetic demo** → **Start synthetic demo**. Select **Feb 2026** on Overview to see ₹1,768.00 expected, ₹0.00 credited and a ₹1,768.00 potential discrepancy. In **Cashback**, download the PDF and CSV reports. Use **Synthetic demo** to preview and confirm the bundled statement, demonstrate repeat-import handling, and reset the isolated workspace.

The profile keeps Secure cookies enabled. A hosted demonstration needs a restricted HTTPS entry and the deployment controls in the [Stage 7 checklist](docs/06-review-completion.md#stage-7-deployment-checklist). No public deployment is part of this release record.

## Data handling

Use synthetic financial data in development, tests, CI and demonstrations. Keep real statements, card numbers, generated financial reports and credentials outside the repository. Any issuer rules used for a real card must be verified against official terms for the relevant dates. Complaint drafts stay under the user's control.
