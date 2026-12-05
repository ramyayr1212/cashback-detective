# Stage 8 completion | Automation and final development verification

**Stage 8 and the eight-stage development lifecycle are complete for the synthetic competition scope.** The automated functional checks passed. The latest overall GitHub Actions run finished with a failure because the vulnerability gates found blockers. The audited application is a downloadable local demonstration. Real financial-data use and public application hosting remain outside the verified scope.

## Automation objectives and verification

The objective was repeatable verification from a clean checkout using locked dependencies, disposable synthetic databases, independent security gates and a verifiable public release. The [workflow](../.github/workflows/ci.yml) declares pushes to `main`, pull requests and manual dispatch. Push execution was observed. Pull request and manual dispatch trigger declarations passed Actionlint and were reviewed at closure. No separate run for either trigger is in this evidence.

| Verification | Evidence |
| --- | --- |
| Source and dependency integrity | The hosted source job checked 127 tracked files, pinned npm packages, exact Maven Wrapper version and SHA-256, synthetic Compose policy and workflow syntax. Local negative cases detected synthetic secret and card markers, unexpected financial paths and unavailable scanners. |
| Frontend and production packaging | The hosted npm lockfile install, TypeScript, lint and frontend production build passed. Java 21, Maven 3.9.16, strict checksum handling and executable Spring Boot JAR checks passed. The JAR included the React frontend and was transferred to browser jobs. |
| Backend and browser regression | 90 PostgreSQL-backed backend tests and 63 packaged browser tests passed on Ubuntu 24.04 x64. Chromium, Firefox and Playwright WebKit each passed 20 ordinary profile tests and one synthetic profile test. |
| Synthetic Docker deployment | Hosted Compose build and smoke test passed for patched PostgreSQL 17.12. The application remained on loopback with a private database. The subsequent image vulnerability gate failed on findings. Local tests with the patched runtime also passed all 153 tests, and an isolated baseline-to-patched rehearsal preserved its PostgreSQL volume. |
| Monthly reconciliation | Backend tests cover disabled defaults, owner scoping, controlled slots and deduplication. A local independent release verification advanced a controlled slot through the scheduler and observed its persisted result in PostgreSQL for each browser run. The hosted synthetic browser tests checked the February dashboard and CSV. |
| Vulnerability scanning | Hosted Trivy scanned the resolved packaged Java libraries, npm lockfile and both built images. The Java and image jobs found blockers. npm reported no findings. |
| Release integrity | The standalone verifier downloaded the approved v1.0.0 source archive, JAR and checksum manifest in Milestone 8.2. The closure rechecked tag, public range access, metadata sizes and digests against those full downloads. |

The completed functional suites had **153 passes, zero failures and zero skips**. The fixture reported **₹1,768.00 expected, ₹0.00 credited and ₹1,768.00 potential cashback discrepancy**. Functional coverage includes amount precision and rule dates, refunds, upload and import, authorization, account isolation, session handling, masked reports, dashboard and workspace reset. Earlier Stage 5 covers accessibility and local performance. Playwright WebKit coverage is separate from native Safari verification.

