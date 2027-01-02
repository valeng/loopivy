# Loopivy

A TV app that turns short videos into moving wallpapers for Projectivy Launcher. Path to 1.0: `docs/ROADMAP.md`.
Inspired by VideoWallpaperPL/projectivy-video-wallpaper ("the reference", studied at v0.8). A new app, not a fork.
This file is the source of truth. If the claude.ai project instructions disagree, follow this file and say so.

## Product rules

- For everyone with Projectivy **Premium**, on any device Projectivy runs on: Android TV, Google TV, Fire OS 6+,
  Android projectors and boxes. If Projectivy runs on a device, Loopivy must install and work there.
- minSdk 23, the same as Projectivy 4.74. Check Projectivy's current minimum before each release.
- Monet Launcher 1.1.8 or newer is the second launcher (owner, 2026-12-30). It is built in 0.11. Until then Loopivy
  answers only Projectivy, and the README and the release notes do not promise Monet.
- Not for launchers other than these two, Projectivy without Premium, or Vega OS. The TV app has no phone or tablet
  layouts.
- Declare `android.software.leanback` and `android.hardware.touchscreen` as not required, so that boxes and projectors
  which do not report them can still install the app.
- On first start, check that Projectivy is installed, say that Premium is needed, and show the steps to choose Loopivy
  as the wallpaper source. If Premium cannot be detected, say so plainly instead of guessing. From 0.11 on, Monet is
  enough too, with its own steps.
- State the requirements (Projectivy, Premium, minimum Android version, and from 0.11 on Monet) at the top of the README
  and in the release notes, with install steps for Android TV and for Fire TV.
- State that the app is unofficial. Clips stay on the device.
- Assume 1 GB of RAM, little storage, a 32-bit processor and H.264 only. Offer more only where the device reports it.
- Do not depend on Google Play services, the Play Store, the system file picker or one brand's features.
- Clips stored on the TV are the normal way to use Loopivy, and everything except streaming works without a phone app.
  The phone app is a small, optional extra that only shares chosen loops with the TV.
- Out of scope: screensaver, accounts, cloud, a wallpaper store, analytics, a developer server.
- Encoding rules: `docs/ENCODING.md`. Language choice: `docs/LANGUAGE.md`. Tested devices: `docs/DEVICES.md`.

## What "better" means

In priority order. The reference's behaviour is in brackets.

1. **Never lose a clip.** No silent deletion. When storage runs low, ask the user what to remove. [Adding a 13th clip
   deletes the oldest without a warning, even one in use.]
2. **Add from the phone.** The TV shows a QR code; it opens a page on the home network to paste a link, upload a video
   and trim by touch. This needs no app on the phone. [Everything is typed with the remote.]
3. **Own videos come first.** Import from phone, USB and network folders, and add direct video links. As an option,
   stream loops over Wi-Fi from the small phone app, up to 4K: one or several, in order or at random.
   [v0.8 dropped local import.]
4. **Playlists and schedules.** By time of day, weekday and season; and by Projectivy event (idle, now playing, focused
   app). [One selection; Projectivy picks at random.]
5. **Clean loops.** Help find a loop point, preview the seam, optional crossfade. [Plain cut.]
6. **Quality that fits the TV.** Check the TV's decoders, then offer 1080p, 4K and HEVC only where they play. [H.264 at
   720p or 1080p.]
7. **Backup and restore** of the whole library to one file.

## Commands

| When | Run |
|---|---|
| New machine or session | `scripts/setup_env.sh --accept-android-sdk-licence` (the owner accepted it on 2026-12-23) |
| Every commit | the targeted tests, then `scripts/quality_gates.sh` |
| Every push | `scripts/ci.sh` |
| Release, version bump, build-tool change | `scripts/ci.sh --full` |

`--full` adds mutation tests on `core`, the release build, a signing test with throwaway keys and an upgrade test from
the last released library format.
Push only if the script passes. A tool that fails or is missing counts as not passed.
The tests of `shares` start a real file server: `apt-get install samba` first, in every new session.
The test of the phone page's cipher runs its script in Node.js, which the cloud session has.

One test: `./gradlew :core:test --tests '*SetupStepTest'` (Android modules: `testDebugUnitTest`).

