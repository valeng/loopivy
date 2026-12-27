#!/usr/bin/env bash
# The release steps that .github/workflows/release.yml runs. Run it from the root of the repository.
#   scripts/release.sh notes X.Y.Z                         prints the release notes
#   scripts/release.sh sign UNSIGNED.apk OUT.apk [X.Y.Z]   signs, and writes OUT.apk only if every check passes
# `sign` reads LOOPIVY_KEYSTORE_BASE64 and LOOPIVY_KEYSTORE_PASSWORD, and never prints them.
set -euo pipefail

# The public certificate of the one release key. TVs refuse an update signed by any other.
CERTIFICATE=25:86:AF:71:AB:EE:80:CC:48:8E:B4:2F:26:DA:BB:9D:E4:C3:19:4F:6D:12:52:C0:8B:BB:77:66:41:B6:58:18
APPLICATION_ID=io.github.valeng.loopivy

fail() { echo "RELEASE FAILED: $1" >&2; exit 1; }

# Prints what stands under the "## " heading that starts with $2, up to the next one.
section() {
  awk -v heading="$2" '/^## / { inside = index($0, heading) == 1; next } inside' "$1"
}

notes() {
  local version="$1" changes question install
  [[ "$version" =~ ^[0-9]+\.[0-9]+\.[0-9]+$ ]] || fail "'$version' is not X.Y.Z"
  changes="$(section CHANGELOG.md "## [$version] - ")"
  [ -n "$changes" ] || fail "CHANGELOG.md has no dated section for $version"
  if grep -q "There is no release yet" README.md; then fail "README.md still says: There is no release yet"; fi
  question="$(section README.md "## Does it work on your TV?")"
  [ -n "$question" ] || fail "README.md does not ask if it works on your TV"
  install="$(section README.md "## Install")"
  [ -n "$install" ] || fail "README.md has no install steps"
  printf '## What is new\n%s\n\n## Does it work on your TV?\n%s\n\n## What you need\n%s\n\n## Install\n%s\n\n%s\n' \
    "$changes" "$question" "$(section README.md "## What you need")" "$install" \
    "Loopivy is an unofficial app. It is not affiliated with or endorsed by Projectivy, Google or YouTube."
}

sign() {
  local unsigned="$1" out="$2" version="${3:-}" tools signed about expected actual
  [ -n "${LOOPIVY_KEYSTORE_BASE64:-}" ] && [ -n "${LOOPIVY_KEYSTORE_PASSWORD:-}" ] || fail "the signing secrets are missing"
  tools="$(find "$(sed -n 's/^sdk\.dir=//p' local.properties)/build-tools" -mindepth 1 -maxdepth 1 | sort -V | tail -n 1)"

  work="$(mktemp -d)"
  trap 'rm -rf "$work"' EXIT
  signed="$work/signed.apk"
  printf '%s' "$LOOPIVY_KEYSTORE_BASE64" | base64 -d >"$work/key" 2>/dev/null ||
    fail "LOOPIVY_KEYSTORE_BASE64 is not valid base64"
  "$tools/apksigner" sign --ks "$work/key" --ks-key-alias loopivy --ks-pass env:LOOPIVY_KEYSTORE_PASSWORD \
    --out "$signed" "$unsigned" || fail "could not sign. Check the key and its password"

  expected="$(tr -d : <<<"${CERTIFICATE,,}")"
  actual="$("$tools/apksigner" verify --print-certs "$signed" |
    sed -n 's/.*certificate SHA-256 digest: //p' | sort -u)" || fail "the signature is not valid"
  [ "$actual" = "$expected" ] || fail "not signed with the release key, but with: $actual"

  about="$("$tools/aapt2" dump badging "$signed" | grep '^package: ')"
  [[ "$about" == *" name='$APPLICATION_ID' "* ]] || fail "wrong application id: $about"
  [ -z "$version" ] || [[ "$about" == *" versionName='$version' "* ]] || fail "expected $version, but built: $about"

  mv "$signed" "$out"
  echo "Signed with the release key. $about"
}

case "${1:-}:$#" in
  notes:2) notes "$2" ;;
  sign:3 | sign:4) sign "${@:2}" ;;
  *) echo "Usage: release.sh notes X.Y.Z | release.sh sign UNSIGNED.apk OUT.apk [X.Y.Z]" >&2; exit 2 ;;
esac
