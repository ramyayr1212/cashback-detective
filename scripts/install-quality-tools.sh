#!/bin/sh
# Install checksum-pinned tools into a caller-owned directory, with no system changes.
set -eu
umask 077
case "$(uname -s):$(uname -m)" in
    Linux:x86_64)
        trivy_platform=Linux-64bit
        trivy_sha=c9504e6ff8184b91e8e7266c84ad8538f76347f1e5488e07cb083855883cd9a6
        ;;
    Darwin:arm64)
        trivy_platform=macOS-ARM64
        trivy_sha=83a0ed9b360e31c07b9bdfed3dadea01136f83fbe3b7f6f57112b2aa033783c5
        ;;
    *) printf '%s\n' 'Unsupported quality tool platform' >&2; exit 2 ;;
esac
tool=${1:?Supply trivy or actionlint}
destination=${2:?Supply a private destination directory}
case "$tool" in
    trivy)
        url="https://github.com/aquasecurity/trivy/releases/download/v0.77.0/trivy_0.77.0_$trivy_platform.tar.gz"
        digest=$trivy_sha
        ;;
    actionlint)
        case "$(uname -s)" in
            Linux) platform=linux_amd64; digest=8aca8db96f1b94770f1b0d72b6dddcb1ebb8123cb3712530b08cc387b349a3d8 ;;
            Darwin) platform=darwin_arm64; digest=aba9ced2dee8d27fecca3dc7feb1a7f9a52caefa1eb46f3271ea66b6e0e6953f ;;
        esac
        url="https://github.com/rhysd/actionlint/releases/download/v1.7.12/actionlint_1.7.12_$platform.tar.gz"
        ;;
    *) printf '%s\n' 'Unknown quality tool' >&2; exit 2 ;;
esac
mkdir -p "$destination"
scratch=$(mktemp -d)
trap 'rm -rf "$scratch"' EXIT
curl -q -fsSL --proto '=https' --proto-redir '=https' --retry 2 --max-time 90 -o "$scratch/tool.tar.gz" "$url"
if command -v sha256sum >/dev/null; then
    printf '%s  %s\n' "$digest" "$scratch/tool.tar.gz" | sha256sum -c -
else
    printf '%s  %s\n' "$digest" "$scratch/tool.tar.gz" | shasum -a 256 -c -
fi
tar -xzf "$scratch/tool.tar.gz" -C "$scratch" "$tool"
install -m 0700 "$scratch/$tool" "$destination/$tool"
