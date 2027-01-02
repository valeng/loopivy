#!/usr/bin/env bash
# Tests scripts/release.sh on the real release build, with throwaway keys. Run by scripts/ci.sh --full.
set -euo pipefail
cd "$(dirname "$0")/.."

unsigned="$PWD/app/build/outputs/apk/release/app-release-unsigned.apk"
release="$PWD/scripts/release.sh"
version="$(sed -n 's/.*versionName = "\(.*\)".*/\1/p' app/build.gradle.kts)"
phone="$PWD/phone/build/outputs/apk/release/phone-release-unsigned.apk"
parts="$PWD/source-youtube/build/outputs/apk/release"
for file in "$unsigned" "$phone" "$parts"/source-youtube-{armeabi-v7a,arm64-v8a,x86,x86_64}-release-unsigned.apk; do
  [ -f "$file" ] || { echo "Build assembleRelease of :app, :phone and :source-youtube first." >&2; exit 1; }
done

tmp="$(mktemp -d)"
trap 'rm -rf "$tmp"' EXIT
export LOOPIVY_KEYSTORE_PASSWORD="throwaway-password"

fail() { echo "FAILED: $1" >&2; cat "$tmp/log" >&2; exit 1; }
accepts() { local what="$1"; shift; "$@" >"$tmp/log" 2>&1 || fail "$what"; }
# Must fail, and for the expected reason.
refuses() {
  local what="$1" reason="$2"
  shift 2
  if "$@" >"$tmp/log" 2>&1; then fail "accepted $what"; fi
  grep -qF "$reason" "$tmp/log" || fail "refused $what, but not because: $reason"
}

keytool -genkeypair -keystore "$tmp/key" -storetype PKCS12 -alias loopivy -keyalg RSA -keysize 2048 -validity 2 \
  -dname CN=Throwaway -storepass "$LOOPIVY_KEYSTORE_PASSWORD" 2>/dev/null
LOOPIVY_KEYSTORE_BASE64="$(base64 -w0 "$tmp/key")"
export LOOPIVY_KEYSTORE_BASE64
fingerprint="$(keytool -list -v -keystore "$tmp/key" -storepass "$LOOPIVY_KEYSTORE_PASSWORD" 2>/dev/null |
  sed -n 's/.*SHA256: //p')"
# The same script, but with the throwaway key as the right one.
sed "s/^CERTIFICATE=.*/CERTIFICATE=$fingerprint/" "$release" >"$tmp/release.sh"

refuses "a key that is not the release key" "not signed with the release key" \
  bash "$release" sign "$unsigned" "$tmp/out.apk" "$version"
[ ! -e "$tmp/out.apk" ] || fail "left an APK with the wrong signature behind"
refuses "another version" "expected 99.0.0" bash "$tmp/release.sh" sign "$unsigned" "$tmp/out.apk" 99.0.0
refuses "a missing secret" "secrets are missing" \
  env LOOPIVY_KEYSTORE_BASE64= bash "$tmp/release.sh" sign "$unsigned" "$tmp/out.apk"
refuses "a damaged key" "not valid base64" \
  env LOOPIVY_KEYSTORE_BASE64='%%%' bash "$tmp/release.sh" sign "$unsigned" "$tmp/out.apk"
refuses "a wrong password" "could not sign" \
  env LOOPIVY_KEYSTORE_PASSWORD=wrong-password bash "$tmp/release.sh" sign "$unsigned" "$tmp/out.apk"
accepts "the release key" bash "$tmp/release.sh" sign "$unsigned" "$tmp/out.apk" "$version"
[ -s "$tmp/out.apk" ] || fail "no signed APK"

part="$parts/source-youtube-arm64-v8a-release-unsigned.apk"
refuses "a part with a key that is not the release key" "not signed with the release key" \
  bash "$release" sign-part "$part" "$tmp/part.apk" "$tmp/out.apk"
refuses "Loopivy itself as its part" "not the part for YouTube links" \
  bash "$tmp/release.sh" sign-part "$unsigned" "$tmp/part.apk" "$tmp/out.apk"
