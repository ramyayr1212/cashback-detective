# Stage 6 · Code review and release readiness

Cashback Detective · Milestone 6.5 · December 4, 2026

Reviewed the [approved requirements](01-understand.md), [architecture](architecture.md), [security design](security-design.md), [Stage 5 closure](05-testing-completion.md), [Stage 6 implementation record](06-review.md) and [requirements traceability](04-traceability.md). This assessment covers the loopback synthetic competition candidate and the separate gates for external hosting.

## Code review findings

| Severity | Finding | Resolution and evidence |
| --- | --- | --- |
| High | The demo checked its schema after Flyway startup. An incorrectly selected schema could receive migrations before the process rejected it. | The demo now validates its explicitly configured migration target and rejects ordinary accounts before calling Flyway migration. It also verifies that the application's active schema matches the chosen migration schema. Tests exercise an ordinary schema name, no connection for an invalid name, and an ordinary account in a demo-named schema. |
| Medium | Direct demo manual runs generated request records without a dedicated per-visitor reconciliation budget. | Added a 12-per-minute budget for demo manual reconciliation. A test exercises the limit and verifies that the existing publication and snapshot stay intact. The JVM-local budget still requires edge controls for hosted use. |
| Medium | Repeating a bundled import reused the existing statement silently. The preview route could still show the previous active card. | The interface now shows that the statement is already confirmed, offers the existing review, and selects the practice card when opening its preview. API regression verifies the same statement ID and exactly 14 ledger rows after repeat. |
| Low | Local curator and isolated demo entry maintain separate fixture orchestration. | Both paths consume the reviewed fixture files and use the verified engine. Keep the paths explicit for their different authorization boundaries. Existing parity checks cover the synthetic result. |

The review followed the Java service and migration boundaries, the React state and accessibility flows, and request, file and report resource ownership. The BigDecimal engine, rule versions and credit-allocation constraints retain their existing financial behaviour. Reconciliation and scheduler paths acquire owner and card locks in the same order, with snapshot identity, nested rollback and atomic publication. Scoped report/search reads preserve ownership, and prior session-version, CSRF, body and upload limits remain in use. No cosmetic refactoring or dependency upgrade was included.

## Competition workflow

The packaged synthetic browser scenario enters two isolated visitors, reads preloaded results, filters the February dashboard, reviews cashback evidence and opens the masked complaint draft. It runs a billing cycle, reviews the refund tracker, downloads both report formats, enables the monthly schedule and verifies execution history. It then reviews and confirms the fixed bundled statement, detects the repeat, and resets one visitor while the second visitor keeps their card. Direct multipart upload and a cross-account lookup are rejected.

The February result is **INR 1,768.00 expected, INR 0.00 credited and INR 1,768.00 potential discrepancy**. Merchant and cycle filters preserve aggregate credit attribution. The number describes a synthetic finding for review. Flipkart Axis Bank terms remain unverified.

## Release readiness

| Scope | Decision |
| --- | --- |
| Local synthetic competition package | Verified candidate. The single executable JAR and separate PostgreSQL setup support the documented loopback workflow. Use synthetic examples, report samples and the locally captured evidence. |
| Hosted synthetic demonstration | Conditional. Stage 7 must provision an isolated database and role, a restricted HTTPS entry, edge abuse controls, operational monitoring and cleanup verification. Keep the mode restricted to fictional fixtures and confirm the Spring risk disposition before any external exposure. |
| Real financial data | Blocked. Required work includes a patched dependency baseline, owner-approved legacy masking remediation, whole-account erasure and retention, parser process isolation, hosted limits, TLS, encryption, backup restoration and validated issuer evidence. |

