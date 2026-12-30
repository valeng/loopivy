#!/usr/bin/env bash
# Fast gates for every commit. A tool that is missing or fails counts as not passed.
set -euo pipefail
cd "$(dirname "$0")/.."

fail() { echo "GATE FAILED: $1" >&2; exit 1; }

# Tracked and new files, without build output or vendored code. The filter is not a ':!vendor' pathspec,
# because git ls-files prints nothing when that is combined with a single tracked path.
files() { git ls-files --cached --others --exclude-standard -- "$@" | { grep -vE '^(vendor|\.claude/skills)/' || true; }; }
# Prints matches and succeeds when there are any.
found() {
  local pattern="$1" list
  shift
  mapfile -t list < <(files "$@")
  [ "${#list[@]}" -gt 0 ] && grep -nE "$pattern" "${list[@]}"
}

# Files copied from others must match their recorded hashes, with none added or removed.
unchanged() {
  local dir="$1" tree="$2" sums="$3"
  (cd "$dir" && sha256sum --quiet -c "$sums") || fail "$dir/$tree was edited"
  (cd "$dir" && find "$tree" -path '*/build' -prune -o -type f -print | LC_ALL=C sort) |
    diff - <(awk '{print $2}' "$dir/$sums") || fail "files were added to or removed from $dir/$tree"
}

echo "== vendored Projectivy API, x264 and Claude skills are unchanged"
unchanged vendor projectivy-api projectivy-api.sha256
unchanged vendor x264 x264.sha256
unchanged .claude skills skills.sha256

echo "== no skipped tests, no lint baseline, no signing material"
if found '@Ignore\b|@Disabled\b|\bassume(True|False|That|NoException)\(' '*.kt' '*.java'; then
  fail "a test is skipped"
fi
if files '*baseline*.xml' | grep .; then fail "baselines hide problems instead of fixing them"; fi
if files '*.jks' '*.keystore' '*.p12' 'keystore.properties' | grep -vx 'app/debug.keystore'; then fail "signing material in the repo"; fi

echo "== core, phonelink and shares use nothing that Android 6 lacks"
# Android lint does not check plain Kotlin modules, so these would only crash on the device. Whole packages only:
# for a single newer method on an old class, check its API level by hand.
if found 'java\.(nio\.file|time|util\.(function|stream|Optional|Base64|concurrent\.(CompletableFuture|Flow)))\b|kotlin\.io\.path' \
  'core/src/main/*.kt' 'phonelink/src/main/*.kt' 'shares/src/main/*.kt'; then
  fail "core, phonelink or shares uses an API newer than Android 6"
fi

echo "== every dependency version is pinned"
[ -n "$(files gradle/libs.versions.toml)" ] || fail "gradle/libs.versions.toml is missing"
if found '"[^"]*(\+|latest\.(release|integration)|-SNAPSHOT)"' 'gradle/libs.versions.toml'; then
  fail "a version is not pinned"
fi
[ -s gradle/verification-metadata.xml ] || fail "gradle/verification-metadata.xml is missing"

echo "== complexity, style and duplicated blocks"
./gradlew --quiet detekt cpd || fail "detekt or cpd"

echo "Quality gates passed."
