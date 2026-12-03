# Stage 4 · Build

Stage 3 approved. Current scope is Milestone 4.1 environment setup. System installation is pending explicit approval. Milestones 4.2–4.6 have not started.

## Milestone 4.1 · Environment check

| Check | Observed December 3, 2026 | Disposition |
| --- | --- | --- |
| Host | macOS 27.0.1, Apple Silicon arm64 | Select ARM64 installers and container images. |
| Java | OpenJDK and javac 26.0.1. Java inventory lists only 26.0.1. | Add JDK 21 alongside the existing installation and select it in the project shell. |
| Maven | No global `mvn`. Wrapper smoke test returned Apache Maven 3.9.16 using Java 26.0.1. | Repo-local Wrapper 3.3.4 pins Maven 3.9.16 and its SHA-256. Recheck under JDK 21 before backend development. |
| Node and npm | Node 26.13.1, npm 11.20.0. Node reports darwin arm64. | Vite 8.4.1 metadata declares `^20.19.0 || >=22.12.0`; Node 26.13.1 satisfies this range and installed npm executed successfully. Package installation and a React/Tailwind build remain pending frontend scaffolding. [Vite prerequisites](https://vite.dev/guide/) |
| Containers | Docker and `psql` absent from PATH. Docker.app absent at the standard system and user Applications paths. | Docker Desktop supplies the engine and Compose. Use containerized PostgreSQL. |
| Other tools | Git 2.54.0, Homebrew 6.0.5, Python 3.9.6. | No global Maven, native PostgreSQL or Python changes needed. |

## Proposed installation

Run these only after installation approval. Homebrew's versioned JDK is keg-only. Use its exact path in the project shell to preserve the Java 26 default. No forced linking, system JDK registration or shell startup file edits are needed. Docker Desktop for Apple Silicon includes Compose. The official Apple Silicon installer is an alternative if Homebrew's cask is unsuitable. [Homebrew JDK 21](https://formulae.brew.sh/formula/openjdk%4021) · [Homebrew Docker Desktop](https://formulae.brew.sh/cask/docker-desktop) · [Docker Mac installation](https://docs.docker.com/desktop/setup/install/mac-install/)

```sh
brew install openjdk@21
brew install --cask docker-desktop
```

Once Docker Desktop is opened and any first-run prompts are completed, verify both the client and engine. Run the Java selection in the current project shell:

```sh
export JAVA_HOME="$(brew --prefix openjdk@21)/libexec/openjdk.jdk/Contents/Home"
export PATH="$JAVA_HOME/bin:$PATH"
java -version
javac -version
./mvnw --version
docker --version
docker compose version
docker info --format '{{.ServerVersion}}'
node --version
npm --version
```

## Repository configuration and checks

- `mvnw` and `mvnw.cmd` are Apache Maven Wrapper 3.3.4 script-only launchers. The wrapper downloads the pinned Maven release on first use. The upstream wrapper ZIP was checked against Maven Central's published SHA-1. The Maven archive was checked against its published SHA-512 before recording its SHA-256 in the properties file. [Apache Maven Wrapper](https://maven.apache.org/tools/wrapper/)
- `.env.example` declares the proposed local runtime contract with a blank database password, loopback service address, ignored private data directory and proposed upload limits. The application and Compose wiring come in later milestones. Keep the populated `.env` out of Git.
- `sh -n mvnw`, wrapper version smoke test in temporary storage, Node and npm version and engine checks, and Git ignore checks ran successfully. Initial sandboxed artifact download failed DNS resolution. The escalated download initially found no wrapper SHA-512 sidecar, then used the available published checksums. The smoke test used Java 26, so Java 21 verification, Docker engine and Compose checks remain open.

No application was compiled, tested or started in Milestone 4.1 so far. There is no local application URL yet.
