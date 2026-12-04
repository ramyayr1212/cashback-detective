# Stage 8 automation

## Milestone 8.1 | GitHub Actions CI preparation

The [CI workflow](../.github/workflows/ci.yml) is prepared locally. GitHub Actions execution awaits an approved push from the publication copy. The public v1.0.0 tag and assets stay at their approved commit.

### Triggers and jobs

The workflow runs on pushes to `main`, pull requests and manual dispatch. A new run cancels the older run for the same ref. Jobs use standard GitHub-hosted `ubuntu-24.04` runners, which GitHub lists as free for public repositories. [GitHub Actions billing](https://docs.github.com/en/billing/concepts/product-billing/github-actions)

| Job | Verification | Timeout |
| --- | --- | --- |
| Frontend and backend package | Pin Node 26.13.1 and Temurin Java 21. Use the npm lockfile and Maven Wrapper. Run frontend type checking, linting and production build. Run PostgreSQL-backed Maven tests with Flyway, then verify the production JAR contains the React entry point. | 15 min |
| Packaged browser | Three parallel matrix jobs for Playwright Chromium, Firefox and WebKit. Each runs the existing ordinary and synthetic packaged suites against separate disposable databases. The synthetic browser test verifies the ₹1,768.00 expected, ₹0.00 credited and ₹1,768.00 potential difference in the generated CSV. The backend suite exercises controlled scheduler behavior. | 18 min per engine |
| Synthetic Docker release | Build both pinned images, start Compose with generated file secrets, confirm readiness and the synthetic API mode, verify the app's loopback mapping and the absence of a published database port, then remove the disposable volume. | 12 min |

Allow roughly 10–20 minutes of wall-clock time for an initial run excluding the queue. This estimate assumes concurrent matrix jobs and normal dependency downloads. Actual GitHub-hosted timing remains unmeasured. Maven and npm dependency caches reduce repeated downloads.

### Security and environment

- Workflow permissions are limited to `contents: read`. Checkout credentials are not persisted. The workflow uses `pull_request`, with no environment or repository secrets and no deployment steps.
- The five GitHub Actions are pinned to immutable commits verified against their official release tags. The build and browser jobs create fresh loopback-only PostgreSQL containers. Docker verification uses the release Compose network and ephemeral file secrets. Generated credentials are masked on GitHub and the temporary browser credential file has mode 0600.
- The sole uploaded build artifact is the executable JAR, retained for three days for use by the browser matrix. Credentials, original statements, test traces, logs and screenshots are excluded from upload. The packaged tests exercise authorization and synthetic restrictions.
- CI's browser matrix uses Playwright Linux binaries and dependencies. Chromium is the Chrome-compatible engine used in CI. Playwright WebKit coverage is separate from native Safari. Earlier local testing ran on macOS Apple Silicon, with a macOS-only Firefox scratch helper. GitHub-hosted Linux amd64 runtime validation is pending.
- The Docker job checks Compose packaging and safe startup. The browser matrix exercises both profiles with the independently packaged JAR. Full container vulnerability scanning and hosted operation remain open.

### Local verification

Run from a disposable clean checkout without a local `.env`. Use Java 21, Node 26.13.1, compatible npm, Python 3, Docker, Compose and installed Playwright test browsers. The verifier creates its own credentials and test databases.

```sh
actionlint .github/workflows/ci.yml
(cd frontend && npm ci && npm run typecheck && npm run lint && npm run build)
python3 scripts/ci-verify.py package
python3 scripts/ci-verify.py browsers chromium
python3 scripts/ci-verify.py browsers firefox
python3 scripts/ci-verify.py browsers webkit
python3 scripts/ci-verify.py docker
```

### Approval and first hosted run

Publish only the reviewed publication-copy `main` fast-forward after approval. Verify the GitHub Actions run at the exact new commit, review the package, browser and Compose job conclusions, and record counts, skips, failures and actual timings. The release tag, release assets and original history remain unchanged.

### Observed local results

| Check | Result |
| --- | --- |
| Actionlint 1.7.12 and Python syntax | Passed. The local Actionlint download matched its published SHA-256. |
| Frontend | Lockfile installation, TypeScript, lint and production build passed. |
| Java 21 package | 90 PostgreSQL-backed tests passed, 0 failed and 0 skipped. Flyway migrations and packaged React entry point verified. |
| Packaged browsers | Chromium, Firefox and WebKit each passed 20 ordinary tests and one synthetic test. Total 63 passed, 0 failed and 0 skipped. |
| Docker release | Both images built and became healthy. Verified synthetic API mode, loopback binding and no published PostgreSQL port. |

The first clean backend attempt exposed a harness configuration issue. The existing embedded HTTP session test assumed the project's local profile, which the ignored development environment normally supplies. The harness now sets that profile explicitly and leaves the synthetic integration test on its own declared profile. The final suite passed with no test changes. This verification ran on Apple Silicon with local Docker and Playwright binaries.
