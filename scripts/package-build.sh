#!/usr/bin/env bash
set -euo pipefail

if (( $# != 3 )); then
  echo "Usage: bash scripts/package-build.sh PAPER_ARTIFACT_DIR FABRIC_ARTIFACT_DIR OUTPUT.zip" >&2
  exit 2
fi
root=$(cd -- "$(dirname -- "${BASH_SOURCE[0]}")/.." && pwd)
shopt -s nullglob
paper=("$1"/SpeedrunPlugin-*.jar)
fabric=("$2"/SpeedrunClient-*.jar)
if (( ${#paper[@]} != 1 || ${#fabric[@]} != 1 )); then
  printf 'Expected one Paper and one Fabric JAR; found %s and %s\n' "${#paper[@]}" "${#fabric[@]}" >&2
  exit 1
fi

stage=$(mktemp -d)
trap 'rm -rf -- "$stage"' EXIT
mkdir -p -- "$(dirname -- "$3")"
output=$(cd -- "$(dirname -- "$3")" && pwd)/$(basename -- "$3")
unzip -tq "${paper[0]}"
unzip -tq "${fabric[0]}"
cp -- "${paper[0]}" "${fabric[0]}" "$stage/"
cp -- "$root/docs/INSTALL.md" "$stage/"
cp -- "$root/SpeedrunPlugin/README.md" "$stage/PAPER.md"
cp -- "$root/SpeedrunClient/README.md" "$stage/FABRIC.md"
(
  cd -- "$stage"
  printf 'commit=%s\nrun=%s\n' "${GITHUB_SHA:-local}" "${GITHUB_RUN_ID:-local}" > BUILD.txt
  sha256sum -- SpeedrunPlugin-*.jar SpeedrunClient-*.jar INSTALL.md PAPER.md FABRIC.md BUILD.txt > SHA256SUMS.txt
  sha256sum --check SHA256SUMS.txt
  zip -q fresh.zip -- SpeedrunPlugin-*.jar SpeedrunClient-*.jar INSTALL.md PAPER.md FABRIC.md BUILD.txt SHA256SUMS.txt
  unzip -tq fresh.zip
  mv -- fresh.zip "$output"
)
