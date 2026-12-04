#!/usr/bin/env python3
"""Run CI checks with disposable synthetic services and bounded child processes."""
import argparse
import contextlib
import json
import os
from pathlib import Path
import re
import secrets
import signal
import socket
import ssl
import subprocess
import tempfile
import time
from urllib.error import URLError
from urllib.request import urlopen
import zipfile

ROOT = Path(__file__).resolve().parents[1]
JAR = ROOT / "target/cashback-detective-0.1.0-SNAPSHOT.jar"
COMPOSE = ROOT / "compose.demo.yaml"
POSTGRES = re.search(r"^FROM (postgres:[^\s]+)", (ROOT / "Dockerfile.demo-db").read_text())[1]


def stop(process):
    if process.poll() is None:
        os.killpg(process.pid, signal.SIGTERM)
        try:
            process.wait(timeout=8)
        except subprocess.TimeoutExpired:
            os.killpg(process.pid, signal.SIGKILL)
            process.wait(timeout=5)


def run(args, seconds=25, *, cwd=ROOT, env=None, capture=False, quiet=False, merge_stderr=False):
    output = subprocess.PIPE if capture else subprocess.DEVNULL if quiet else None
    errors = subprocess.STDOUT if merge_stderr else None
    with subprocess.Popen(args, cwd=cwd, env=env, stdout=output, stderr=errors, text=True, start_new_session=True) as process:
        try:
            result, _ = process.communicate(timeout=seconds)
        finally:
            stop(process)
        if process.returncode:
            raise subprocess.CalledProcessError(process.returncode, args, output=result)
        return result.strip() if capture else None


def ready(check, description, process=None):
    for _ in range(60):
        if process is not None and process.poll() is not None:
            raise RuntimeError(f"{description} exited before readiness")
        try:
            if check():
                return
        except (URLError, subprocess.CalledProcessError):
            pass
        time.sleep(0.5)
    raise RuntimeError(f"{description} failed readiness")


def mask(value):
    if os.environ.get("GITHUB_ACTIONS") == "true":
        print(f"::add-mask::{value}", flush=True)


@contextlib.contextmanager
def postgres():
    name = f"cashback-ci-{secrets.token_hex(6)}"
    password = secrets.token_hex(24)
    mask(password)
    env = dict(os.environ, POSTGRES_DB="cashback_ci", POSTGRES_USER="cashback_ci", POSTGRES_PASSWORD=password)
    try:
        run(["docker", "run", "--detach", "--name", name, "--publish", "127.0.0.1::5432",
             "--env", "POSTGRES_DB", "--env", "POSTGRES_USER", "--env", "POSTGRES_PASSWORD",
             "--env", "POSTGRES_INITDB_ARGS=--auth-host=scram-sha-256", POSTGRES], 120, env=env, quiet=True)
        query = ["docker", "exec", name, "sh", "-ec",
                 'PGPASSWORD="$POSTGRES_PASSWORD" psql -h 127.0.0.1 -U "$POSTGRES_USER" -d "$POSTGRES_DB" -Atqc "select 1"']
        ready(lambda: run(query, 4, capture=True) == "1", "PostgreSQL")
        port = run(["docker", "port", name, "5432/tcp"], capture=True).rsplit(":", 1)[1]
        yield dict(env, POSTGRES_HOST_PORT=port)
    finally:
        subprocess.run(["docker", "rm", "-fv", name], timeout=20, stdout=subprocess.DEVNULL,
                       stderr=subprocess.DEVNULL, check=False)


def bootstrap_maven():
    command = ["scripts/with-java21", "./mvnw", "--version"]
    for attempt in range(1, 4):
        try:
            print(run(command, 40, capture=True, merge_stderr=True), flush=True)
            return
        except subprocess.CalledProcessError as error:
            output = error.output or ""
            print(output, flush=True)
            if attempt == 3 or not re.search(r"(?:wget|curl): Failed to fetch https://", output):
                raise
            print(f"Maven distribution download failed on attempt {attempt}; retrying bootstrap only.", flush=True)
            time.sleep(2 * attempt)