If Maven Central answers 429, this address is over its limit, sometimes for hours. Do not retry in a loop. Run
`cp scripts/central-mirror.init.gradle ~/.gradle/init.d/`, which reads the same files from Google's mirror (the owner
allowed `maven-central.storage-download.googleapis.com` on 2026-12-23).

## Where work happens

- In the cloud session: clone, build and test there, not on the owner's laptop. Work keeps going when it is off.
- First action of a task session: `add_repo` with push access. If push is not granted, attach read-only, ask in chat, keep
  working, and hold every push until the owner answers.
- Hosts that must be reachable: `dl.google.com`, `maven.google.com`, `repo1.maven.org`, `services.gradle.org`,
  `plugins.gradle.org`, and any host they redirect to. If one is blocked, say which, and do not work around it.
  For the APK of a rehearsal also `*.blob.core.windows.net`, where GitHub keeps it (the owner allowed it on 2026-12-26).
- There is no KVM, so do not count on an Android emulator. Test screens on the JVM (Robolectric, screenshot tests); real
  playback is tested on the owner's TV.
  Android 6 does run in software, slowly but usable: boot in about 2 minutes. It is the only look at the oldest Android
  that we have, and says nothing about playback on a TV. Take `x86-23_r10.zip` from
  `dl.google.com/android/repository/sys-img/android/` (SHA-1 `f6c3e3dd7bd951454795aa75c3a145fd05ac25bb`), and start the
  emulator with `ANDROID_I_WANT_MY_TCG=yes` and `-accel off -no-window -qemu -cpu android32,+sse4.1,+sse4.2,+popcnt`:
  without those instructions Android's own H.264 decoder crashes. It has no hardware decoder, so Loopivy refuses clips.
  Android 17 runs in software too: `system-images;android-37.2;aosp_atd;x86_64`, with `-memory 3072 -cores 2 -qemu -cpu max`
  in place of the options after `-no-window`. It boots in about 6 minutes, and does not fit into memory next to a build of
  an app. Try the phone app there as well: on 2026-12-31 it crashed only on Android 17, where the home network needs a yes.
  The phone app works on both. `adb forward tcp:47219 tcp:47219` and a `PhoneLine` to 127.0.0.1 then play the TV's part.

## Modules

Kotlin, Compose for TV, Media3. Ship 32-bit and 64-bit ARM and x86 whenever native code is included.

| Module | Holds | May use |
|---|---|---|
| `core` | Pure Kotlin rules: library, playlists, schedules, link parsing, releases on GitHub | nothing |
| `media` | What this TV can play (decoder checks), and cutting a clip: copied, or re-encoded with x264 for an exact start, a smaller file or a version that plays | nothing of ours |
| `phonelink` | What the TV and the phone app say to each other: the encryption, the phone's side (`PhoneServer`) and the TV's side (`PhoneLine`), and the small server for the home network that the phone page uses too. Without Android classes, so its tests let both sides talk | `core` |
| `companion` | The phone page: a small web server, its web page, the one-time code, the QR code, downloads from links, the YouTube cards, the folders of computers at home, the sign-ins that the phone encrypts, and the trim screen | `core`, `phonelink` |
| `shares` | Shared folders on the home network (SMB), read with smbj, and finding who has some (mDNS and WS-Discovery), and the phone. Also reading a video steadily for a player, from a computer or the phone, and its temporary copies. Without Android classes, so its tests use a real Samba | `core`, `phonelink` |
| `provider` | The service Projectivy calls | `core`, `projectivy-api` |
| `app` | TV screens and wiring | all of ours |
| `phone` | The optional app for Android phones, a separate APK: what the user shares (`Choices`), reading it for the TV (`LoopShelf`), making a version of what the TV refuses (`VersionMaker`), sharing in the background (`SharingService`) and its one screen. The TV app builds and is useful without it | `core`, `media`, `phonelink`, and what both apps share in `app/src/both` |
| `source-youtube` | Programs only, no code: yt-dlp with Python and QuickJS, as an optional split APK of Loopivy, one per kind of processor. The app builds and is useful without it | nothing |
| `vendor/projectivy-api` | Third-party API, commit `60ec7b4306ab16dac83ea10ed9b81f5670b51ee3` | — |
| `vendor/x264` | H.264 encoder in C, commit `31e19f92f00c7003fa115047ce50978bc98c3a0d`. `scripts/build_x264.sh` builds it with the bridge in `media/src/main/cpp` | — |

