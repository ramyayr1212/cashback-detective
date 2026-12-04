# Stage 7 Deployment and Release

## Milestone 7.1 | Local synthetic release

The Compose stack runs the packaged React frontend and Spring Boot API on one origin. It uses a dedicated PostgreSQL database, schema, role, private network and persistent volume. The application listens on loopback through the host port mapping. This deployment is restricted to fictional financial data and bundled synthetic rules. Issuer terms remain unverified.

### Start and verify

Use Docker Desktop with Docker Compose and run these commands from the repository root. The build fetches pinned base images and locked build inputs over HTTPS. Set up the environment file once per database volume. The shell commands below generate distinct secrets without printing them. Keep the parent directory at mode 0700. Read-only secret files inside that private directory are readable by the non-root container UID when Compose mounts only those files. If the directory or one credential was lost, recover the matching credentials for the existing volume before restarting.

```sh
umask 077
[ -e .env.competition ] || cp .env.competition.example .env.competition
chmod 600 .env.competition
install -d -m 0700 .demo-secrets
if [ ! -e .demo-secrets/db-admin ] && [ ! -e .demo-secrets/db-app ]; then
  openssl rand -hex 24 | tr -d '\n' > .demo-secrets/db-admin
  openssl rand -hex 24 | tr -d '\n' > .demo-secrets/db-app
  chmod 0444 .demo-secrets/db-admin .demo-secrets/db-app
fi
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
docker buildx build --no-cache --platform linux/arm64 --provenance=false \
  --build-arg SOURCE_DATE_EPOCH=1796342400 \
  --output type=oci,dest=/tmp/cashback-detective-arm64.tar,rewrite-timestamp=true .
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

Docker Desktop stalled on mounts from the Mac Downloads directory during the first attempts. The working deployment uses the same private file secrets from a Docker-shared, owner-only directory under `/private/tmp`. Set the two `*_SECRET_FILE` paths in `.env.competition` to a persistent Docker-shared private location for continued use across Mac restarts. Preserve the credentials that match the existing volume. Compose's environment-backed secrets are incompatible with this read-only service configuration. The release keeps the read-only runtime and uses file mounts. Earlier trial containers were removed without deleting database volumes.

Git currently infers the author and committer identities from the workstation. Before publishing, confirm the identity that should appear publicly and explicitly set the approved values for this repository. Existing history remains unchanged.
