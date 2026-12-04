#!/usr/bin/env python3
"""Verify the approved public v1.0.0 release without GitHub credentials."""
import hashlib
import json
from pathlib import Path, PurePosixPath
import subprocess
import tarfile
import tempfile

from quality_checks import check, jar_integrity, private_path

SLUG = "ramyayr1212/cashback-detective"
REPO = f"https://github.com/{SLUG}"
API = f"https://api.github.com/repos/{SLUG}"
TAG = "v1.0.0"
COMMIT = "9adf812e1ee59c62d2a4a7778138461d9ba05f25"
TAG_OBJECT = "35bab27ad04b7cf10dbe8f726984135961dc976e"
SOURCE = "cashback-detective-v1.0.0-source.tar.gz"
JAR = "cashback-detective-v1.0.0.jar"
ASSETS = {
    SOURCE: (261702, "8762ae50ab3f4a0c78430bb83abca6f702e8ccf8a9de0c224331129d1e3945f9"),
    JAR: (53461772, "e4585f9db87fd603eede6db92e577cc6a3408678420b7517bff8a3f5c57721a5"),
    "SHA256SUMS": (202, "f329498777284d82b1415c9530beb756542b2de317d763b3211ae0e1d6ea64ca"),
}


def fetch(url, path=None, max_bytes=2_000_000):
    args = ["curl", "-q", "--fail", "--silent", "--show-error", "--location",
            "--proto", "=https", "--proto-redir", "=https", "--max-time", "120",
            "--max-filesize", str(max_bytes), "--user-agent", "Cashback-Detective-release-integrity"]
    if path:
        args.extend(("--output", str(path)))
    return subprocess.check_output([*args, url], timeout=125)


def verify_source(path):
    prefix = "cashback-detective-v1.0.0/"
    expected = {"README.md", "LICENSE", "Dockerfile", "Dockerfile.demo-db", "compose.demo.yaml",
                "scripts/setup-competition", "docs/07-release-notes.md", "docs/07-deployment.md",
                "frontend/package-lock.json", "fixtures/synthetic/reconciliation/statement.csv"}
    files = set()
    with tarfile.open(path, "r:gz") as archive:
        for entry in archive:
            check(entry.name == prefix.rstrip("/") or entry.name.startswith(prefix), "Unexpected source archive root")
            name = entry.name[len(prefix):]
            check(not PurePosixPath(name).is_absolute() and ".." not in PurePosixPath(name).parts and
                  (entry.isdir() or entry.isfile()), "Source archive contains an unsafe entry")
            if entry.isfile():
                check(name not in files and not private_path(name), f"Unexpected source archive file: {name}")
                files.add(name)
                if name in {"scripts/setup-competition", "mvnw"}:
                    check(entry.mode & 0o111, f"Missing executable bit: {name}")
    check(expected <= files, "Source archive is missing runnable setup files")
    print(f"Source archive passed inventory and path checks ({len(files)} files)")


def main():
    ref = json.loads(fetch(f"{API}/git/ref/tags/{TAG}"))["object"]
    check(ref["type"] == "tag" and ref["sha"] == TAG_OBJECT, "Approved annotated tag is missing or changed")
    tagged = json.loads(fetch(f"{API}/git/tags/{TAG_OBJECT}"))["object"]
    check(tagged["type"] == "commit" and tagged["sha"] == COMMIT, "Release tag target changed")
    release = json.loads(fetch(f"{API}/releases/tags/{TAG}"))
    check(not release["draft"] and release["tag_name"] == TAG and
          release["html_url"] == f"{REPO}/releases/tag/{TAG}", "Approved public release is unavailable")
    check(b"Synthetic Competition Release" in fetch(release["html_url"]), "Public release page is missing")
    check(len(release["assets"]) == len(ASSETS) and {a["name"] for a in release["assets"]} == set(ASSETS),
          "Release asset list differs from approval")
    with tempfile.TemporaryDirectory(prefix="cashback-public-release-") as scratch:
        root = Path(scratch)
        for asset in release["assets"]:
            name = asset["name"]
            size, digest = ASSETS[name]
            url = f"{REPO}/releases/download/{TAG}/{name}"
            check(asset["browser_download_url"] == url and asset["size"] == size, f"{name}: unexpected metadata")
            path = root / name
            fetch(url, path, size)
            with path.open("rb") as stream:
                actual = hashlib.sha256(stream.read()).hexdigest()
            check(path.stat().st_size == size and actual == digest, f"{name}: release size or SHA-256 mismatch")
            print(f"{name}: {size} bytes, SHA-256 {actual}", flush=True)
        approved_manifest = "".join(f"{ASSETS[name][1]}  {name}\n" for name in (SOURCE, JAR))
        check((root / "SHA256SUMS").read_text() == approved_manifest, "Release checksum manifest changed")
        verify_source(root / SOURCE)
        jar_integrity(root / JAR)
    raw = f"https://raw.githubusercontent.com/{SLUG}/{COMMIT}"
    check(b"1,768" in fetch(f"{raw}/README.md") and b"scripts/setup-competition" in fetch(f"{raw}/docs/07-release-notes.md")
          and b"Troubleshooting" in fetch(f"{raw}/docs/07-deployment.md"), "Tagged installation docs are unavailable")
    print(f"Public release verified: {TAG} at {COMMIT}")


if __name__ == "__main__":
    main()
