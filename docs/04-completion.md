# Stage 4 completion report

Cashback Detective · Milestone 4.6 · December 4, 2026

## Closure decision

Final Build verification is complete. The single-URL local package passed the implemented workflow checks. The [requirements traceability matrix](04-traceability.md) records six approved Stage 1 requirements verified within their supported scope and ten partially met. Account-level deletion, hosted security and operations, reports, monthly reconciliation and issuer evidence still have open acceptance criteria. Stage 5 requires approval.

## Build and test record

Verified on Apple Silicon macOS using Java 21.0.13.1, Maven 3.9.16, Node 26.13.1, npm 11.20.0 and PostgreSQL 17.12. Node dependencies were installed by the Maven production profile using the committed npm lockfile. Bounded subprocesses ran under a temporary `caffeinate -i` assertion. Maven builds each had a 240-second external limit. Frontend typecheck, lint and standalone build had 60–90-second limits. Packaged and Vite browser runs had 100- and 90-second limits. The existing per-test timeouts were preserved.

| Verification | Observed result |
| --- | --- |
| `CASHBACK_RUN_DB_TESTS=1 scripts/with-java21 ./mvnw -B -ntp -Pproduction clean verify` | 25 passed, 0 failed, 0 errors, 0 skipped. Verified 5 parser, 13 engine and 7 PostgreSQL API tests. |
| `npm run typecheck`, `npm run lint` and `npm run build` in frontend | All passed. |
| Browser suite with `CASHBACK_PACKAGED_URL=http://127.0.0.1:8080` | 10 passed in 8.8 s. No failures or skips. Includes packaged asset, routing, cookie, CSP and CSRF tests. |
| Browser suite through Vite on port 5174 | 8 passed in 7.0 s. No failures or skips. These are the shared workflow cases also exercised through the JAR. |
| Repeated clean build using `scripts/with-java21 ./mvnw -B -ntp -Pproduction -DskipTests clean package` | Passed. The rebuilt executable JAR was byte-identical. Tests ran in the first clean build. |

**Total test executions: 43 passed, 0 failed, 0 errors, 0 skipped.** This counts 25 backend cases and 18 browser executions across two modes. The eight shared browser cases ran in both modes.

The [production JAR](../target/cashback-detective-0.1.0-SNAPSHOT.jar) has SHA-256 `a0ba5f05007e27acc39fd7e0882d95e93cc41e1afe4e930c96439c139dcb2607`. The checksum also matches the Milestone 4.5 package. The JAR inventory and ZIP integrity checks verified three Flyway migrations and only the HTML shell, hashed JavaScript and hashed CSS as public web resources. The artifact is ignored by Git and reproducible using the [startup guide](../README.md#build-and-start-the-packaged-application).

## Workflow verified

- Sign-in, rejected credentials, session expiry, card creation and reauthenticated deletion passed in Chrome. The packaged suite also checked session-cookie attributes, CSRF rejection, restricted API paths and a hash-route reload.
- Browser tests uploaded a synthetic CSV, corrected an unresolved row, confirmed it and detected identical reimport. PostgreSQL integration tests checked overlapping transactions and stale revisions. Generated XLSX and text PDF were exercised at the parser layer.
- The demo selected a curator-approved synthetic rule, applied the correct effective version and handled caps, exclusions and posted credits. The browser displayed matched, pending, potentially discrepant and insufficient-information outcomes.
- The packaged workspace displayed full, partial and delayed refunds, evidence for a shortfall and a masked complaint draft that could be copied. The API suite checked unknown deadlines, cross-cycle credits and reviewed links.
- Authenticated SQL on a fresh PostgreSQL 17.12 schema confirmed Flyway V1–V3 and the persisted February cashback finding. The backend calculated INR 17,680.00 × 10% = INR 1,768.00 under the synthetic policy, observed INR 0.00 credited and persisted a difference of INR 1,768.00 with status POTENTIAL_DISCREPANCY. No real issuer policy was used.

The smoke application returned HTTP 200 at `http://127.0.0.1:8080/`. It was shut down gracefully after verification. Temporary curator credentials and the disposable schema were removed. The local PostgreSQL service was retained.

## Security and evidence

The tracked-file review checked disallowed paths, credentials and likely card-number patterns. The npm check verified 16 exact direct dependency pins against the lockfile and integrity metadata for registry packages. Git ignored the local environment, generated build directories, private upload storage and screenshots. The packaged browser passed authenticated private-path probes. The public asset inventory excluded environment files, private documents and source maps. These checks cover the reviewed repository and tested runtime paths.

The scoped axe checks on the landing page and populated desktop and mobile dashboards passed. Navigation and overflow checks passed at the tested widths. This run did not include full manual accessibility or screen-reader testing.

The desktop image at `evidence/screenshots/milestone-4.6-dashboard-desktop.png` is 1440 × 1050. The mobile image at `evidence/screenshots/milestone-4.6-dashboard-mobile.png` is a 390 × 2639 full-page capture from a 390 × 844 viewport. Both were captured from the packaged application and reviewed locally. They show only fictional demo data and remain Git-ignored. See the [Codex usage log](../evidence/codex-usage-log.md).

## Remaining work

- Verify the real Flipkart Axis Bank layout and effective policy sources before enabling issuer mode. The current engine handles posted-date rules, aggregate cycle evidence and whole-credit allocations within its supported scope.
- Implement downloadable reports, monthly reconciliation scheduling, account deletion and password changes. Shared-source confirmed statements currently require card-level deletion when their source transaction cannot be separated safely.
- Add GitHub Actions, application image packaging and a backup and restore rehearsal. Hosted HTTPS, encryption and retention controls, stronger parser isolation, and an independent security review remain open before private-data hosting.
- Complete cross-browser and manual accessibility checks, dashboard/import performance measurements and usability testing. The current evidence supports the local synthetic workflow.
