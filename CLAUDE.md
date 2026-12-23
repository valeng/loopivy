# Loopivy

A TV app that turns short videos into moving wallpapers for Projectivy Launcher. Path to 1.0: `docs/ROADMAP.md`.
This file is the source of truth. If the claude.ai project instructions disagree, follow this file and say so.

## Product rules

- For everyone with Projectivy **Premium**, on any device Projectivy runs on: Android TV, Google TV, Fire OS 6+,
  Android projectors and boxes. minSdk 23. Not for other launchers, phones, tablets or Vega OS.
- Assume 1 GB of RAM, little storage, a 32-bit processor and H.264 only. Offer more only where the device reports it.
- Do not depend on Google Play services, the Play Store, the system file picker or one brand's features.
- Priorities, in order: 1 never lose a clip · 2 add from the phone · 3 own videos first · 4 playlists and schedules ·
  5 clean loops · 6 quality that fits the TV · 7 backup and restore.
- Out of scope: screensaver, phone app, accounts, cloud, a wallpaper store, analytics, a developer server.
- Encoding rules: `docs/ENCODING.md`. Language choice: `docs/LANGUAGE.md`. Tested devices: `docs/DEVICES.md`.

## Commands

| When | Run |
|---|---|
| New machine or session | `scripts/setup_env.sh --accept-android-sdk-licence` (the owner accepted it on 2026-12-23) |
| Every commit | the targeted tests, then `scripts/quality_gates.sh` |
| Every push | `scripts/ci.sh` |
| Release, version bump, build-tool change | `scripts/ci.sh --full` |

One test: `./gradlew :core:test --tests '*SetupStepTest'` (Android modules: `testDebugUnitTest`).

If Maven Central answers 429, this address is over its limit, sometimes for hours. Do not retry in a loop. Run
`cp scripts/central-mirror.init.gradle ~/.gradle/init.d/`, which reads the same files from Google's mirror (the owner
allowed `maven-central.storage-download.googleapis.com` on 2026-12-23).

## Modules

| Module | Holds | May use |
|---|---|---|
| `core` | Pure Kotlin rules: library, playlists, schedules, link parsing | nothing |
| `provider` | The service Projectivy calls | `core`, `projectivy-api` |
| `app` | TV screens and wiring | all of ours |
| `vendor/projectivy-api` | Third-party API, commit `60ec7b4306ab16dac83ea10ed9b81f5670b51ee3` | — |

Create these when their first code lands, not before: `media` (import, trim, decoder checks), `companion` (the phone
page), `source-youtube` (optional; the app must build and be useful without it).

## Never

- Never edit `vendor/` or generated files. `quality_gates.sh` checks the hashes.
- Never change `applicationId` (`io.github.valeng.loopivy`), the plugin UUIDs or the release signing key.
- Never commit, print or upload the release signing key or its password. `app/debug.keystore` is only for `.debug` builds.
- Never skip a test, add a lint or detekt baseline, or lower a threshold to get green.
- Never copy code, artwork or text from VideoWallpaperPL/projectivy-video-wallpaper (GPL-3.0). Ideas only.
- Never put "Projectivy", "YouTube" or "Google" in the app name or icon.
- Never bypass YouTube's sign-in, age, region or access limits, and never ask for YouTube credentials.
- Never say it "works on the TV" from JVM tests. Say "passes the tests, TV check pending".

## Licence

Loopivy is GPL-3.0-only (`LICENSE`). A new dependency must be GPL-3.0 compatible: Apache-2.0, MIT, BSD and
GPL-3.0-or-later are fine.

## Ask the owner first

A new permission, the library format, a dependency with a new kind of licence, a higher minSdk, copying GPL code,
developer verification. For anything else pick the sensible default, say which, and carry on.

## Projectivy contract

- `getWallpapers()` reads local state only. An empty list keeps the current wallpaper.
- On its timer Projectivy caches the list for `itemsCacheDurationMillis` and picks at random. When order matters,
  return only the clip that should play now.
- Request only the update modes in use. Card focus can fire about once a second.
- Check the caller in every service method. Serve clips as `content://` with read permission for
  `com.spocky.projengmenu` only.
- After a library or selection change, send `WALLPAPER_PROVIDER_UPDATED` with our UUID.
- Debug builds have their own id, name and UUID, so they can sit next to a release. They are shrunk and not
  debuggable, so the TV test runs what users get.

## Code

- TDD: see the test fail for the expected reason, then the smallest change that passes. Test behaviour.
- Fix root causes. One small, verifiable unit at a time. Subtract before you add. No god activity.
- Cyclomatic complexity under 10, no duplicated blocks, no new warnings, no unexplained surviving mutants in `core`.
- Import writes to a temporary file, verifies, then renames. A failed or cancelled import changes nothing.
- The library store is versioned, with tested migrations. An update never loses clips or selections.
- Copy streams by default. Re-encode only when the user picks something that needs it.
- The phone page runs only while its screen is open, on the local network, with a one-time code. Validate each upload.
- A fix for one TV must not change playback on others: make it conditional on what the device reports.

## Screens

- Everything works with arrows, OK and Back. Focus is always visible and never lost. Back never discards work unasked.
- Readable from 3 metres, inside the overscan margin. Progress and Cancel for anything over a second.
- Errors say what happened and what to do next. All text in string resources, English first.

## Dependencies

- Compose stays on 1.12.x (BOM 2026.09.00): 1.13 needs API 24, and minSdk is 23.
- Pin every version in `gradle/libs.versions.toml`. Change pins only in their own commit, together with
  `gradle/verification-metadata.xml` (`./gradlew --write-verification-metadata sha256 <the CI tasks>`).
- Record each new dependency's licence in `THIRD_PARTY_LICENSES.md` in the same commit.
- SHA-256 for anything else downloaded at build time.

## Commits and releases

- Small, ordered commits straight to `main`. Types: `feat fix perf refactor test docs build ci`. Say why, what
  changed and how it was proved. A `feat` or `fix` adds its `CHANGELOG.md` line in the same commit.
- GitHub is for commits, not CI. Workflows run by hand, except `release.yml` on a pushed `release: X.Y.Z` commit.
- SemVer: minor = a finished feature or a library-format change, patch = fixes. A release has a signed APK, its
  SHA-256 and short notes, and ships only after the owner confirms the TV check.
- After a push that changes the app, put the APK, `Install on TV.bat` and a short checklist in the owner's Google
  Drive, `Claude/Loopivy`. The Drive connector works when the PC is off, and takes files up to about 7.5 MB.

## Working here

- One task per session. Past about 100k tokens, say so and offer a fresh session with a short summary.
- Skip generated files, lockfiles, licence texts and `verification-metadata.xml`. Cap command output.
- In every report, say whether the claude.ai project instructions need an update, and give the exact text to change.
- Report briefly: what changed, commits, test and gate results, the push, the TV check, open decisions.
