# Stage 8 automation

## Milestone 8.1 | GitHub Actions CI preparation

The [CI workflow](../.github/workflows/ci.yml) is published and passed its third hosted run. The first two runs remain recorded below as evidence of the Linux WebKit session failure and the Maven distribution download failure. The public v1.0.0 tag and assets stay at their approved commit.

### Triggers and jobs

The workflow runs on pushes to `main`, pull requests and manual dispatch. A new run cancels the older run for the same ref. Jobs use standard GitHub-hosted `ubuntu-24.04` runners, which GitHub lists as free for public repositories. [GitHub Actions billing](https://docs.github.com/en/billing/concepts/product-billing/github-actions)

| Job | Verification | Timeout |
| --- | --- | --- |
| Frontend and backend package | Pin Node 26.13.1 and Temurin Java 21. Use the npm lockfile and Maven Wrapper. Run frontend type checking, linting and production build. Run PostgreSQL-backed Maven tests with Flyway, then verify the production JAR contains the React entry point. | 15 min |
| Packaged browser | Three parallel matrix jobs for Playwright Chromium, Firefox and WebKit. Each runs the existing ordinary and synthetic packaged suites against separate disposable databases. The synthetic browser test verifies the ₹1,768.00 expected, ₹0.00 credited and ₹1,768.00 potential difference in the generated CSV. The backend suite exercises controlled scheduler behavior. | 18 min per engine |
| Synthetic Docker release | Build both pinned images, start Compose with generated file secrets, confirm readiness and the synthetic API mode, verify the app's loopback mapping and the absence of a published database port, then remove the disposable volume. | 12 min |

Allow roughly 10–20 minutes of wall-clock time for an initial run excluding the queue. This estimate assumes concurrent matrix jobs and normal dependency downloads. The successful hosted run took 3 minutes 56 seconds. Maven and npm dependency caches reduce repeated downloads.

### Security and environment

- Workflow permissions are limited to `contents: read`. Checkout credentials are not persisted. The workflow uses `pull_request`, with no environment or repository secrets and no deployment steps.
- The five GitHub Actions are pinned to immutable commits verified against their official release tags. The build and browser jobs create fresh loopback-only PostgreSQL containers. Docker verification uses the release Compose network and ephemeral file secrets. Generated credentials are masked on GitHub and the temporary browser credential file has mode 0600.
- The sole uploaded build artifact is the executable JAR, retained for three days for use by the browser matrix. Credentials, original statements, test traces, logs and screenshots are excluded from upload. The packaged tests exercise authorization and synthetic restrictions.
- CI's browser matrix uses Playwright Linux binaries and dependencies. Chromium is the Chrome-compatible engine used in CI. Playwright WebKit coverage is separate from native Safari. Earlier local testing ran on macOS Apple Silicon, with a macOS-only Firefox scratch helper. GitHub-hosted Ubuntu 24.04 x64 ran the package, Compose and all browser jobs. The successful run verified both application profiles in all three browser engines.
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

### First hosted run

[Run 47384191762](https://github.com/ramyayr1212/cashback-detective/actions/runs/47384191762) was triggered by the normal fast-forward to `1841d17a8405f52c87326fa2a8a6d6b7e8268f92` on December 4, 2026. GitHub recorded a final **failure** after 4m 51s. The approved workflow and its four outgoing commits were reviewed before publication. The v1.0.0 tag and the three release asset digests remained unchanged.

| Hosted job | Duration | Result |
| --- | --- | --- |
| Frontend and backend package | 1m 40s | Passed. Lockfile installation, TypeScript, lint and production build passed. Temurin 21.0.13+2, PostgreSQL 17.12, Flyway migrations, 90 backend tests and JAR transfer passed. |
| Packaged Chromium | 1m 41s | Passed. 20 ordinary tests and one synthetic test. |
| Packaged Firefox | 2m 30s | Passed. 20 ordinary tests and one synthetic test. |
| Packaged WebKit | 3m 05s | Failed. 20 ordinary tests passed. The synthetic test did not reach Overview after starting the guest session. |
| Synthetic Docker release | 1m 03s | Passed. Both images built, the synthetic stack became healthy, the host mapping stayed on loopback and PostgreSQL had no published port. |

Hosted test totals were **152 passed, 1 failed, 0 skipped**. Chromium and Firefox reached and verified the ₹1,768.00 potential discrepancy in the dashboard and CSV. The failed WebKit run stopped before reaching those assertions.

### WebKit investigation and local correction

The hosted WebKit failure was at `frontend/tests/synthetic-demo.spec.ts:11`, before the workspace heading appeared. A disposable Ubuntu Playwright 1.65.2 container reproduced the underlying transport behavior. WebKit did not send the Secure fixture cookie on the next request over HTTP at `127.0.0.1`.

The proposed browser harness starts the synthetic JVM with a new short-lived certificate and HTTPS on loopback. The readiness and session probes trust only that certificate through a separately configured TLS context. Playwright accepts the ephemeral certificate only when the CI option is enabled for a synthetic run whose configured URL is HTTPS on IPv4 loopback. The guard rejects other origins. The ordinary profile stays on HTTP. The test assertions and application authentication, cookie settings and packaged release are unchanged.

After the correction, the unchanged synthetic WebKit test passed inside the Ubuntu Playwright container on Linux arm64. The complete packaged matrix also passed on macOS Apple Silicon with 63 tests, 0 failures and 0 skips. Type checking, lint and the non-loopback guard check passed. The hosted run used Ubuntu x64. The authorized hosted run of the HTTPS correction started but did not reach the browser matrix. See the second hosted run below.

### Second hosted run and Maven bootstrap correction

[Run 47386292188](https://github.com/ramyayr1212/cashback-detective/actions/runs/47386292188) ran the approved HTTPS correction at `583d86077f0079229602aa721cf872fa4b035be7` on December 4, 2026. It finished in **1m 19s** with a failure.

| Hosted job | Duration | Result |
| --- | --- | --- |
| Frontend and backend package | 42s | Lockfile install, type checking, lint and frontend production build passed. The Maven Wrapper failed to fetch the pinned Maven 3.9.16 ZIP before compilation or tests. |
| Synthetic Docker release | 1m 15s | Passed. The Compose stack was healthy on loopback with no published database port. |
| Browser matrix | Skipped by job dependency | The package job did not produce an executable JAR to transfer. No hosted browser tests ran. |

The Wrapper reported `wget: Failed to fetch` for the official Maven Central distribution. Its log did not expose the underlying HTTP or network error. PostgreSQL startup retries were observed before the Wrapper failure and the database bootstrap had succeeded. No backend or browser test executed in this hosted run, so there are no hosted test pass, failure or skip counts for the second run.

The new proposal runs a bounded, standalone Maven Wrapper bootstrap before creating the test database. It retries only when the Wrapper explicitly reports a failed HTTPS distribution fetch, with at most three 40-second attempts and short backoff. Maven 3.9.16, the official distribution URL and the Wrapper's SHA-256 pin are unchanged. A corrupt ZIP stops immediately. The test command runs once after bootstrap succeeds. There was no change to the synthetic HTTPS correction, application security settings or existing tests.

With an empty Wrapper cache, the local harness recovered from one simulated download failure, fetched and validated the official ZIP, then passed all **90 backend tests** and production packaging. A separate injected corrupt ZIP failed its checksum without retrying or reaching tests. The earlier correction's Linux WebKit test and 63 local browser tests remain valid because its harness and tests are unchanged. This local result was reviewed before the next hosted run was authorized.

### Successful hosted verification and Milestone 8.1 closure

[Run 47387270826](https://github.com/ramyayr1212/cashback-detective/actions/runs/47387270826) completed successfully in **3m 56s** on December 4, 2026. It was triggered by the approved fast-forward to `ba60d8165851d11f50762369e21589fa5d1e5bea`. All jobs ran on standard Ubuntu 24.04 runners.

| Hosted job | Duration | Observed result |
| --- | --- | --- |
| Frontend and backend package | 1m 17s | Maven 3.9.16 bootstrapped on the first attempt. TypeScript, lint and frontend production build passed. Java 21, Flyway and PostgreSQL verification yielded 90 passing tests and a packaged JAR transferred to the browser jobs. |
| Packaged Chromium | 1m 38s | 20 ordinary and 1 synthetic test passed. |
| Packaged Firefox | 1m 44s | 20 ordinary and 1 synthetic test passed. |
| Packaged WebKit | 2m 34s | 20 ordinary and 1 synthetic test passed, including the previously failing synthetic session over loopback HTTPS. |
| Synthetic Docker release | 1m 04s | Healthy app and database, synthetic profile check, loopback-only app mapping and no published database port. |

Hosted test total: **153 passed, 0 failed, 0 skipped**. The browser logs showed disposable certificates for each synthetic run. In each engine, the unchanged synthetic fixture test checked the February dashboard and CSV for ₹1,768.00 expected, ₹0.00 credited and ₹1,768.00 potential discrepancy. The Maven bootstrap retry was not needed in this successful hosted run. Its retry and checksum rejection paths were verified in the separate local checks above.

Milestone 8.1 is complete. CI coverage remains synthetic. Native Safari, Windows and Intel Mac runtime behavior, public hosting, image vulnerability scanning and real financial-data readiness remain outside this verification. The v1.0.0 tag and asset digests remain unchanged. This results receipt stays local pending any future publication approval.

## Milestone 8.2 | Quality, security and release integrity preparation

The proposed CI changes reuse the backend package and browser matrix. The first Linux hosted execution of these new gates awaits approval. The successful Milestone 8.1 run and the two earlier failed runs remain the hosted evidence for the current public workflow.

### Automated gates and approval

| Gate | Behavior |
| --- | --- |
| Source and configuration | Checks the tracked checkout for recognized credential patterns, key markers, Luhn-valid probable card numbers, financial document paths, unexpected binaries and symlinks. Reports paths and line numbers without matching values. Verifies the exact Maven Wrapper URL, version and checksum, npm manifest/lock agreement and the registry and integrity of resolved archives. Checks the normalized Compose configuration for synthetic mode, file secrets, loopback binding, a private database network and runtime restrictions. Runs pinned Actionlint. |
| Build and package | Maven uses strict repository checksum handling for fetched packages. npm continues to use the existing lockfile through `npm ci`. The JAR gate checks ZIP integrity, the Boot launcher and entry class, the packaged React HTML and all referenced JS/CSS assets, packaged dependencies and prohibited file paths. Existing backend and browser assertions remain in place. |
| Vulnerability audit | Checksum-pinned free Trivy 0.77.0 scans the packaged Java library inventory, npm lockfile including development dependencies, and both Compose images after the smoke check. An absent expected package inventory, missing scanner or scanner failure produces an explicit unavailable result. No raw reports, credentials or certificates are uploaded. |
| Release integrity | Runs independently against the existing approved public release. Checks the annotated tag and target, the three exact asset names and sizes, independent SHA-256 hashes, checksum manifest, source tar inventory, executable JAR and tagged instructions. It downloads into a disposable directory and does not write to GitHub. |

The workflow uses the same read-only permissions and SHA-pinned actions. Hosting and release publication are still separate approval steps. The Maven bootstrap retry remains limited to the distribution fetch and the browser harness retains its isolated loopback HTTPS correction. Existing application assertions are not retried.

A source/configuration violation blocks its job. Trivy reports every identified advisory. Previously reviewed Spring package/version matches are marked **known unresolved**. Other HIGH, CRITICAL and UNKNOWN findings block the scan job, while other LOW and MEDIUM findings require review. The scanner wrapper returns 1 for blocking findings and 2 if a required scan is unavailable. Unavailable scans fail the CI step and are not treated as clean. Tag, content or checksum mismatches independently fail release verification. The source gate is heuristic and examines tracked files in the checkout. Publication-wide history review remains a separate control.

### Local verification and commands

```sh
python3 scripts/quality_checks.py source
python3 scripts/quality_checks.py dependencies
python3 scripts/quality_checks.py deployment
sh scripts/install-quality-tools.sh actionlint "$TMPDIR/cashback-quality-tools"
"$TMPDIR/cashback-quality-tools/actionlint"
python3 scripts/ci-verify.py package
python3 scripts/quality_checks.py jar target/cashback-detective-0.1.0-SNAPSHOT.jar
sh scripts/install-quality-tools.sh trivy "$TMPDIR/cashback-quality-tools"
python3 scripts/quality_checks.py scan dependencies "$TMPDIR/cashback-quality-tools/trivy" --jar target/cashback-detective-0.1.0-SNAPSHOT.jar
python3 scripts/quality_checks.py scan image "$TMPDIR/cashback-quality-tools/trivy" --image cashback-detective:synthetic-local
python3 scripts/quality_checks.py scan image "$TMPDIR/cashback-quality-tools/trivy" --image cashback-detective-db:synthetic-local
python3 scripts/verify-release.py
```

Actionlint, the tracked source checks, dependency pins and Compose policy passed locally. Synthetic negative checks rejected a test token, private-key marker, probable card number and financial document path without printing matched values. An absent scanner returned the unavailable status. The package run must use a clean checkout with no local `.env`. With strict Maven checksums, the local clean build passed all **90 backend tests** and the production JAR integrity check. The 63 browser tests were not rerun for these automation-only changes.

Release verification independently downloaded all three public assets, matched their approved hashes, verified 119 archived source files and the Boot JAR, and confirmed that the tagged setup guide was available. The annotated `v1.0.0` target remains `9adf812e1ee59c62d2a4a7778138461d9ba05f25`.

### Observed vulnerability results

These are December 4, 2026 point-in-time Trivy results. Container scans used the available local Linux arm64 images. The proposed GitHub jobs will scan the images built on their own runners. Counts represent distinct advisory/package/version/severity matches.

| Target | Observed findings | Gate result |
| --- | --- | --- |
| npm lockfile | No findings reported, including development dependencies. | Passed |
| Packaged Java dependencies | Three matches. Two previously reviewed Spring matches remain unresolved. New scanner match `CVE-2026-47890` on Spring Web MVC 6.2.19 is blocking. The earlier tracked `CVE-2026-59313` did not appear in this scan and remains open. | Failed |
| Synthetic application image | 158 matches. One blocker, the same Spring Web MVC match. The other matches comprise two known unresolved and 155 review-required entries. | Failed |
| Synthetic PostgreSQL image | 456 matches. 122 blocking entries, including 2 CRITICAL, 98 HIGH and 22 UNKNOWN. The remaining 334 require review. | Failed |

Trivy rates the new Spring match CRITICAL, while Spring rates it LOW and describes exposure through server-sent view fragments. This discrepancy is documented and the gate leaves it blocking pending review. The PostgreSQL findings include critical matches in a Go standard-library component and `libxml2`. No production dependency or base image was changed during this milestone. These scans used the free Trivy databases, without Docker Scout or paid credentials. [Spring advisory CVE-2026-47890](https://spring.io/security/cve-2026-47890/) · [Trivy Java scanning coverage](https://trivy.dev/docs/latest/guide/coverage/language/java/)

Publication needs approval of the exact fast-forward. If the same findings reproduce on GitHub, the new audit jobs will fail while the unchanged regression suite can still run. The pinned public release remains synthetic-only, and the findings are blockers for an expanded deployment scope.
