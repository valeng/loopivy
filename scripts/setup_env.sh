#!/usr/bin/env bash
# Checks the toolchain and installs the pinned Android SDK packages.
# Usage: scripts/setup_env.sh --accept-android-sdk-licence
# Installs into ANDROID_HOME if it is set, otherwise into ~/android-sdk.
set -euo pipefail
cd "$(dirname "$0")/.."

TOOLS_ZIP="commandlinetools-linux-17093898_latest.zip"
TOOLS_SHA256="c71a5ad028f8cd0ed744b0876beb0007f93d082a7ba3e215685bb2b6420da9d3"
PACKAGES=("platforms;android-37.0" "build-tools;36.0.0" "platform-tools" "ndk;30.0.16248370")
HOSTS=(dl.google.com maven.google.com repo1.maven.org services.gradle.org plugins.gradle.org)

SDK="${ANDROID_HOME:-$HOME/android-sdk}"

java -version >/dev/null 2>&1 || { echo "Missing: a JDK, version 17 or newer." >&2; exit 1; }

for tool in make cc; do # For x264, and for its tests.
  command -v "$tool" >/dev/null || { echo "Missing: $tool. Install a C compiler and make." >&2; exit 1; }
done

blocked=0
for host in "${HOSTS[@]}"; do
  # Any HTTP answer means the host is reachable; only a refused connection counts as blocked.
  curl -sS -o /dev/null -m 20 "https://$host/" 2>/dev/null || { echo "Blocked host: $host" >&2; blocked=1; }
done
[ "$blocked" = 0 ] || { echo "Allow the hosts above in the network settings, then run this again." >&2; exit 1; }

if [ "${1:-}" != "--accept-android-sdk-licence" ]; then
  echo "The Android SDK has its own licence: https://developer.android.com/studio/terms" >&2
  echo "If you accept it, run: $0 --accept-android-sdk-licence" >&2
  exit 1
fi

if [ ! -x "$SDK/cmdline-tools/latest/bin/sdkmanager" ]; then
  tmp="$(mktemp -d)"
  trap 'rm -rf "$tmp"' EXIT
  curl -fsS -o "$tmp/$TOOLS_ZIP" "https://dl.google.com/android/repository/$TOOLS_ZIP"
  echo "$TOOLS_SHA256  $tmp/$TOOLS_ZIP" | sha256sum -c -
  unzip -q "$tmp/$TOOLS_ZIP" -d "$tmp"
  mkdir -p "$SDK/cmdline-tools"
  mv "$tmp/cmdline-tools" "$SDK/cmdline-tools/latest"
fi

# `yes` ends with SIGPIPE when sdkmanager stops reading, which pipefail would report as a failure.
(yes 2>/dev/null || true) | "$SDK/cmdline-tools/latest/bin/sdkmanager" "${PACKAGES[@]}" >/dev/null
for package in "${PACKAGES[@]}"; do
  [ -d "$SDK/${package//;//}" ] || { echo "Not installed: $package" >&2; exit 1; }
done
# Gradle reads the path from here, so no shell has to export ANDROID_HOME.
echo "sdk.dir=$SDK" > local.properties
echo "Android SDK ready in $SDK."