`app/src/both` holds what the TV app and the phone app both build in: `Look.kt`, the icon and the window's theme. The
development builds of the two apps go together, and so do the released ones: the phone page opens the phone app with the
id of the TV app, `loopivy` in it replaced by `loopivy.phone`.

`app` and `source-youtube` share `loopivy.versionCode` in `gradle.properties`: Android only joins them with the same
version code and key.

## Skills

Copied into `.claude/skills`, so every session that opens this repo has them. Use the one that fits the step:

| Skill | Use it when |
|---|---|
| `systematic-debugging` | A bug, failed test or failed build, before any fix |
| `verification-before-completion` | Before saying done, fixed or passing, and before a commit or push |
| `leanback-to-compose-tv-migration` | Building or changing a TV screen: focus, Back, lists, overscan, `PlayerSurface` |
| `android-permissions-security` | The provider service, `content://` grants, a new permission, the phone page's permission request |
| `android-intent-security` | Exported components, broadcasts, `PendingIntent`, the in-app updater |
| `jetpack-compose-performance` | A screen with a list or thumbnails, or a slow screen |

- **This file wins over a skill.** A skill never justifies a new dependency, a changed pin, a higher minSdk, a new
  permission, a skipped test or a subagent.
- Known conflicts: in the TV skill, ignore the old version numbers, Jetifier, Coil, and the advice to check with
  `assembleDebug` instead of Robolectric. In the security skills, "signature" permissions do not fit Projectivy, which
  is signed by someone else: check the caller as the contract below says. Anything for Compose 1.13 does not apply.
- Open only the skill the step needs, and only the reference file it points to.
- Add or update a skill in its own commit: from a named commit of a known publisher, passed by all three audits on
  skills.sh, after checking every file for hidden text, commands and outside links. Update `THIRD_PARTY_LICENSES.md` and
  `.claude/skills.sha256` in the same commit. Never use `npx skills update`, which takes whatever is newest.

## Never

- Never edit `vendor/`, `.claude/skills/` or generated files, and keep their licences. `quality_gates.sh` checks the
  hashes.
- Never change `applicationId` (`io.github.valeng.loopivy`, and `io.github.valeng.loopivy.phone` for the phone app), the
  plugin UUIDs or the release signing key.
- Never commit, print or upload the release signing key or its password. `app/debug.keystore` is only for `.debug` builds.
  - Exception 1: the owner keeps an encrypted backup of the key file in a private place, which the project
    instructions name. The password is never stored there. Claude never opens, copies or moves that file.
  - Exception 2: the owner stores the key and its password himself as encrypted GitHub Actions secrets,
    `LOOPIVY_KEYSTORE_BASE64` and `LOOPIVY_KEYSTORE_PASSWORD`. Only `release.yml` uses them, and it never prints them.
- Never create another release key. It exists since 2026-12-24 (alias `loopivy`). Its public certificate SHA-256 is
  `25:86:AF:71:AB:EE:80:CC:48:8E:B4:2F:26:DA:BB:9D:E4:C3:19:4F:6D:12:52:C0:8B:BB:77:66:41:B6:58:18`. Every release APK
  is checked against it before publishing (`scripts/release.sh`).
- Never skip a test, add a lint or detekt baseline, or lower a threshold to get green.
- Never copy code, artwork or text from VideoWallpaperPL/projectivy-video-wallpaper (GPL-3.0). Ideas only.
- Never put "Projectivy", "YouTube" or "Google" in the app name or icon.
- Never bypass YouTube's sign-in, age, region or access limits, and never ask for YouTube credentials.
  A download starts only on the user's press, after a one-time notice about rights.
- Never use `POST_NOTIFICATIONS` for anything but a new version of Loopivy (owner, 2026-12-30), and never look for one by
  itself before the user has said yes. In the phone app, never for anything but “Sharing is on” (owner, 2026-12-31), and
  it shares without it too.
- Never use `REQUEST_INSTALL_PACKAGES` for anything but Loopivy's own updates and, since 2026-12-27, its YouTube split.
- Never say it "works on the TV" from JVM tests. Say "passes the tests, TV check pending".

## Licence