sdk="$(sed -n 's/^sdk\.dir=//p' local.properties)"
# Writes an empty Loopivy to $1, with the version code $2 and the version $3.
other_app() {
  echo "<manifest xmlns:android='http://schemas.android.com/apk/res/android' package='io.github.valeng.loopivy'
    android:versionCode='$2' android:versionName='$3'/>" >"$tmp/AndroidManifest.xml"
  "$(find "$sdk/build-tools" -name aapt2 | sort -V | tail -n 1)" link --manifest "$tmp/AndroidManifest.xml" \
    -I "$(find "$sdk/platforms" -name android.jar | sort -V | tail -n 1)" -o "$1"
}
code="$(sed -n 's/^loopivy\.versionCode=//p' gradle.properties)"
other_app "$tmp/other.apk" 9999 "$version"
refuses "a part that Android would not join with the app" "another version code" \
  bash "$tmp/release.sh" sign-part "$part" "$tmp/part.apk" "$tmp/other.apk"
[ ! -e "$tmp/part.apk" ] || fail "left a wrong part behind"
accepts "the part" bash "$tmp/release.sh" sign-part "$part" "$tmp/part.apk" "$tmp/out.apk"
[ -s "$tmp/part.apk" ] || fail "no signed part"

refuses "the phone app with a key that is not the release key" "not signed with the release key" \
  bash "$release" sign-phone "$phone" "$tmp/phone.apk" "$tmp/out.apk"
refuses "Loopivy itself as its phone app" "wrong application id" \
  bash "$tmp/release.sh" sign-phone "$unsigned" "$tmp/phone.apk" "$tmp/out.apk"
refuses "the phone app as Loopivy" "wrong application id" \
  bash "$tmp/release.sh" sign "$phone" "$tmp/phone.apk" "$version"
refuses "a phone app with another version code" "another version than the app" \
  bash "$tmp/release.sh" sign-phone "$phone" "$tmp/phone.apk" "$tmp/other.apk"
other_app "$tmp/other.apk" "$code" 99.0.0
refuses "a phone app of another version" "another version than the app" \
  bash "$tmp/release.sh" sign-phone "$phone" "$tmp/phone.apk" "$tmp/other.apk"
[ ! -e "$tmp/phone.apk" ] || fail "left a wrong phone app behind"
accepts "the phone app" bash "$tmp/release.sh" sign-phone "$phone" "$tmp/phone.apk" "$tmp/out.apk"
[ -s "$tmp/phone.apk" ] || fail "no signed phone app"
if grep -qF "$LOOPIVY_KEYSTORE_PASSWORD" "$tmp/log"; then echo "FAILED: printed the password" >&2; exit 1; fi

# Notes are read from the current folder.
mkdir "$tmp/repo"
cd "$tmp/repo"
printf '%s\n' '## [Unreleased]' '- later' '## [0.2.0] - 2027-02-01' '- second' '## [0.1.0] - 2027-01-15' '- first' \
  '## [0.0.9]' '- undated' >CHANGELOG.md
printf '%s\n' '# App' '## What you need' 'Premium' '## Install' 'Steps' \
  '## Does it work on your TV?' 'Tell us' '## Other' 'not for the notes' >README.md
accepts "a dated version" bash "$release" notes 0.2.0
for line in '- second' '## Does it work on your TV?' 'Tell us' Premium Steps; do
  grep -qxF -- "$line" "$tmp/log" || fail "the notes lack: $line"
done
if grep -qE 'later|first|not for the notes' "$tmp/log"; then fail "the notes hold text from another section"; fi
refuses "a version without a date" "CHANGELOG.md has no dated" bash "$release" notes 0.0.9
refuses "a version that is not X.Y.Z" "is not X.Y.Z" bash "$release" notes '0.2.0; echo hello'
sed 's/^Steps$//' README.md >steps && sed 's/^Tell us$//' README.md >question
sed 's/^# App$/There is no release yet./' README.md >banner
cp steps README.md
refuses "a README without install steps" "no install steps" bash "$release" notes 0.2.0
cp question README.md
refuses "a README that does not ask for reports" "does not ask if it works" bash "$release" notes 0.2.0
cp banner README.md
refuses "a README that says there is no release" "There is no release yet" bash "$release" notes 0.2.0

echo "Release script tests passed."
