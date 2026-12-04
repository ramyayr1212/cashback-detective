#!/usr/bin/env python3
"""Source, packaging and vulnerability gates for the synthetic repository."""
import argparse
import base64
import json
import os
from pathlib import Path
import re
import shutil
import subprocess
import tempfile
from urllib.parse import urlparse
import zipfile

ROOT = Path(__file__).resolve().parents[1]
WRAPPER = {
    "wrapperVersion": "3.3.4",
    "distributionType": "only-script",
    "distributionUrl": "https://repo.maven.apache.org/maven2/org/apache/maven/apache-maven/3.9.16/apache-maven-3.9.16-bin.zip",
    "distributionSha256Sum": "5af3b743dd8b876b5c45da33b676251e5f1687712644abb4ee519ca56e1d89ce",
}
SYNTHETIC_FIXTURES = {
    "fixtures/synthetic/reconciliation/overlap.csv",
    "fixtures/synthetic/reconciliation/statement.csv",
}
SECRET_PATTERNS = {
    "provider token": rb"(?<![\w-])(?:AKIA[A-Z0-9]{16}|ASIA[A-Z0-9]{16}|gh[pousr]_[A-Za-z0-9]{30,}|github_pat_[A-Za-z0-9_]{30,}|xox[baprs]-[A-Za-z0-9-]{12,}|sk-(?:proj-)?[A-Za-z0-9_-]{32,})(?![\w-])",
    "private key": rb"-----BEGIN (?:[A-Z0-9]+ )*PRIVATE KEY-----",
    "embedded URL credentials": rb"(?i)(?:postgres(?:ql)?|https?)://[^\s:@/]+:[^\s@/]+@",
    "literal credential assignment": rb'''(?im)^[ \t]*(?:export[ \t]+)?(?:[A-Z0-9_]*_(?:PASSWORD|TOKEN|SECRET|API_KEY)|PASSWORD)[ \t]*=[ \t]*['"]?[a-z0-9][a-z0-9./+_=-]{11,}['"]?\s*$''',
}
KNOWN_SPRING = {
    ("CVE-2026-47884", "spring-webmvc", "6.2.19"),
    ("CVE-2026-59313", "spring-webmvc", "6.2.19"),
    ("CVE-2026-59281", "spring-web", "6.2.19"),
}


def check(condition, message):
    if not condition:
        raise ValueError(message)


def command(args, timeout=30, **kwargs):
    return subprocess.check_output(args, cwd=ROOT, timeout=timeout, **kwargs)


def probable_pan(text):
    for match in re.finditer(rb"(?<![\w-])(?:\d[ \t-]?){12,18}\d(?![\w-])", text):
        digits = bytes(c - 48 for c in match[0] if 48 <= c <= 57)
        if digits[0] not in (3, 4, 5, 6):
            continue
        checksum = 0
        for i, digit in enumerate(reversed(digits)):
            value = digit * (1 + i % 2)
            checksum += value - 9 if value > 9 else value
        if checksum % 10 == 0:
            yield match.start()


def private_path(path):
    if path in (".env.example", ".env.competition.example", "evidence/screenshots/.gitkeep"):
        return False
    parts = Path(path).parts
    if any(p.lower() in {"credentials", "secrets", ".demo-secrets", ".publication", ".aws",
                         "screenshots", "local-data", "demo-data", "quarantine"} or
           p.startswith(".env") for p in parts):
        return True
    return (Path(path).suffix.lower() in {".pdf", ".csv", ".tsv", ".xls", ".xlsx", ".xlsm", ".ofx", ".qfx",
                                         ".key", ".pem", ".p12", ".pfx", ".jks", ".keystore", ".sqlite",
                                         ".db", ".dump", ".jar", ".zip", ".7z", ".gz"} and
            path not in SYNTHETIC_FIXTURES)


def source():
    paths = command(["git", "ls-files", "-z"]).decode().strip("\0").split("\0")
    findings = []
    for path in paths:
        file = ROOT / path
        if private_path(path) or file.is_symlink():
            findings.append(f"{path}: private file type/path or symlink")
            continue
        data = file.read_bytes()
        if b"\0" in data:
            findings.append(f"{path}: unexpected binary file")
            continue
        for category, pattern in SECRET_PATTERNS.items():
            for match in re.finditer(pattern, data):
                findings.append(f"{path}:{data.count(bytes([10]), 0, match.start()) + 1}: {category}")
        for offset in probable_pan(data):
            findings.append(f"{path}:{data.count(bytes([10]), 0, offset) + 1}: probable payment card number")
    if findings:
        raise ValueError("\n".join(findings))
    print(f"Source policy passed for {len(paths)} tracked files")