def package():
    if (ROOT / ".env").exists():
        raise RuntimeError("Run the CI package check from a clean checkout without a local .env file")
    bootstrap_maven()
    with postgres() as env:
        run(["scripts/with-java21", "./mvnw", "-B", "-ntp", "-C", "-Pproduction", "-Dspring.test.mockmvc.print=NONE",
             "clean", "verify"], 420, env=dict(env, CASHBACK_RUN_DB_TESTS="1", SPRING_PROFILES_ACTIVE="local",
                                             CASHBACK_LOCAL_LOGIN="", CASHBACK_LOCAL_PASSWORD=""))
    with zipfile.ZipFile(JAR) as jar:
        paths = jar.namelist()
        if jar.testzip() or "BOOT-INF/classes/web/index.html" not in paths:
            raise RuntimeError("Executable JAR is missing the packaged frontend or has a bad ZIP entry")
        if any(re.search(r"(?:^|/)\.env(?:[./]|$)|\.(?:key|pem|p12|xlsx?|pdf)$", p, re.I) for p in paths):
            raise RuntimeError("Unexpected private file type in packaged JAR")


def health(url, tls=None):
    with urlopen(url + "/healthz", timeout=2, context=tls) as response:
        return response.status == 200 and response.read() == b""


def session(url, tls=None):
    with urlopen(url + "/api/v1/session", timeout=4, context=tls) as response:
        return json.load(response)


def free_port():
    with socket.socket() as probe:
        probe.bind(("127.0.0.1", 0))
        return probe.getsockname()[1]


def loopback_tls(workspace, env):
    password = secrets.token_hex(24)
    mask(password)
    keystore = workspace / "loopback.p12"
    certificate = workspace / "loopback.pem"
    keytool = ["scripts/with-java21", "keytool"]
    store = ["-keystore", str(keystore), "-storepass:env", "CASHBACK_CI_TLS_PASSWORD", "-alias", "loopback"]
    keytool_env = dict(env, CASHBACK_CI_TLS_PASSWORD=password)
    run(keytool + ["-genkeypair", "-storetype", "PKCS12", "-keyalg", "RSA", "-keysize", "2048",
                   "-dname", "CN=127.0.0.1", "-ext", "SAN=ip:127.0.0.1", "-validity", "1"] + store,
        env=keytool_env)
    run(keytool + ["-exportcert", "-rfc", "-file", str(certificate)] + store, env=keytool_env)
    env.update(SERVER_SSL_ENABLED="true", SERVER_SSL_KEY_STORE=keystore.as_uri(),
               SERVER_SSL_KEY_STORE_TYPE="PKCS12", SERVER_SSL_KEY_STORE_PASSWORD=password)
    return ssl.create_default_context(cafile=str(certificate))