The latest [workflow run 47459881417](https://github.com/ramyayr1212/cashback-detective/actions/runs/47459881417) on `2c711205ba497190a6d01a2f36a0d8199ec9f9ee` retained the source and Docker jobs from attempt 1. A same-commit rerun of the package job and its dependents completed in **4m 31s**. JAR, browser, Docker and scan logs remain available. The prior [run 47387270826](https://github.com/ramyayr1212/cashback-detective/actions/runs/47387270826) was green before the added vulnerability gates. Closure reused those recorded outcomes and did not rerun the successful suites.

## Security and production readiness

| Audit target | Latest hosted observation |
| --- | --- |
| Packaged Java dependencies | 3 findings, 1 blocking. Spring rates CVE-2026-47890 Low. Trivy rates it Critical using the GitHub Maven advisory feed. The documented SSE view-fragment prerequisites were not found in the application. The component and finding remain open. |
| npm lockfile | 0 reported findings in this scan. |
| Application image | 158 advisory/package matches, 1 blocking. The blocker is the same Spring MVC match above. |
| Patched PostgreSQL image | 413 matches, 114 blocking. The two Critical matches include libxml2 and the Go runtime in gosu. |

Seven compatible Debian security package updates on the existing PostgreSQL 17.12 Trixie base cleared **43 advisory/package matches** in the controlled comparison, from **456 to 413**, and reduced blockers from **122 to 114**. No scan thresholds were lowered. Other tracked Spring issues remain open. The vendor’s 6.2.20 fix is enterprise-only and no major framework migration was approved. See the [Spring assessment](08-automation.md#spring-framework) and [PostgreSQL inventory](08-postgres-findings.md).

Production readiness remains gated on dependency and image remediation, hosted HTTPS and abuse controls, account erasure and retention, historical masking, parser process isolation, and backup and recovery verification. Issuer-specific statement formats and rule sources remain unverified. Docker Scout authentication was unavailable in Stage 7. Stage 8 successfully used free Trivy and exposed the findings above.

## Engineering decisions and human checkpoints

| Event | Resolution and evidence |
| --- | --- |
| Linux WebKit synthetic session failed | [Run 47384191762](https://github.com/ramyayr1212/cashback-detective/actions/runs/47384191762) passed 152 tests and failed 1. Linux WebKit did not return the Secure cookie over HTTP loopback. The approved correction at `583d860` used a disposable loopback HTTPS server in browser testing. Secure cookies and test assertions remained in place. |
| Maven archive unavailable | [Run 47386292188](https://github.com/ramyayr1212/cashback-detective/actions/runs/47386292188) failed during the pinned ZIP fetch. The approved correction at `ba60d81` added bounded retries for an explicit distribution download failure. A corrupt archive still fails its SHA-256 check. The correction does not retry failed application assertions. |
| Hosted functional success | [Run 47387270826](https://github.com/ramyayr1212/cashback-detective/actions/runs/47387270826) passed 153 tests. The newer [8.2 run](https://github.com/ramyayr1212/cashback-detective/actions/runs/47459881417) exhausted Maven download retries on attempt 1. A targeted rerun on the same commit passed the functional suites while preserving the independent image-scan result. |
| PostgreSQL exposure reduced | Retained PostgreSQL 17.12 and the original base digest, and pinned seven Debian security packages. The 8.2 candidate at `2c71120` passed hosted Compose startup. The vulnerability gates retained blocking findings with the user's explicit synthetic-only approval. |
| Privacy-preserving publication | The user approved the author correction in a separate publication copy, repository creation and exact pushes. Original commits and the private correspondence map stayed local. The release tag and three exact assets were approved before publishing. No deployment or source publication followed automatically from CI. |

## Deliverables and release identity

An unauthenticated clone confirmed MIT, default `main` and **53 commits** matching the approved publication copy. The public README, AGENTS.md, architecture, installation and judge walkthrough, workflow and evidence log were available.

- [Public main](https://github.com/ramyayr1212/cashback-detective/tree/main) was verified at `2c711205ba497190a6d01a2f36a0d8199ec9f9ee`. It contains the GitHub Actions gates and patched synthetic PostgreSQL Dockerfile.
- [Immutable v1.0.0 release](https://github.com/ramyayr1212/cashback-detective/releases/tag/v1.0.0) still points to `9adf812e1ee59c62d2a4a7778138461d9ba05f25`. Its assets retain the approved SHA-256 digests. The tagged Dockerfile predates the new Debian package layer. Its JAR retains internal Maven version `0.1.0-SNAPSHOT`.
- The [tagged installation and judge walkthrough](https://github.com/ramyayr1212/cashback-detective/blob/v1.0.0/docs/07-release-notes.md) runs the synthetic demo on the judge's computer. Tagged release tests ran on Apple Silicon with Linux arm64 containers. The newer CI also exercised Linux x64. Windows, Intel Mac and native Safari remain unverified.
- The [public evidence log](https://github.com/ramyayr1212/cashback-detective/blob/main/evidence/codex-usage-log.md) is available. The new closure receipt and final competition Evidence Pack are separate. The receipt is staged locally for approval, and preparation of the final pack awaits further approval.

## Eight-stage lifecycle summary

| Stage | Project outcome |
| --- | --- |
| [1. Understand](01-understand.md) | Defined the cashback and refund problem, prioritized users and requirements, and established the synthetic-data boundary. |
| [2. Plan](02-plan.md) | Selected the MVP, stack, delivery sequence, testing and risk controls. |
| [3. Design](03-design.md) | Defined API, data ownership, rule versioning, deterministic calculations, UI and security. |
| [4. Build](04-completion.md) | Delivered the packaged React and Spring Boot application, database migrations, import, reconciliation and demo workflow. |
| [5. Testing and quality assurance](05-testing-completion.md) | Verified local financial accuracy, security, privacy, responsiveness, accessibility and reliability, and recorded limits. |
| [6. Review and feature improvements](06-review-completion.md) | Verified reports, scheduled reconciliation, filtering, privacy changes and synthetic safeguards. |
| [7. Deployment and release](07-deployment-completion.md) | Published privacy-reviewed source and the immutable, independently downloadable synthetic release. |
| [8. Automation](08-automation.md) | Verified hosted functional CI, source and artifact controls, and security gates that correctly report unresolved blockers. |

Final baseline coverage is **9 fully verified within the supported synthetic scope, 5 partial and 2 blocked by external issuer verification**. See the [final traceability matrix](04-traceability.md#stage-83-final-automation-closure). The project stage names follow the approved work history. The official challenge rubric, lifecycle definitions and submission procedure remain unverified. No official compliance or submission is claimed.