Three advisories remain tracked for Spring Web and MVC 6.2.19, with affected rendering paths absent from the application review. The last compatible fix review found Spring 6.2.20 to be enterprise-only and unavailable from public Maven Central. Keep the item open. [Stage 6.4 advisory record and vendor references](06-review.md#dependency-and-release-gates)

The local test matrix covers keyboard flows, scoped axe rules, and Chrome, Firefox and WebKit. Native Safari, real screen readers and PDF/UA tagging remain unverified. Local benchmarks establish bounded behaviour, with hosted capacity and recovery still to be verified. CI is absent and deployment is pending approval.

## Stage 7 deployment checklist

- Confirm the intended audience, deployment scope and approved Git author and committer identity before any external publication.
- Establish clean-checkout CI for the pinned Java and Node toolchain, PostgreSQL and both packaged browser profiles. Capture release checksums and reviewed evidence.
- Provision a dedicated PostgreSQL database, restricted role and explicit matching Flyway and JDBC `demo_` schema. Keep the database private with environment-supplied credentials.
- Use the `synthetic-demo` profile alone, preserve Secure cookies, and run behind a restricted HTTPS entry with bounded edge request rates and body sizes. Keep ordinary workspaces and their files separate.
- Reassess the Spring advisory baseline. Verify startup configuration, direct upload denial, visitor isolation, reset, expiration and capacity controls on the target environment.
- Rehearse startup, shutdown and rollback. Verify the packaged synthetic ₹1,768 workflow again, record the deployed version and keep logs and evidence free of sensitive data.
- Retain the real-data release blockers until each has verified evidence. Keep the demo fixture-only.

## Final verification and reproducibility

| Suite | Passed | Failed | Skipped |
| --- | ---: | ---: | ---: |
| Backend with PostgreSQL | 90 | 0 | 0 |
| Ordinary packaged Chrome, Firefox and WebKit | 60 | 0 | 0 |
| Synthetic packaged Chrome, Firefox and WebKit | 3 | 0 | 0 |
| Vite Chrome | 18 | 0 | 0 |
| **Regression matrix total** | **171** | **0** | **0** |

Both clean builds used `CASHBACK_RUN_DB_TESTS=1 scripts/with-java21 ./mvnw -B -ntp -Pproduction clean verify`. The additional build also passed all 90 backend tests and is counted separately from the matrix. Frontend type checking and lint passed. Long-running checks used command-scoped `caffeinate -i` and bounded subprocesses, with limits of 240 seconds per build and 150 seconds per browser suite. The two production JARs compared byte-for-byte. Their SHA-256 was `2b12ab28e952d873335dc195d5a3f65ac4d2fe889ae0767316f74e0c71827b8a`.

For each packaged demo engine, the browser enabled monthly reconciliation. The loopback harness set a controlled March 7 slot in that engine's disposable visitor schedule. The running Spring worker processed it and the browser showed the recorded execution. PostgreSQL independently confirmed the expected, credited and potential difference amounts on the current scheduled February publication. The API tests extracted the same figures from the report assets. The browser scenario verified both downloads, the complaint draft and the protected bundled import and reset paths. App processes, schemas and credentials were removed after verification.

Local synthetic evidence is stored at `evidence/screenshots/milestone-6.5-synthetic-overview.png` and `evidence/screenshots/milestone-6.5-bundled-import.png`. Existing [report examples](06-review.md#verification-and-evidence) remain available.

## Repository hygiene and publication

The review inspected 245 distinct blobs in reachable local Git history through the implementation commit. Checks covered private paths, common token and key patterns, known local configuration values, and candidate card-number sequences. The only financial-file paths were named synthetic fixtures. The scan found no matching credentials or private documents. This was a local pattern and context review with limits for unknown formats, encoded data and inaccessible history. A separate JAR inventory checked 134 application entries. It found no local secret values, private directories, environment files or source maps.

Git history uses one effective author and committer identity on the local `Mac.lan` domain. Confirm the intended public identity before publishing. No remote is configured, and no history rewrite, push or deployment was performed.

Stage 6 is closed for the verified local synthetic scope. Stage 7 requires approval.
