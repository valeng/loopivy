#!/usr/bin/env bash
# Before every push:  scripts/ci.sh
# At a milestone:     scripts/ci.sh --full   (release, version bump, build-tool change)
set -euo pipefail
cd "$(dirname "$0")/.."

full=0
case "${1:-}" in
  "") ;;
  --full) full=1 ;;
  *) echo "Usage: scripts/ci.sh [--full]" >&2; exit 2 ;;
esac

scripts/quality_gates.sh

# Packaging over an old APK leaves its unused space in the file, so always package from scratch.
rm -rf app/build/outputs/apk

echo "== unit and screen tests, Android lint, debug APK"
./gradlew --quiet :core:test :media:testDebugUnitTest :companion:testDebugUnitTest :provider:testDebugUnitTest \
  :app:testDebugUnitTest :media:lintDebug :companion:lintDebug :provider:lintDebug :app:lintDebug :app:assembleDebug

if [ "$full" = 1 ]; then
  echo "== mutation tests on core, release build"
  ./gradlew --quiet :core:pitest :app:lintRelease :app:assembleRelease

  echo "== signing and release notes, with throwaway keys"
  scripts/test_release.sh

  echo "== upgrade from the last released library format"
  # A released version has a dated heading in the changelog, such as "## [0.1.0] - 2027-01-15".
  if grep -qE '^## \[[0-9]+\.[0-9]+\.[0-9]+\]' CHANGELOG.md; then
    ./gradlew --quiet :core:test --tests '*UpgradeFromLastReleaseTest' --rerun
  else
    echo "Not applicable: nothing has been released yet."
  fi
fi

if [ "$full" = 1 ]; then echo "CI passed (full)."; else echo "CI passed."; fi