def browsers(engine):
    for profile in ("local", "synthetic-demo"):
        with postgres() as db, tempfile.TemporaryDirectory(prefix="cashback-ci-browser-") as temp:
            workspace = Path(temp)
            profile_is_demo = profile == "synthetic-demo"
            schema = "demo_ci" if profile_is_demo else "public"
            password = secrets.token_urlsafe(32)
            mask(password)
            creds = workspace / "credentials.json"
            creds.touch(mode=0o600)
            creds.write_text(json.dumps({"login": "synthetic-ci", "password": password}))
            port = free_port()
            app_env = dict(db, SPRING_PROFILES_ACTIVE=profile, SERVER_ADDRESS="127.0.0.1", SERVER_PORT=str(port),
                           SPRING_DATASOURCE_URL=f"jdbc:postgresql://127.0.0.1:{db['POSTGRES_HOST_PORT']}/cashback_ci?currentSchema={schema}",
                           SPRING_FLYWAY_SCHEMAS=schema, CASHBACK_DATA_DIR=str(workspace / "data"),
                           CASHBACK_DEMO_DATA_DIR=str(workspace / "data"), CASHBACK_LOCAL_LOGIN="synthetic-ci",
                           CASHBACK_LOCAL_PASSWORD=password, CASHBACK_LOCAL_CURATOR="true",
                           CASHBACK_LIMITS_LOGIN_CLIENT="250", CASHBACK_LIMITS_LOGIN_ACCOUNT="150",
                           CASHBACK_LIMITS_UPLOAD="80")
            tls = loopback_tls(workspace, app_env) if profile_is_demo else None
            url = f"{'https' if tls else 'http'}://127.0.0.1:{port}"
            command = [str(ROOT / "scripts/with-java21"), "java", "-jar", str(JAR)]
            with subprocess.Popen(command, cwd=workspace, env=app_env, start_new_session=True,
                                  stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL) as app:
                try:
                    ready(lambda: health(url, tls), f"{profile} application", app)
                    if session(url, tls)["syntheticDemo"] != profile_is_demo:
                        raise RuntimeError("Unexpected packaged application profile")
                    print(f"Packaged {profile} workflow on {engine}", flush=True)
                    run([str(ROOT / "scripts/with-firefox-scratch"), "npm", "test"] if engine == "firefox"
                        else ["npm", "test"], 240, cwd=ROOT / "frontend",
                        env=dict(os.environ, CASHBACK_PACKAGED_URL=url, CASHBACK_BROWSER_ENGINE=engine,
                                 CASHBACK_SYNTHETIC_DEMO_TEST="1" if profile_is_demo else "0",
                                 CASHBACK_CI_LOOPBACK_TLS="1" if tls else "0",
                                 CASHBACK_TEST_CREDENTIAL_FILE=str(creds), CASHBACK_BROWSER_CHANNEL=""))
                finally:
                    stop(app)


def docker_release():
    with tempfile.TemporaryDirectory(prefix="cashback-ci-compose-") as temp:
        workspace = Path(temp)
        secret_dir = workspace / "secrets"
        secret_dir.mkdir(mode=0o700)
        for name in ("db-admin", "db-app"):
            password = secrets.token_hex(24)
            mask(password)
            path = secret_dir / name
            path.write_text(password)
            path.chmod(0o444)
        port = free_port()
        compose = ["docker", "compose", "--env-file", os.devnull, "-f", str(COMPOSE), "-p", f"cashback-ci-{secrets.token_hex(6)}"]
        env = dict(os.environ, DEMO_DB_ADMIN_SECRET_FILE=str(secret_dir / "db-admin"),
                   DEMO_DB_APP_SECRET_FILE=str(secret_dir / "db-app"), DEMO_HTTP_PORT=str(port))
        try:
            run(compose + ["up", "-d", "--build", "--wait", "--wait-timeout", "90"], 420, env=env)
            url = f"http://127.0.0.1:{port}"
            if not health(url) or not session(url)["syntheticDemo"]:
                raise RuntimeError("Synthetic Compose readiness or policy check failed")
            if run(compose + ["port", "app", "8080"], env=env, capture=True) != f"127.0.0.1:{port}":
                raise RuntimeError("Synthetic Compose did not bind to loopback")
            db = run(compose + ["ps", "-q", "db"], env=env, capture=True)
            bindings = json.loads(run(["docker", "inspect", "--format", "{{json .HostConfig.PortBindings}}", db], capture=True))
            if bindings:
                raise RuntimeError("Synthetic Compose unexpectedly published a database port")
            print("Synthetic Compose healthy with loopback binding and no published database port")
        finally:
            run(compose + ["down", "--volumes"], 45, env=env)


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    tasks = parser.add_subparsers(dest="task", required=True)
    tasks.add_parser("package")
    tasks.add_parser("docker")
    browser = tasks.add_parser("browsers")
    browser.add_argument("engine", choices=("chromium", "firefox", "webkit"))
    args = parser.parse_args()
    if args.task == "package":
        package()
    elif args.task == "browsers":
        browsers(args.engine)
    else:
        docker_release()
