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

# The tests of shared folders use a real file server.
command -v smbd >/dev/null || { echo "Missing: Samba. Install it with: apt-get install samba" >&2; exit 1; }
# The test of the phone page's cipher runs its script.
command -v node >/dev/null || { echo "Missing: Node.js. See https://nodejs.org/en/download" >&2; exit 1; }

scripts/quality_gates.sh

# Packaging over an old APK leaves its unused space in the file, so always package from scratch.
rm -rf app/build/outputs/apk phone/build/outputs/apk source-youtube/build/outputs/apk

echo "== unit and screen tests, Android lint, debug APKs"
./gradlew --quiet :core:test :phonelink:test :shares:test :media:testDebugUnitTest :companion:testDebugUnitTest :provider:testDebugUnitTest \
  :app:testDebugUnitTest :media:lintDebug :companion:lintDebug :provider:lintDebug :app:lintDebug :source-youtube:lintDebug \
  :app:assembleDebug :source-youtube:assembleDebug
# On its own, because the screen tests of both apps together do not fit into 8 GB.
./gradlew --quiet :phone:testDebugUnitTest :phone:lintDebug :phone:assembleDebug

if [ "$full" = 1 ]; then
  echo "== mutation tests on core, release build"
  ./gradlew --quiet :core:pitest :app:lintRelease :app:assembleRelease :source-youtube:assembleRelease
  ./gradlew --quiet :phone:lintRelease :phone:assembleRelease

  echo "== signing and release notes, with throwaway keys"
  scripts/test_release.sh

  echo "== upgrade from the last released library format"
  ./gradlew --quiet :core:test --tests '*UpgradeFromLastReleaseTest' --rerun
fi

if [ "$full" = 1 ]; then echo "CI passed (full)."; else echo "CI passed."; fi
