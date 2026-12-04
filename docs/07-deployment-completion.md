# Stage 7 completion | Deployment and Release

Stage 7 is complete for the downloadable synthetic competition release. The source and release are public on GitHub. The application runs on the judge's machine at `127.0.0.1:8088`. No public application endpoint was deployed.

- [Public repository](https://github.com/ramyayr1212/cashback-detective)
- [GitHub Release v1.0.0](https://github.com/ramyayr1212/cashback-detective/releases/tag/v1.0.0)
- [Tagged installation and walkthrough](https://github.com/ramyayr1212/cashback-detective/blob/v1.0.0/docs/07-release-notes.md)
- [Public Codex evidence log](https://github.com/ramyayr1212/cashback-detective/blob/v1.0.0/evidence/codex-usage-log.md)

## Milestones and deliverables

| Milestone | Outcome |
| --- | --- |
| 7.1 Release packaging | Verified the Java 21 and React production package, synthetic Compose stack, readiness, authenticated database connectivity, migration, outage and restart recovery. |
| 7.2 Repository publication | Published reviewed source and text evidence under MIT. Confirmed the public `main` branch and corrected only the approved inferred identity in the separate publication copy. Preserved the original local history. |
| 7.3 Runnable competition release | Independently built and ran the public checkout, then published the approved annotated tag and three release assets. All public downloads matched the approved checksums. |
| 7.4 Final verification | Rechecked public access, release identity, asset access, repository documentation and evidence. Verified local runtime health and prepared the competition walkthrough and Stage 8 handoff. |

Unauthenticated verification confirmed public visibility, default `main`, MIT, the rendered README, `AGENTS.md`, architecture, deployment instructions, release walkthrough, requirements traceability and the public evidence log. A disposable public clone contained **43 commits**, all matching the locally verified publication history. The annotated tag `v1.0.0` and public `main` resolve to `9adf812e1ee59c62d2a4a7778138461d9ba05f25`.

## Artifact integrity

| Published asset | Bytes | SHA-256 |
| --- | ---: | --- |
| `cashback-detective-v1.0.0-source.tar.gz` | 261702 | `8762ae50ab3f4a0c78430bb83abca6f702e8ccf8a9de0c224331129d1e3945f9` |
| `cashback-detective-v1.0.0.jar` | 53461772 | `e4585f9db87fd603eede6db92e577cc6a3408678420b7517bff8a3f5c57721a5` |
| `SHA256SUMS` | 202 | `f329498777284d82b1415c9530beb756542b2de317d763b3211ae0e1d6ea64ca` |

Milestone 7.3 downloaded and independently hashed all three assets without credentials. At closure, GitHub's reported sizes and digests matched those results, and all three unauthenticated asset requests returned HTTP 206 for a one-byte range. The full binary downloads were not repeated. See the [publication verification record](07-deployment.md#verified-github-release).

## Five-minute judge walkthrough

**Before starting the timer**, download the source archive and `SHA256SUMS` from the release. Verify the available downloads with `sha256sum -c SHA256SUMS` or `shasum -a 256 -c SHA256SUMS` on macOS. Both package files are required for the complete checksum command. Extract the source and open its folder in a POSIX shell. The container route requires Docker Engine with Compose v2 or Docker Desktop and OpenSSL. Allow time for the first image build and base image downloads.

```sh
scripts/setup-competition
docker compose --env-file .env.competition -f compose.demo.yaml up -d --build --wait --wait-timeout 120
```

1. **0:00–0:45 — Open the workspace.** At [localhost](http://127.0.0.1:8088/), choose **Open synthetic demo** → **Start synthetic demo**. Explain that Cashback Detective compares expected cashback and refunds with credited amounts using fictional rules and transactions.
2. **0:45–1:45 — Inspect the February result.** On **Overview**, select **Feb 2026** and the potential discrepancy status. The cycle shows **₹1,768.00 expected, ₹0.00 credited and a ₹1,768.00 potential discrepancy**. Open the cashback evidence to see the calculation and its billing-cycle scope.
3. **1:45–2:45 — Reconcile and share evidence.** In **Cashback**, run February reconciliation and download both PDF and CSV. Open **Refunds** to review the ₹500.00 expected and ₹200.00 credited example. Open **Prepare complaint draft** from the finding and review the masked draft. Drafts stay in the app until the user copies them.
4. **2:45–4:00 — Import the bundled statement.** Under **Synthetic demo**, preview and confirm the bundled statement. Preview it again to show duplicate prevention. The server accepts the bundled fixture for the public demo workflow.
5. **4:00–5:00 — Show automation and reset.** In **Overview**, show the opt-in monthly schedule and execution history. A normal scheduled run requires a due slot while the app is running. The controlled verification already exercised a due slot and confirmed the February result. Finish with **Review demo reset** → **Confirm demo reset**.

Run `docker compose --env-file .env.competition -f compose.demo.yaml down` to shut down. This retains the synthetic database volume. For port conflicts, database health or secret mount problems, use the [troubleshooting guide](07-deployment.md#troubleshooting).

## Runtime and security evidence

- Independent Apple Silicon verification built both images from a fresh public checkout, generated its own secrets and started healthy containers. The three packaged workflows passed in Chrome, Firefox and Playwright WebKit. They covered visitor isolation, direct upload denial, import and duplicate prevention, cashback and refund evidence, reporting, drafts, scheduled execution and reset. PostgreSQL independently confirmed the ₹1,768.00 result for the controlled scheduled run in each browser scenario.
- Stage 7.4 confirmed HTTP 200 readiness, healthy app and database, app UID/GID 10001, read-only app root, loopback host mapping and the private PostgreSQL network with no published DB port. The initialization script writes distinct secrets into a private directory and preserves existing configuration. Release fixtures and report examples are synthetic.
- The public file audit and release package checks found no private financial documents, credential matches or private screenshots. Public evidence is reviewed text and source. Local screenshots, publication mapping and secret files remain outside public refs and release assets.
- The Milestone 7.1 backend result of **90 passed, 0 failed, 0 skipped** remains valid for the unchanged application. The Milestone 7.3 independent browser run had **3 passed, 0 failed, 0 skipped**. Stage 7.4 added availability and runtime checks and did not rerun those suites.

## Limits and competition status

The release is ready for the documented local synthetic demo. Docker Scout required authentication and returned no scan results. Spring Web and Spring MVC 6.2.19 still have three tracked advisories. Hosted TLS, edge limits, restore testing, real-data privacy controls and verified issuer formats and rules remain open. The versioned JAR retains internal Maven version `0.1.0-SNAPSHOT`. Runtime verification covers macOS Apple Silicon and Linux arm64 containers under Docker Desktop. Intel Mac, Windows and native Linux remain untested. Linux amd64 base image availability was checked without an end-to-end build or run.

Project requirement coverage remains **9 fully verified within the local synthetic scope, 5 partially implemented and 2 externally blocked**. Public source, MIT license, a versioned runnable release, software lifecycle notes and reviewed evidence are available. Public application hosting is outside this release scope. See the [requirements matrix](04-traceability.md#stage-74-closure).

OpenAI Academy lists the December 3 Codex bootcamp. The exact challenge rubric, official eight-stage definitions and submission portal or evidence format were not found in the public materials reviewed. The workshop and submission dates in the project brief came from the user. Official competition compliance and submission receipt remain unverified. [OpenAI Academy event listing](https://academy.openai.com/public/clubs/builders-etkn1/events/codex-bootcamp-101-agentic-coding-v0jlg6j694?autoRsvp=true)

## Stage 8 automation and CI checklist

- [ ] Define the CI policy, supported runner platforms, triggers and required checks.
- [ ] Run the pinned Java 21 and Node toolchains from a clean checkout. Verify lockfile install, frontend checks and PostgreSQL-backed backend tests.
- [ ] Build the production JAR and synthetic Compose stack. Run health, browser and fixture accuracy checks, including the ₹1,768.00 result.
- [ ] Generate SHA-256 manifests, test receipts and package metadata using synthetic-only inputs. Check proposed artifacts and evidence for credentials or private inputs.
- [ ] Add bounded vulnerability scanning with a documented failure policy and advisory triage. Track amd64 end-to-end coverage separately from manifest support.
- [ ] Preserve the separate publication-copy approval gate. Review future changes and artifacts before any GitHub push or release.

The closure report and synchronized copy are local. The public release tag and assets remain at the approved version.