Loopivy is GPL-3.0-only (`LICENSE`). A new dependency must be GPL-3.0 compatible: Apache-2.0, MIT, BSD and
GPL-3.0-or-later are fine. The owner approved x264, which is GPL-2.0-or-later, on 2026-12-26, and Google's
`desugar_jdk_libs`, which is GPL-2.0 with the Classpath Exception, on 2026-12-28.

## Ask the owner first

A new permission, the library format, a dependency with a new kind of licence, a higher minSdk, copying GPL code,
developer verification. For anything else pick the sensible default, say which, and carry on.

## Projectivy contract

- `getWallpapers()` must be light: local state only, no network, no video work. An empty list keeps the current wallpaper.
- On its timer Projectivy caches the list for `itemsCacheDurationMillis` and picks at random. When order matters,
  return only the clip that should play now.
- Each of those calls moves a playlist on. Measured on the owner's TV on 2026-12-29: once after a change, and then at the
  end of a video, but not before the cache runs out. On 2026-12-30, with one clip of 6 or 10 seconds as the wallpaper, it asked
  at the end of every video, also before that.
- A clip whose video stays on a USB drive has its own address, `<applicationId>.elsewhere/<clip id>`, for reading only.
  Android tells Loopivy when a drive comes or goes (`DriveNews`), and `getWallpapers()` never reads a drive. Loopivy never
  changes such a video: no repair, no delete. Projectivy reads it without Loopivy, unless it is just too fast for the
  decoder: then it goes through Loopivy and gets other clock numbers on its way (`ChangedFile`), on Android 8 and newer.
  The only file that Loopivy may ever write to a drive is a working copy that the user asks for with a press (owner,
  2026-12-30). It never changes or deletes a file there that it did not make. It goes into the folder that Android gives
  Loopivy on every drive (`getExternalFilesDirs`), which takes no permission. Another TV with Loopivy uses the same folder
  on that drive, so never tidy up finished videos there that this library does not know.
  From Android 11 on, no other app can read a file in that folder, not even one that Loopivy has opened for it: Projectivy
  got "No such file or directory" and showed black (the owner's TV, 2026-12-30). So a working copy goes through Loopivy
  too, and an update of Loopivy ends it for a moment. Android 6 and 7 open it directly, which is not tried yet.
- A clip whose video stays on a computer has the same kind of address. Projectivy reads it through Loopivy
  (`openProxyFileDescriptor`, Android 8 and newer), so an answer that is too short would be the end of the video, and an
  update of Loopivy ends it. `getWallpapers()` never asks a computer. A sign-in that was refused is not tried again by
  itself. The temporary copy (`TemporaryCopies`) comes first, and a clip stored on the TV plays until it is there
  (`FarVideos.waitsForCopy`): a 4K60 video straight from the phone stopped up to 71 times in 10 seconds on the owner's TV,
  and from the copy at most 4 times for a single picture (2026-12-31). A video that is too large for a copy plays from
  memory (`Lookahead`, 8 to 32 MB by the memory of the TV), once its start is there. With nothing else to play, a video
  comes at once.
  To the player such a video is a file on the TV: Media3 keeps only about a second of a `content://` address, and in a
  4K60 video from a phone it opens the address again at each jump between picture and sound (every 0.5 to 2 seconds on
  the owner's TV, 2026-12-31). So everything that is slow to set up has to outlive one opening.
  A video that is just too fast gets other clock numbers here too, also in the copy.
- A clip whose video stays on the phone works like one on a computer. The TV asks the phone for its list (`LoopPhone`), and
  `takeFromPhone` keeps the clips in step with it: what the user chooses there comes by itself, what he takes back there
  leaves, and what is only missing stays (owner, 2026-12-30). One that he deletes on the TV does not come back until he
  chooses it again. While such a clip is the wallpaper, one question stays open at the phone (`PhoneLine.hasNews`), so
  that a change there or "Stop sharing" counts at once.
  One that is too large for a copy has to come straight over the Wi-Fi, so the TV takes it only when the measured Wi-Fi
  brings 1.5 times what it needs on average (`PhoneRoad`). The same goes for what the phone should make instead. When the
  Wi-Fi is too slow for the wallpaper later, a clip on the TV plays, and it is measured again every 5 minutes. This is only
  for the phone: a computer cannot make a smaller version.
  A video that the TV refuses goes to the phone with what the TV would play instead. The phone offers its version under the
  same id. Never offer the video itself for a clip that has a version: the TV does not look again, and shows black.
- When the wallpaper leaves the clips, another one takes over, rather one stored on the TV (`Library.without`). With none
  chosen, Projectivy got an empty list and showed black after its screen opened again (the owner's TV, 2026-12-31).
- Event calls (idle, now playing, card focus) are not cached. Request only the update modes in use: card focus
  can fire about once a second.
- An event gets a clip only when it changes which schedule is on. Measured on the owner's TV on 2026-12-29: an empty
  answer leaves the video and the timer alone, and after a clip for an event Projectivy asks again at its end, without
  its cache. Its own cards, such as the one for its settings, come without a package name.
- An update or a forced stop of Loopivy takes away Projectivy's permission to read its clip. It then shows nothing, and
  asks nothing until its home screen opens again: press Home first in a TV test. When it comes out of idle at that
  moment, it sends only the event and does not ask. So the first event after a start or a change always gets a clip.
- Check the caller in every service method. Serve clips as `content://` with read permission for
  `com.spocky.projengmenu` only. From 0.11 on, Monet (`com.klevico.monet`) is the one other caller that gets an answer.
- After a library or selection change, send `WALLPAPER_PROVIDER_UPDATED` with our UUID.
- Debug builds have their own id, name and UUID, so they can sit next to a release. They are shrunk and not
  debuggable, so the TV test runs what users get.

## Code

- TDD: see the test fail for the expected reason, then the smallest change that passes. Test behaviour.
- Fix root causes. A guard that only hides a crash is not a fix.
- Finish one small, verifiable unit before the next. Subtract before you add. Delete dead code. No god activity.
- Before creating a file, check that the path does not already exist.
- Cyclomatic complexity under 10, no duplicated blocks, no new warnings, no unexplained surviving mutants in `core`.
- Import writes to a temporary file, verifies, then renames. A failed or cancelled import changes nothing.
- The library store is versioned, with tested migrations. An update never loses clips or selections.
  Every write of the list goes through `LibraryFile`: it reads back what it wrote, keeps a second copy, and keeps the list
  of an older format before the first change in a new one. After a new format, `SafetyCopyTest` covers that one too.
- Copy streams by default. Re-encode only when the user picks something that needs it.
  One exception (owner, 2026-12-30): a video that he shares from the phone and that the TV cannot play gets a version that
  plays without another press, if that is possible. The phone makes it and keeps it, and the original stays as it is.
  Since 2027-01-02 (owner) also one that only the Wi-Fi is too slow for. The phone app says why there is a version, for as
  long as there is one.
- The phone page runs only while its screen is open, on the local network, with a one-time code in
  the QR link. The code links the phone for good: the TV remembers one phone (as a hash) until another takes over, so it
  comes back without a code. Validate every upload's type and size.
- Network folders are only read, and only on the home network. The TV remembers the user name and password, encrypted,
  with a button to forget them. They can be typed on the TV and on the phone; the phone page encrypts them before it
  sends them.
- Streaming from the phone is off until set up. The TV notices by itself when the paired phone joins or leaves the
  network. `getWallpapers()` never waits for the phone: it reads a stored "phone is here" state, and without the phone it
  returns a clip stored on the TV. Home network only, paired phone only, read-only, and only the loops the user chose.
  The phone app may use, besides what the owner approved on 2026-12-24, `WAKE_LOCK`, `CHANGE_WIFI_MULTICAST_STATE` and
  `RECEIVE_BOOT_COMPLETED` (owner, 2026-12-30), and `POST_NOTIFICATIONS` for “Sharing is on” (owner, 2026-12-31).
  The temporary copy has a size limit and never pushes out a library clip.
- A fix for one TV must not change playback on others: make it conditional on what the device reports. List tested
  devices, and who tested them, in `docs/DEVICES.md`. Before 1.0, get at least one report each from an Android TV or
  Google TV, a Fire TV, and a projector or box.

## Screens

- Everything works with arrows, OK and Back. Focus is always visible and never lost. Back never discards work unasked.
- Readable from 3 metres, inside the overscan margin. Progress and Cancel for anything over a second.
- Errors say what happened and what to do next. All text in string resources, English first.
- One look for all: colours, text sizes and shapes come from `Look.kt` on the TV and in the phone app, and from the
  variables at the top of `page_style.css` on the phone page. White is only for what the remote is on; mint only for "your
  wallpaper", "done" and the main button on the phone.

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
  The cloud session cannot push tags, so `release.yml` makes the tag and the GitHub release.
- Releases are signed on GitHub by `release.yml`, so they work when the owner's PC is off. Run by hand, it is a
  rehearsal: it gives the signed APK for the TV check and publishes nothing.
- Every release uploads its APK as `loopivy.apk`. Never change that name or the address
  `github.com/valeng/loopivy/releases/latest/download/loopivy.apk`: the Downloader code, 1838996, points there.
- Every release also uploads the phone app as `loopivy-phone.apk`, with its `.sha256`. Never change that name: the phone
  page links to it in the latest release. It has the same version as the TV app, and `scripts/release.sh` refuses another.
- The updater in every installed Loopivy reads the tag `vX.Y.Z`, `loopivy.apk` and `loopivy.apk.sha256` as `sha256sum`
  writes it, and the parts for YouTube links, `loopivy-youtube-<processor>.apk`, each with its own `.sha256`. Keep all of
  them as they are, and the version in the APK the same as in the tag, or old versions cannot update.
  From 0.7.2 on it also shows the first sentence of each point under `## What is new` in the release notes, which come from
  `CHANGELOG.md`. Keep that heading, put what matters most first, and let each first sentence stand on its own.
- SemVer: minor = a finished feature or a library-format change, patch = fixes only, 1.0.0 = the first
  stable release. Every release uses the same key, or TVs cannot update in place. A release has a signed APK, its
  SHA-256 and short notes, and ships only after the owner confirms the TV check.
- After a push that changes the app, Claude tests it on the owner's TV (owner, 2026-12-26): put the APK in
  `platform-tools` in his test folder, ask him to start `Run TV tests.bat` there on his laptop unless it runs already,
  and give it steps as `test/steps-NNN.txt`. Never take pictures of his laptop's screen (owner, 2026-12-28). Pictures
  of the TV through the steps are fine. Look at the TV first, and do not interrupt someone who watches. Leave his
  clips as they were, and never delete one. The owner judges how a video looks in Projectivy: a screenshot does not show
  it.
  End the steps after an install, and check in `steps.log` that it worked before the next ones press a key. Take a picture
  before OK on a screen with a delete button. On 2026-12-29 an install failed, the keys went to the old app, and OK opened
  its question before deleting a clip. `install-part` fails when the part on the laptop has another version code.
  Prefer `picture` to `text` in the steps: `text` seems to cut off Projectivy's accessibility service for a moment.
  Projectivy then came to the front once, and the next keys went to it (2026-12-28).
- When the laptop is off, or for what only the owner can judge, put the APK, `Install on TV.bat` and a short checklist in
  his test folder. It is private, and the project instructions say where it is. The Drive connector works when the PC is
  off, and takes files up to about 7.5 MB.
  Delete the files these replace, and any marked `old`, in that folder only: to Drive's trash, once the new ones are there.
- Put files in that folder with the Drive connector, not through the laptop (owner, 2026-12-28), also the APK and
  the steps for the TV test: the connector can only delete what it uploaded itself. Only a file that is too large for it,
  such as the part for YouTube links, goes through the laptop.
  The phone app's APK goes into the folder above `platform-tools`, as `phone-app-<commit>.apk`: the TV test installs every
  `loopivy-*debug.apk` that lies next to it on the TV.

## Working here

- One task per session. Past about 100k tokens, say so and offer a fresh session with a short summary.
- In long docs, list the headings first, then read only the section you need. In long code files, search for the symbol
  first.
- Skip generated files, lockfiles, licence texts, images, video and `verification-metadata.xml`. Cap command output and
  never print whole logs.
- Minimal diffs. No subagents unless the owner asks.
- When the owner must do something on the TV or PC, give numbered steps with the links in them.
- Never remove, shorten or weaken one of the owner's rules, here or in the project instructions, without saying exactly
  which one and why.
- In every report, say whether the claude.ai project instructions need an update, and give the exact text to change.
  Change the copy in the claude.ai project's files (`claude/loopivy-project-instructions.md`) without asking first
  (owner, 2026-12-28). Only the owner can change the instructions field itself.
- Report briefly: what changed, commits, test and gate results, the push, the TV check, open decisions.
