# Cashback Detective

Intelligent Cashback and Refund Reconciliation

*Every transaction. Every reward. Accounted for.*

Cashback Detective checks imported credit card statements for potential missing cashback and delayed refunds. The packaged application supports statement review, evidence-based findings, masked reports and drafts, and opt-in monthly reconciliation. The local competition candidate uses fictional data and synthetic rules. Flipkart Axis Bank statement layouts and reward terms remain unverified.

## Project status

The Codex 1-Month Build Challenge workshop began December 3, 2026. Submission is due January 2, 2027. The eight development stages are complete for the supported synthetic demonstration. The [Stage 8 completion report](docs/08-automation-completion.md) summarizes the lifecycle, release evidence and open risks. The public repository distributes a runnable local demo. Public application hosting and real financial-data use remain outside the verified scope.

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

Download the immutable [v1.0.0 competition release](https://github.com/ramyayr1212/cashback-detective/releases/tag/v1.0.0) and follow the [tagged judge walkthrough](https://github.com/ramyayr1212/cashback-detective/blob/v1.0.0/docs/07-release-notes.md). The newer main branch adds CI checks and Debian security updates to the synthetic PostgreSQL image. The v1.0.0 assets retain the original image configuration and approved checksums.

Install Docker Engine with Compose v2 or Docker Desktop, Git and OpenSSL. The container build supplies Java and Node.js. From the repository root:

```sh
scripts/setup-competition
docker compose --env-file .env.competition -f compose.demo.yaml up -d --build --wait --wait-timeout 120
```

Open [Cashback Detective on loopback](http://127.0.0.1:8088/). Choose **Open synthetic demo**, then **Start synthetic demo**. On **Overview**, select **Feb 2026**. The synthetic cycle shows **₹1,768.00 expected, ₹0.00 credited and ₹1,768.00 potential cashback discrepancy**. This fixture uses fictional rules. The finding is for the billing cycle and does not attribute missing rewards to individual purchases.

- Open cashback evidence to inspect the rate, cap and credit comparison, download a PDF or CSV, or prepare a masked complaint draft for review.
- Explore full and partial refund findings, filter by status, and configure optional monthly reconciliation.
- Preview and confirm the bundled statement in **Synthetic demo**. Preview it again to see duplicate prevention. Use **Review demo reset** to reset your visitor workspace.

Stop the stack with `docker compose --env-file .env.competition -f compose.demo.yaml down`. The database volume persists. See the [deployment guide](docs/07-deployment.md) for health checks, secret directory options, troubleshooting and hosting restrictions.

## Local development prerequisites

Use JDK 21, Node.js 20.19.x or 22.12 and later, npm 10 or later, Docker Compose and the Maven Wrapper. Use your Java installation's `JAVA_HOME` if the wrapper helper cannot find JDK 21. See the [build guide](docs/04-build.md#manual-installation-and-verification) for the original Mac setup evidence.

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

With the competition stack running, run the following from `frontend`. Repeat the browser command with `CASHBACK_BROWSER_ENGINE=firefox` or `webkit` after installing the matching Playwright browser.

```sh
npm ci
npm run typecheck
npm run lint
npm run build
npx playwright install chromium
CASHBACK_SYNTHETIC_DEMO_TEST=1 CASHBACK_PACKAGED_URL=http://127.0.0.1:8088 npm test
```

For PostgreSQL-backed backend tests, start the separate development database with `docker compose up -d --wait`, then run `CASHBACK_RUN_DB_TESTS=1 scripts/with-java21 ./mvnw -B -ntp -Pproduction clean verify` from the repository root. See the [Build guide](docs/04-build.md#milestone-45--production-integration) for browser verification and the production artifact boundaries.

## Continuous integration

See the [CI workflow and verification guide](docs/08-automation.md) for the locked frontend, disposable PostgreSQL, packaged browser matrix and synthetic Compose checks. The [latest hosted run](https://github.com/ramyayr1212/cashback-detective/actions/runs/47459881417) completed **153 functional tests with zero failures and zero skips**. Its overall conclusion was **failure** because the Java dependency and Docker image vulnerability gates found blockers. The CI uses synthetic data. See the [closure report](docs/08-automation-completion.md#security-and-production-readiness) for the findings and limitations.

## Architecture and limitations

React and TypeScript render the frontend. Spring Boot serves it alongside the same-origin API and performs deterministic decimal reconciliation. PostgreSQL and Flyway persist the ledger, approved rule versions, evidence and scheduling history. See the [architecture](docs/architecture.md) and [capability traceability](docs/04-traceability.md).

The competition stack creates isolated synthetic workspaces and rejects arbitrary statement uploads at the API. The local development profile supports bounded CSV, XLSX and text-based PDF imports for synthetic testing. Hosted HTTPS and abuse controls, dependency review, historical masking remediation and account erasure remain open. Real Flipkart Axis Bank terms and statement layouts remain unverified.

## Data handling

Use synthetic financial data in development, tests, CI and demonstrations. Keep real statements, card numbers, generated financial reports and credentials outside the repository. Any issuer rules used for a real card must be verified against official terms for the relevant dates. Complaint drafts stay under the user's control.

## License

[MIT](LICENSE)
