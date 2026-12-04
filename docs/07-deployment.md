# Stage 7 Deployment and Release

## Milestone 7.1 | Local synthetic release

The Compose stack runs the packaged React frontend and Spring Boot API on one origin. It uses a dedicated PostgreSQL database, schema, role, private network and persistent volume. The application listens on loopback through the host port mapping. This deployment is restricted to fictional financial data and bundled synthetic rules. Issuer terms remain unverified.

### Start and verify

Use Docker Engine with Compose v2 or Docker Desktop, Git and OpenSSL. Run from the repository root. The setup script creates an ignored environment file and two independent random secrets in a private directory. It preserves an existing configuration.

```sh
scripts/setup-competition
docker compose --env-file .env.competition -f compose.demo.yaml config --quiet
docker compose --env-file .env.competition -f compose.demo.yaml build
docker compose --env-file .env.competition -f compose.demo.yaml up -d --wait --wait-timeout 120
docker compose --env-file .env.competition -f compose.demo.yaml ps
curl --fail --max-time 5 --silent --show-error --output /dev/null http://127.0.0.1:8088/healthz
```

Open [Cashback Detective on loopback](http://127.0.0.1:8088/). Choose **Open synthetic demo**, then **Start synthetic demo**. For the import exercise, preview the bundled statement, review its extracted transactions, and confirm. Find the February 2026 cashback discrepancy in the dashboard evidence. Reset only your visitor workspace using **Review demo reset**, then **Confirm demo reset**.

```sh
docker compose --env-file .env.competition -f compose.demo.yaml down
```

The database volume persists across shutdown and restart. For a full wipe of this synthetic database, explicitly use `down --volumes` with the same project and file. That command permanently removes all visitor workspaces in this Compose stack.

### Reproduce the local arm64 OCI artifact

```sh
mkdir -p target
docker buildx build --no-cache --platform linux/arm64 --provenance=false \
  --build-arg SOURCE_DATE_EPOCH=1796342400 \
  --output type=oci,dest=target/cashback-detective-arm64.tar,rewrite-timestamp=true .
```

This export stays local. The base images use digest pins, and the production build uses the Maven Wrapper checksum and npm lockfile. The comparison used timestamp normalization and excluded generated provenance metadata from the reproducibility comparison. Other architectures and future package repository changes remain outside the measured scope. [Docker timestamp normalization](https://docs.docker.com/build/exporters/image-registry/)

### Deployment controls

- The runtime image carries Java 21 and the production JAR. The Node and JDK builder, package caches, workspace secrets and local data are excluded. The application runs as UID/GID 10001 on a read-only filesystem with bounded temporary storage, dropped capabilities and privilege escalation disabled.
- The Compose CPU, memory, JVM heap and process limits apply to the local release. The app responds to SIGTERM and has a 30-second container stop grace period. The database health check authenticates with the restricted app role. The app's unauthenticated `GET /healthz` probe returns a bare 200 when Spring is ready and the database accepts a query, or a bare 503 when unavailable.
- Compose secrets give the app its own database password. The bootstrap administrator secret is mounted only into PostgreSQL. The first boot initializes the schema and role, then the runtime role applies Flyway migrations. The app depends on database readiness.
- The `synthetic-demo` profile seeds isolated visitors and enforces API-side restrictions on arbitrary multipart uploads and private inputs. Monthly automation is opt-in. The scheduler catches up eligible due runs when the app is running and the database is available.
- Start with [.env.competition.example](../.env.competition.example) to see available settings. Keep the actual file and the directory it references private. Compose mounts each secret file read-only and the credential values are absent from the service environment. Hosted operators must provide managed secret storage.

### Troubleshooting

| Symptom | Check |
| --- | --- |
| Docker CLI unavailable | Start Docker Desktop, then confirm `docker version` and `docker compose version`. On macOS where Docker Desktop did not add the CLI to PATH, prepend `/Applications/Docker.app/Contents/Resources/bin`. |
| Port already in use | Change `DEMO_HTTP_PORT` in the private environment file and use the new port in the browser and health command. |
| Database unhealthy after a password change | A saved database keeps the original role credentials. Restore the matching secret or rotate both roles and their mounted secrets explicitly. Use a fresh volume only when losing all synthetic workspaces is acceptable. |
| App startup or readiness failure | Check `ps` and `logs --tail 50 app db` using the same Compose file and environment. Confirm PostgreSQL is ready and the environment points to the matching volume secrets. Review logs before sharing. |
| Session expired after an app restart | Enter a fresh synthetic visitor session. Persisted database records and execution histories survive, but sessions are in memory. |
| Schedule appears idle | Verify the card has eligible coverage, the schedule is enabled and due in the configured timezone, and both containers are healthy. |

### Hosted requirements and release restrictions

Before any public release, configure a TLS-terminating proxy with trusted forwarding headers, secure cookies, private database networking, operator-managed secrets, quotas, monitoring, and tested restore procedures. Verify HTTPS session and CSRF behavior and resource limits at the hosted origin. Recheck outstanding Spring advisories and scan the packaged image before publication. Keep the app restricted to synthetic capabilities and review tracked and historical files before publishing. Real financial-data use remains blocked by issuer verification, legacy redaction remediation, whole-account erasure, retention and backup controls, and parser process isolation.

### Verification

| Check | Observed result |
| --- | --- |
| Clean release packaging | Docker Compose built the Linux arm64 Java 21 and PostgreSQL images. Runtime Java reported Temurin 21.0.13.1. The app image is `sha256:1cbe308c88ea3f2552976cf656012b0e45de36b9c629484d383c29ccd124fdfe`. |
| Independent build comparison | Two clean normalized Linux arm64 OCI exports of the final application image had the same manifest digest, `sha256:de5270cd7648a48ea072b04c719eebeeb25f79e9dab4ca427aaf67f443edc4ac`. |
| Packaged application | 53,461,772-byte executable JAR, SHA-256 `e4585f9db87fd603eede6db92e577cc6a3408678420b7517bff8a3f5c57721a5`. The React entry point is under `BOOT-INF/classes/web/`. |
| Backend regression | 90 passed, 0 failed, 0 skipped using `CASHBACK_RUN_DB_TESTS=1 scripts/with-java21 ./mvnw -B -ntp -Pproduction clean verify`. |
| Packaged browser coverage | One workflow each in Chrome, Firefox and Playwright WebKit. All three passed. Verified guest entry and isolation, direct multipart denial, bundled import and deduplication, dashboard filtering, refund evidence, manual reconciliation, PDF and CSV downloads, complaint drafting, automation history and visitor reset. |
| Financial verification | The dashboard and CSV reported ₹1,768.00 expected, ₹0.00 credited and ₹1,768.00 potential discrepancy. PostgreSQL independently confirmed those amounts for one scheduled February publication in each browser run. The scheduling probe used a bounded polling override and a controlled March 7 synthetic run slot. |
| Recovery and isolation | Database shutdown yielded an empty HTTP 503 from the app probe. After recovery it returned 200. An app restart retained the synthetic workspace and picked up a due scheduled execution, publishing the same February amounts once. A guest card remained protected from unauthenticated access after restart. |
| Runtime controls | Both containers were healthy after restoring the default polling settings. All seven Flyway migrations succeeded. The app ran as UID/GID 10001 on a read-only root, with dropped capabilities and no privilege escalation. The database role lacked superuser, database creation, role creation and replication privileges. PostgreSQL had no published port and its network was internal. |
| Publication hygiene | A review at the packaging commit covered 259 reachable historical blobs. It found no unexpected document paths, configured credential matches, tracked secret indicators or probable card numbers under the patterns used. The image metadata and application JAR passed the local-secret checks. This scan is limited to the repository and observed artifact, and is separate from vulnerability scanning. |

If Docker Desktop stalls on a file mount, choose a new directory inside a Docker-shared, private location. On a fresh checkout, supply that directory as the argument to `scripts/setup-competition`. For an existing volume, copy the matching credentials to the new location before updating the two `*_SECRET_FILE` entries. The parent directory should remain owner-only. The initial Mac verification used this approach when its Downloads directory stalled. Earlier trial containers were removed without deleting database volumes.

Existing local commits retain the author and committer metadata recorded when they were created. The publication history procedure below applies only to the separate release candidate.

## Milestone 7.2 | GitHub preparation

The [public GitHub repository](https://github.com/ramyayr1212/cashback-detective) uses default branch `main` and the MIT license. The published scope is the committed application source, reviewed synthetic fixtures and text evidence reachable from the approved publication copy. Local environment files, original financial documents, screenshots and private Codex refs were excluded. The local repository uses the approved Git author name and GitHub noreply address.

### Publication identity correction

The original local history is retained. In the separate publication copy, an owner-approved correction replaces only the exact inferred workstation identity in author and committer fields. Commit order, parent topology, messages, author and committer timestamps, timezones and file trees are preserved. The publication commit IDs therefore differ. The old-to-new mapping and equivalence report are maintained privately as competition evidence. This history correction is disclosed here without republishing the old email.

### Portable setup verification

A disposable local clone started with no development environment file, competition environment file, database volume or copied credentials. The setup script generated two independent 48-character secrets, preserved the configuration on a second invocation, and kept the local files ignored. Compose built from that checkout, started both services on its own loopback port and returned HTTP 200 for readiness and the packaged frontend. The disposable checkout, credentials, containers and database volume were removed. The current competition stack was left intact.

### Publication review

- The reachable-history scan found no configured-secret matches, recognized tokens, probable card numbers, unexpected financial file paths, private screenshots or user-specific home directory paths. Email-like content hits were synthetic addresses under `example.invalid`. Historical documentation includes generic Mac tool paths as environment evidence. Public startup instructions use checkout-relative commands.
- Docker Scout 1.28.0 was available. Both local image scan attempts stopped at Docker account authentication before reporting findings. Image vulnerability scan results remain pending. Spring still lists the fixes for the three tracked 6.2.19 advisories in the enterprise-only 6.2.20 release. Keep the release local and synthetic while the image scan and hosted controls remain open. [XSLT advisory](https://spring.io/security/cve-2026-47884/) · [SSE advisory](https://spring.io/security/cve-2026-59313/) · [Escaped errors advisory](https://spring.io/security/cve-2026-59281/)
- The official, checksum-verified GitHub CLI 2.106.1 was installed in the ignored publication directory. The operator completed browser authentication, and `gh api user --jq .login` confirmed `ramyayr1212` before publication. [GitHub CLI authentication](https://cli.github.com/manual/gh_auth_login)
- The user approved MIT, recorded in [LICENSE](../LICENSE). The publication authorization covered only the verified candidate branch. [GitHub licensing guidance](https://docs.github.com/en/repositories/managing-your-repositorys-settings-and-features/customizing-your-repository/licensing-a-repository)

### Verified publication

GitHub reported the repository as public and MIT licensed, with `main` as its default branch. GitHub linked both author and committer on the published tip to the approved account. An unauthenticated clone contained 41 commits and 118 tracked files at `e06fa04e446e75482df5636d9abc6629df13579a`. All commit IDs and the tip tree matched the audited publication candidate. The only advertised branch or tag ref was `refs/heads/main`. The rendered README included the ₹1,768 example. Unauthenticated requests retrieved byte-identical copies of README, LICENSE, AGENTS.md, the architecture and deployment documents, and the evidence log. The final candidate scan found no configured-secret matches, private financial files, private screenshots or probable card numbers. The application remained on loopback.

This post-publication receipt is stored in the original local repository. The public branch remains at the exact approved SHA.

### Update the public branch safely

1. Keep the original working repository without a GitHub remote. Work on a clean copy of the published branch in the ignored publication directory. Use the private old-to-new map to identify the last pair of equivalent commits and compare their tree IDs.
2. Prepare the proposed release from that mapped boundary in the separate publication checkout. For a linear series, review and transfer only the new commits with `git format-patch` and `git am`. If there are merges or attribution exceptions, verify topology and use a reviewed mapping instead. Keep the old-to-new correspondence private.
3. Compare the proposed publication tree with the intended local source tree. Audit the new commits, authors, file list, secrets and evidence. Check that the remote tip is an ancestor of the candidate tip. Obtain approval for the exact candidate SHA.
4. From the candidate only, push an explicit branch refspec using `git push --no-follow-tags <approved-url> refs/heads/main:refs/heads/main`. Avoid force pushes. Verify the public tip and file list independently after pushing.

## Milestone 7.3 | Runnable competition release

The annotated release tag is `v1.0.0`. It was prepared on the publication copy as a descendant of the previously published `main`. Keep the source repository, local evidence and private commit mapping outside the publishable scope. The [release notes and walkthrough](07-release-notes.md) are included in the source archive. The downloadable JAR is taken from the independently running Compose app. The artifact manifest records SHA-256 for the JAR and the versioned source archive.

### Platform verification

| Environment | Release evidence |
| --- | --- |
| macOS Apple Silicon | Independent Compose build and runtime exercised on Apple Silicon using Linux arm64 containers with Docker Desktop. |
| macOS Intel | Linux amd64 base manifests verified. No Intel Mac run. |
| Windows with Docker Desktop | No run. The POSIX initialization script makes a WSL 2 Linux shell the candidate setup path. The PowerShell and Windows containers paths are unverified. |
| Linux arm64 | Pinned Linux arm64 images exercised in Docker Desktop's Linux VM. No native Linux arm64 host run. |
| Linux amd64 | Linux amd64 variants available for each pinned base image. No end-to-end amd64 build or run. |

The manifest inspection covered the Node builder, Temurin JDK and JRE, and PostgreSQL. Manifest availability is narrower than an application compatibility test. [Docker multi-platform builds](https://docs.docker.com/build/building/multi-platform/) · [Docker Desktop WSL 2](https://docs.docker.com/desktop/features/wsl/)

### Independent release verification

- Cloned public `main` at `e06fa04e446e75482df5636d9abc6629df13579a` without credentials. Generated new secrets inside that clone, then ran `docker compose build --no-cache` and started a disposable Compose project on a separate loopback port. The app and database were healthy. The app returned HTTP 200 for both the React entry point and readiness probe. PostgreSQL had no host port. The app ran as UID/GID 10001 with a read-only root.
- Ran the packaged synthetic Playwright workflow with fresh lockfile dependencies in Chrome, Firefox and WebKit. All three passed. The workflow exercised visitor isolation, rejected an arbitrary upload, imported the bundled statement once, reconciled cashback and refunds, filtered the dashboard, downloaded PDF and CSV, drafted a complaint, exercised monthly execution and reset only its own workspace.
- Confirmed ₹1,768.00 expected, ₹0.00 credited and ₹1,768.00 potential discrepancy. The harness used a temporary polling override and a controlled due slot. PostgreSQL confirmed one successful February publication per browser run. The standard deployment retains its normal polling configuration.
- Extracted the executable JAR from the independently running application. It matched the prior verified JAR byte for byte. ZIP integrity, the React payload and checks for generated secret values, local identity markers and private document paths passed. Captured local synthetic dashboard and import screenshots. Removed the disposable project, fresh database volume and temporary checkout.
- Docker Scout 1.28.0 required authentication before producing findings for either image. The open Spring advisories remain tracked. The unchanged application source retains the 90-pass Milestone 7.1 backend record. This run did not repeat that suite.

### Verified GitHub release

[Cashback Detective v1.0.0](https://github.com/ramyayr1212/cashback-detective/releases/tag/v1.0.0) was published on December 4, 2026. The authenticated account was verified as `ramyayr1212`. GitHub accepted the normal fast-forward of `main` from `e06fa04` and the annotated `v1.0.0` tag in an atomic push. Unauthenticated checks confirmed that public `main` and the peeled tag point to `9adf812e1ee59c62d2a4a7778138461d9ba05f25`. The annotated tag object is `35bab27ad04b7cf10dbe8f726984135961dc976e`.

| Public download | Bytes | Independently verified SHA-256 |
| --- | ---: | --- |
| `cashback-detective-v1.0.0-source.tar.gz` | 261702 | `8762ae50ab3f4a0c78430bb83abca6f702e8ccf8a9de0c224331129d1e3945f9` |
| `cashback-detective-v1.0.0.jar` | 53461772 | `e4585f9db87fd603eede6db92e577cc6a3408678420b7517bff8a3f5c57721a5` |
| `SHA256SUMS` | 202 | `f329498777284d82b1415c9530beb756542b2de317d763b3211ae0e1d6ea64ca` |

All three files were downloaded independently without credentials. The downloaded checksum manifest also validated both artifacts. The public rendered README and tagged installation instructions were accessible. The tag and asset names carry the competition version. The executable JAR retains its existing internal Maven version `0.1.0-SNAPSHOT`. Platform limits and unresolved image scanning and Spring advisories remain as documented above. The app was kept on loopback.

This receipt is recorded locally to keep the public release at the approved commit. No private evidence or private commit mapping was uploaded.
