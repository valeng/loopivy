#!/usr/bin/env bash
# Fast gates for every commit. A tool that is missing or fails counts as not passed.
set -euo pipefail
cd "$(dirname "$0")/.."

fail() { echo "GATE FAILED: $1" >&2; exit 1; }

# Tracked and new files, without build output or vendored code. The filter is not a ':!vendor' pathspec,
# because git ls-files prints nothing when that is combined with a single tracked path.
files() { git ls-files --cached --others --exclude-standard -- "$@" | { grep -v '^vendor/' || true; }; }
# Prints matches and succeeds when there are any.
found() {
  local pattern="$1" list
  shift
  mapfile -t list < <(files "$@")
  [ "${#list[@]}" -gt 0 ] && grep -nE "$pattern" "${list[@]}"
}

echo "== vendored Projectivy API is unchanged"
(cd vendor && sha256sum --quiet -c projectivy-api.sha256) || fail "vendor/projectivy-api was edited"
(cd vendor && find projectivy-api -path '*/build' -prune -o -type f -print | LC_ALL=C sort) |
  diff - <(awk '{print $2}' vendor/projectivy-api.sha256) || fail "files were added to or removed from vendor/projectivy-api"

echo "== no skipped tests, no lint baseline, no signing material"
if found '@Ignore\b|@Disabled\b|\bassume(True|False|That|NoException)\(' '*.kt' '*.java'; then
  fail "a test is skipped"
fi
if files '*baseline*.xml' | grep .; then fail "baselines hide problems instead of fixing them"; fi
if files '*.jks' '*.keystore' '*.p12' 'keystore.properties' | grep -vx 'app/debug.keystore'; then fail "signing material in the repo"; fi

echo "== every dependency version is pinned"
[ -n "$(files gradle/libs.versions.toml)" ] || fail "gradle/libs.versions.toml is missing"
if found '"[^"]*(\+|latest\.(release|integration)|-SNAPSHOT)"' 'gradle/libs.versions.toml'; then
  fail "a version is not pinned"
fi
[ -s gradle/verification-metadata.xml ] || fail "gradle/verification-metadata.xml is missing"

echo "== complexity, style and duplicated blocks"
./gradlew --quiet detekt cpd || fail "detekt or cpd"

echo "Quality gates passed."
