# Stage 4 · Build

Stage 3 approved. Milestone 4.1 is verified. The previously failed Homebrew installation was resolved by manual vendor installations.

## Milestone 4.1 · Environment check

| Check | Observed December 3, 2026 | Disposition |
| --- | --- | --- |
| Host | macOS 27.0.1, Apple Silicon arm64 | Select ARM64 installers and container images. |
| Java | OpenJDK and javac 26.0.1. Java inventory lists only 26.0.1. | Add JDK 21 alongside the existing installation and select it in the project shell. |
| Maven | No global `mvn`. Wrapper smoke test returned Apache Maven 3.9.16 using Java 26.0.1. | Repo-local Wrapper 3.3.4 pins Maven 3.9.16 and its SHA-256. Recheck under JDK 21 before backend development. |
| Node and npm | Node 26.13.1, npm 11.20.0. Node reports darwin arm64. | Vite 8.4.1 metadata declares `^20.19.0 || >=22.12.0`; Node 26.13.1 satisfies this range and installed npm executed successfully. Package installation and a React/Tailwind build remain pending frontend scaffolding. [Vite prerequisites](https://vite.dev/guide/) |
| Containers | Docker and `psql` absent from PATH. Docker.app absent at the standard system and user Applications paths. | Docker Desktop supplies the engine and Compose. Use containerized PostgreSQL. |
| Other tools | Git 2.54.0, Homebrew 6.0.5, Python 3.9.6. | No global Maven, native PostgreSQL or Python changes needed. |

## Approved installation attempt

The Mac reported an Apple M5 (arm64), macOS 27.0.1 build 26A434, 24 GB RAM and 336 GiB available on the data volume. Homebrew 6.0.5 ran from /opt/homebrew, retrieved metadata and fetched OpenJDK 21.0.13.1 and its dependency bottles over HTTPS with checksum verification. No certificate error was observed during those downloads.

Homebrew classified this macOS 27 build as prerelease and Tier 2. The approved JDK installation exited with `unknown install step: run` during Fontconfig post-installation. Homebrew reported seven dependency packages present afterward, including Fontconfig. The JDK formula was absent. Java and javac outside the project still reported 26.0.1. Node 26.13.1 and npm 11.20.0 were unchanged. No package cleanup or security changes were made.

Docker Desktop for Apple Silicon meets the architecture and memory requirements. Docker documents support for generally available macOS releases, and support for this particular build could not be confirmed. The cask fetch was stopped after the JDK failure and Docker Desktop was not installed. [Docker Mac requirements](https://docs.docker.com/desktop/setup/install/mac-install/) · [Docker support policy](https://docs.docker.com/support/)

## Manual installation and verification

Install Eclipse Temurin JDK 21 for macOS AArch64 using its official installer. For Docker Desktop, use Docker's official Apple Silicon installer and complete first-run setup manually. If the installer or the engine rejects the macOS build, stop and use a vendor-supported macOS environment before continuing. [Temurin 21 downloads](https://adoptium.net/temurin/releases/?version=21&os=mac&arch=aarch64) · [Docker Desktop installer](https://docs.docker.com/desktop/setup/install/mac-install/)

After installation, select JDK 21 in the current project shell to preserve the existing Java 26 default:

```sh
export JAVA_HOME="$(/usr/libexec/java_home -v 21)"
export PATH="$JAVA_HOME/bin:$PATH"
java -version
javac -version
./mvnw --version
docker --version
docker compose version
docker info --format '{{.ServerVersion}}'
```

The user completed both manual installations. The project launcher `scripts/with-java21` selected Temurin 21.0.13.1 for Java, javac and the Maven Wrapper (3.9.16). Outside the launcher, Java remained 26.0.1. Node 26.13.1 and npm 11.20.0 were unchanged. Docker CLI was accessed through the app bundle in the project shell. Docker Engine 29.10.1 (arm64), context desktop-linux and Compose v5.8.1 were verified. The sandbox denied access to the engine socket; the normal approval path allowed verification.

Compose pins PostgreSQL 17.12 by tag and digest, publishes only to loopback and uses an authenticated health check. The local `.env` was created with a random password, mode 600, and confirmed ignored. `docker compose config --quiet` and `docker compose up -d --wait` passed. Authenticated SQL returned PostgreSQL 17.12, database cashback_detective and query value 1. To initialize a fresh local configuration, copy the example with restrictive permissions and fill the blank password with a unique random value before starting Compose.

## Repository configuration and checks

- `mvnw` and `mvnw.cmd` are Apache Maven Wrapper 3.3.4 script-only launchers. The wrapper downloads the pinned Maven release on first use. The upstream wrapper ZIP was checked against Maven Central's published SHA-1. The Maven archive was checked against its published SHA-512 before recording its SHA-256 in the properties file. [Apache Maven Wrapper](https://maven.apache.org/tools/wrapper/)
- `.env.example` declares the proposed local runtime contract with a blank database password, loopback service address, ignored private data directory and proposed upload limits. The application and Compose wiring come in later milestones. Keep the populated `.env` out of Git.
- `sh -n mvnw`, wrapper version smoke test in temporary storage, Node and npm version and engine checks, and Git ignore checks ran successfully. Initial sandboxed artifact download failed DNS resolution. The escalated download initially found no wrapper SHA-512 sidecar, then used the available published checksums. The smoke test used Java 26, so Java 21 verification, Docker engine and Compose checks remain open.

No application was compiled, tested or started in Milestone 4.1 so far. There is no local application URL yet.
