#!/usr/bin/env bash
# The release steps that .github/workflows/release.yml runs. Run it from the root of the repository.
#   scripts/release.sh notes X.Y.Z                         prints the release notes
#   scripts/release.sh sign UNSIGNED.apk OUT.apk [X.Y.Z]   signs, and writes OUT.apk only if every check passes
#   scripts/release.sh sign-part UNSIGNED.apk OUT.apk APP.apk   the same, for a part for YouTube links that fits APP.apk
#   scripts/release.sh sign-phone UNSIGNED.apk OUT.apk APP.apk  the same, for the phone app of the same version as APP.apk
# Signing reads LOOPIVY_KEYSTORE_BASE64 and LOOPIVY_KEYSTORE_PASSWORD, and never prints them.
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

find_tools() {
  find "$(sed -n 's/^sdk\.dir=//p' local.properties)/build-tools" -mindepth 1 -maxdepth 1 | sort -V | tail -n 1
}

# Signs $1, which must have the application id $2. Leaves it in $signed, and what it says about itself in $about.
sign_checked() {
  local unsigned="$1" id="$2" tools expected actual
  [ -n "${LOOPIVY_KEYSTORE_BASE64:-}" ] && [ -n "${LOOPIVY_KEYSTORE_PASSWORD:-}" ] || fail "the signing secrets are missing"
  tools="$(find_tools)"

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

  about="$(about "$signed")"
  [[ "$about" == *" name='$id' "* ]] || fail "wrong application id: $about"
}

about() { "$(find_tools)/aapt2" dump badging "$1" | grep '^package: '; }
version_code() { sed -n "s/.* versionCode='\([0-9]*\)'.*/\1/p" <<<"$1"; }
version_name() { sed -n "s/.* versionName='\([^']*\)'.*/\1/p" <<<"$1"; }

# Gives the signed file its name, once every check has passed.
hand_over() {
  mv "$signed" "$1"
  echo "Signed with the release key. $about"
}

sign() {
  local out="$2" version="${3:-}"
  sign_checked "$1" "$APPLICATION_ID"
  [ -z "$version" ] || [[ "$about" == *" versionName='$version' "* ]] || fail "expected $version, but built: $about"
  hand_over "$out"
}

sign_part() {
  local out="$2" app
  app="$(about "$3")"
  sign_checked "$1" "$APPLICATION_ID"
  [[ "$about" == *" split='youtube' "* ]] || fail "not the part for YouTube links: $about"
  [ "$(version_code "$about")" = "$(version_code "$app")" ] ||
    fail "another version code than the app, so Android would not join them: $about"
  hand_over "$out"
}

sign_phone() {
  local out="$2" app
  app="$(about "$3")"
  sign_checked "$1" "$APPLICATION_ID.phone"
  [ "$(version_code "$about") $(version_name "$about")" = "$(version_code "$app") $(version_name "$app")" ] ||
    fail "another version than the app: $about"
  hand_over "$out"
}

case "${1:-}:$#" in
  notes:2) notes "$2" ;;
  sign:3 | sign:4) sign "${@:2}" ;;
  sign-part:4) sign_part "${@:2}" ;;
  sign-phone:4) sign_phone "${@:2}" ;;
  *) echo "Usage: release.sh notes X.Y.Z | sign UNSIGNED.apk OUT.apk [X.Y.Z] | sign-part UNSIGNED.apk OUT.apk APP.apk" \
    "| sign-phone UNSIGNED.apk OUT.apk APP.apk" >&2
    exit 2 ;;
esac