def dependencies():
    properties = dict(line.split("=", 1) for line in
                      (ROOT / ".mvn/wrapper/maven-wrapper.properties").read_text().splitlines() if "=" in line)
    check(properties == WRAPPER, "Maven Wrapper version, trusted URL or SHA-256 differs from the reviewed pin")
    package = json.loads((ROOT / "frontend/package.json").read_text())
    lock = json.loads((ROOT / "frontend/package-lock.json").read_text())
    check(lock["lockfileVersion"] == 3, "Expected npm lockfile format 3")
    for key in ("dependencies", "devDependencies", "optionalDependencies", "engines"):
        check(package.get(key, {}) == lock["packages"][""].get(key, {}), f"npm lockfile mismatch: {key}")
    check(len(lock["packages"]) > 1, "npm lockfile is missing resolved dependencies")
    for name, info in lock["packages"].items():
        if not name:
            continue
        if info.get("inBundle") is True:
            parent, separator, _ = name.rpartition("/node_modules/")
            outer = lock["packages"].get(parent, {})
            check(separator and not outer.get("inBundle") and outer.get("resolved") and outer.get("integrity"),
                  f"{name}: bundled dependency has no pinned parent archive")
            continue
        resolved = urlparse(info.get("resolved", ""))
        pin = info.get("integrity", "").split("-", 1)
        check(resolved.scheme == "https" and resolved.netloc == "registry.npmjs.org",
              f"{name}: unexpected dependency registry")
        check(len(pin) == 2 and pin[0] == "sha512" and len(base64.b64decode(pin[1], validate=True)) == 64,
              f"{name}: missing SHA-512 integrity pin")
    print("Maven Wrapper checksum and npm package-lock pins verified")


def deployment():
    compose = json.loads(command(["docker", "compose", "--env-file", os.devnull, "-f", "compose.demo.yaml",
                                  "config", "--format", "json"],
                                 env=dict(os.environ, DEMO_HTTP_PORT="8088", DEMO_DB_ADMIN_SECRET_FILE=".demo-secrets/db-admin",
                                          DEMO_DB_APP_SECRET_FILE=".demo-secrets/db-app")))
    app, db = (compose["services"][name] for name in ("app", "db"))
    ports = app.get("ports", [])
    check(len(ports) == 1 and ports[0].get("host_ip") == "127.0.0.1" and
          ports[0].get("target") == 8080 and not db.get("ports"), "Unsafe synthetic service port mapping")
    check(set(db["networks"]) == {"database"} and compose["networks"]["database"]["internal"] is True,
          "PostgreSQL must use the private internal network")
    check(app["environment"]["SPRING_PROFILES_ACTIVE"] == "synthetic-demo"
          and app["read_only"] and "ALL" in app["cap_drop"]
          and "no-new-privileges:true" in app["security_opt"]
          and app["environment"]["SPRING_CONFIG_IMPORT"] == "configtree:/run/secrets/"
          and app["secrets"] == [{"source": "demo_app_password", "target": "spring.datasource.password"}],
          "Synthetic app isolation or secret mounting changed")
    for name, service in compose["services"].items():
        check(not service.get("privileged") and service.get("network_mode") != "host" and
              not any("docker.sock" in str(v) for v in service.get("volumes", [])),
              f"{name}: unsafe privilege or host mount")
        for key in service.get("environment", {}):
            check(not re.search(r"(?:PASSWORD|TOKEN|SECRET)$", key, re.I), f"{name}: direct environment secret")
    print("Synthetic Compose policy verified")


def jar_integrity(path):
    with zipfile.ZipFile(path) as jar:
        names = set(jar.namelist())
        check(len(names) == len(jar.namelist()) and jar.testzip() is None, "Invalid JAR ZIP or duplicate entries")
        approved_fixture = "BOOT-INF/classes/synthetic-demo/statement.csv"
        check(not any(Path(p).is_absolute() or ".." in Path(p).parts or
                      (private_path(p) and p != approved_fixture and
                       not re.fullmatch(r"BOOT-INF/lib/[^/]+\.jar", p)) for p in names),
              "JAR contains an unexpected document, secret file or path")
        manifest = jar.read("META-INF/MANIFEST.MF").decode()
        check("Main-Class: org.springframework.boot.loader.launch.JarLauncher" in manifest and
              "Start-Class: com.cashbackdetective.CashbackApplication" in manifest, "Missing Boot launcher metadata")
        html = jar.read("BOOT-INF/classes/web/index.html").decode()
        assets = re.findall(r"(?:href|src)=[\x22'](/assets/[^\x22']+)", html)
        check(any(p.endswith(".js") for p in assets) and any(p.endswith(".css") for p in assets)
              and all("BOOT-INF/classes/web" + p in names for p in assets), "Missing packaged React assets")
        check(any(p.startswith("BOOT-INF/lib/") and p.endswith(".jar") for p in names),
              "Missing packaged Java runtime dependencies")
    print(f"Executable JAR and embedded frontend passed: {Path(path).name}")


def vulnerabilities(report, expected_type):
    results = json.loads(report.read_text())["Results"]
    check(any(target.get("Type") == expected_type and target.get("Packages") for target in results)
          if expected_type else any(target.get("Class") == "os-pkgs" and target.get("Packages") for target in results),
          "Scanner did not inventory the expected package set")
    findings = set()
    for target in results:
        for v in target.get("Vulnerabilities") or []:
            findings.add((v["VulnerabilityID"], v["PkgName"], v["InstalledVersion"], v.get("Severity", "UNKNOWN")))
    blockers = 0
    for identifier, package, installed, severity in sorted(findings):
        group, _, artifact = package.partition(":")
        reviewed = group == "org.springframework" and (identifier, artifact, installed) in KNOWN_SPRING
        blocking = not reviewed and severity not in {"LOW", "MEDIUM"}
        state = "KNOWN UNRESOLVED" if reviewed else "BLOCKING" if blocking else "REVIEW REQUIRED"
        print(f"{state}: {identifier} {package} {installed} {severity}")
        blockers += blocking
    print(f"{len(results)} analyzed targets, {len(findings)} distinct findings, {blockers} blocking")
    return 1 if blockers else 0


def scan_targets(args, workspace):
    if args.kind == "image":
        return [(["image", "--image-src", "docker"], args.image, None)]
    java = workspace / "java"
    java.mkdir()
    shutil.copy2(args.jar, java / "application.jar")
    npm = workspace / "npm"
    npm.mkdir()
    shutil.copy2(ROOT / "frontend/package-lock.json", npm / "package-lock.json")
    return [
        (["rootfs", "--pkg-types", "library"], java, "jar"),
        (["fs", "--include-dev-deps"], npm, "npm"),
    ]


def scan(args):
    scanner = shutil.which(args.trivy)
    if scanner is None:
        print(f"SCAN UNAVAILABLE: {args.kind}: Trivy executable not found")
        return 2
    scanner = str(Path(scanner).resolve())
    status = 0
    with tempfile.TemporaryDirectory(prefix="cashback-security-scan-") as directory:
        workspace = Path(directory)
        for index, (mode, target, expected_type) in enumerate(scan_targets(args, workspace)):
            report = workspace / f"report-{index}.json"
            try:
                subprocess.run([scanner, *mode, "--scanners", "vuln", "--ignorefile", os.devnull,
                                "--list-all-pkgs", "--no-progress", "--format", "json", "--output", str(report),
                                "--timeout", "4m", str(target)], cwd=workspace, check=True, timeout=255)
                status = max(status, vulnerabilities(report, expected_type))
            except (OSError, ValueError, KeyError, subprocess.SubprocessError) as error:
                print(f"SCAN UNAVAILABLE: {expected_type or target}: {error}")
                status = 2
    return status


if __name__ == "__main__":
    parser = argparse.ArgumentParser()
    tasks = parser.add_subparsers(dest="task", required=True)
    for task in ("source", "dependencies", "deployment"):
        tasks.add_parser(task)
    tasks.add_parser("jar").add_argument("path", type=Path)
    scan_args = tasks.add_parser("scan")
    scan_args.add_argument("kind", choices=("dependencies", "image"))
    scan_args.add_argument("trivy")
    scan_args.add_argument("--jar", type=Path)
    scan_args.add_argument("--image")
    args = parser.parse_args()
    if args.task == "jar":
        jar_integrity(args.path)
    elif args.task == "scan":
        if not (args.jar if args.kind == "dependencies" else args.image):
            parser.error("Supply --jar for dependencies or --image for an image scan")
        raise SystemExit(scan(args))
    else:
        {"source": source, "dependencies": dependencies, "deployment": deployment}[args.task]()
