# Roadmap to 1.0.0

Each version ends in something to try on the TV. Order follows the priorities in `CLAUDE.md`. A step is done
when its tests pass **and** the TV check is confirmed.

## Decisions waiting for the owner

| Decision | Needed before | Recommendation |
|---|---|---|
| Android developer verification (on hold since 2026-12-24, and skipped for 0.8 on 2027-01-02) | 1.0 | Full account, $25. See below |

## 0.0 Skeleton (now)

- [x] Build, module layout, pinned dependencies, quality gates and CI scripts
- [x] Projectivy plugin service that refuses other callers
- [x] First-start setup screen
- [ ] TV check: installs, setup screen works with the remote, Projectivy lists Loopivy
- [ ] Compose 1.13 and newer needs Android 7. Stay on 1.12 while Projectivy supports Android 6, and look again at 0.12

## 0.1 A clip plays

- [x] Library: versioned store, safe import (temporary file, verify, rename), nothing deleted by itself
- [x] Check the TV's decoders at import and say plainly when a clip cannot play. The phone page runs it and both
      screens show the message. On the owner's Google TV, an HDR10 clip was refused with the reason (2026-12-24)
- [x] Phone page: QR code with a one-time code, upload a video, progress and cancel. Seen on the owner's Google TV
      (2026-12-24), except Cancel: uploads were too fast to stop, so the owner skipped it. Only the tests cover it
- [x] Library screen: see clips, choose one, delete with a question. Seen on the owner's Google TV (2026-12-24)
- [x] Serve the chosen clip to Projectivy and announce changes. Seen on the owner's Google TV with Projectivy 4.74
      (2026-12-24)
- [x] Release signing key, made by the owner and stored in GitHub's encrypted secrets (2026-12-24)
- [x] `release.yml`: its script is tested with throwaway keys, and a rehearsal on GitHub signed with the real key
      (2026-12-25)
- [x] First library-format sample and the upgrade test (`UpgradeFromLastReleaseTest`)
- [x] Install steps in the README for Android TV, Fire TV and boxes without an app store. Not yet tried on a device
- [x] The `release: 0.1.0` commit: date the changelog section, and take "There is no release yet" out of the README
- [x] Install with a number in the Downloader app by AFTVnews. The number belongs to one address, so it stays the same
      only if the address does: every release uploads its APK as `loopivy.apk`, for
      `github.com/valeng/loopivy/releases/latest/download/loopivy.apk`. The owner made the number, 1838996, and
      updated 0.1.0 to 0.1.1 with it on his Google TV (2026-12-25)

## 0.2 Updates and links

- [x] **Update inside the app**: checks GitHub Releases when the user presses the button; downloads, checks the
      SHA-256 and the signing certificate, then opens Android's own install prompt. Never silent. The library
      stays as it was. Checked by the owner on the TV (2026-12-26): the debug app installed the newest release over the
      released Loopivy, and a rehearsal APK from before the version bump replaced itself with 0.2.0
- [x] Direct video links, pasted on the phone page. The TV downloads by itself; https only; a website has to say how
      big the file is. Checked by the owner on the TV, with Cancel on both screens (2026-12-24)
- [x] Trim by touch on the phone page, snapping to keyframes so nothing is re-encoded. It works on every clip on the
      TV, however it got there, and saves the part as a new clip. Checked by the owner on the TV (2026-12-24)
- [x] A more professional and modern look, still simple, for the TV screens and the phone page together. Built as the
      owner chose it from pictures (2026-12-24): version A, where the clip under the remote fills the screen. One set of
      colours for both, in `Look.kt` and `page_style.css`; a test compares them. No new dependency. Checked by the
      owner on the TV, with the icon, the banner and the wider question before deleting (2026-12-25)

## 0.3 Smaller and better video

- [x] Choose the best codec per TV from the table in [ENCODING.md](ENCODING.md). The rule is built (2026-12-27), and the
      phone page shows it. A file or a direct link has only one version, so the rule first has something to choose from
      with the links of 0.4. Checked on the owner's TV (`6a79bea`, 2026-12-27): the page says HEVC, VP9 and H.264, and
      VP9 in 4K at 60 looks good as the wallpaper
- [x] HDR clips. Accepted when the hardware decoder and the screen (`Display.getHdrCapabilities()`) both report that
      kind of HDR, and refused by name everywhere else. Checked on the owner's TV (`7e23019`, 2026-12-27): an HLG clip
      added from the phone plays as real HDR, and a Dolby Vision one is refused by name. HDR10 reached the screen
      through Overflight. How HDR looks was judged by the owner, with the same HLG video in Overflight
- [x] Dolby Vision clips of profile 8, which phones film in, on a TV without it: they play as the HLG or HDR10 video in
      them (owner, 2026-12-27). Checked on the owner's TV (`c691342`, 2026-12-27): a profile 8.4 clip from the phone
      plays as real HLG, and the TV says so
- [x] Exact start when trimming, as a choice that re-encodes. Some files have a keyframe only every 8 seconds or so: a
      10-second HEVC sample could start at 0:00 or 0:08 and nowhere else (owner, 2026-12-24). Without the choice, marks
      on the trim screen show where a clip can start. The owner approved x264 (GPL-2.0-or-later) for it on 2026-12-26,
      because the encoder of his TV is not good enough: see `docs/ENCODING.md`. Checked on the owner's TV (2026-12-26)
- [x] Shrink a clip that is on the TV and too big: "Make it smaller" in Storage shows the size before and after, and the
      large one goes only when the user says so. Built on 2026-12-26 and tried on the owner's TV by Claude the same day:
      the offer, the result, "Keep both" and stopping halfway work. The owner on the small version of a 4K clip, as the
      wallpaper: "not too bad, but 4K is better" (2026-12-26). "Delete the large one" was tried by Claude on the owner's
      TV with a test clip, with his yes (`6a79bea`, 2026-12-27): only the large one goes, and the small one has its name
      and its place
- [x] On the TV, "Right" from the clips in Storage landed on "Back to your clips", and in the tests on "Delete 1 clip".
      Without touch, Android gives the focus to the first thing it finds when the screen opens, and the panel remembered
      that. The screen tests now run without touch too. Checked on the owner's TV by Claude (`f033d87`, 2026-12-26)
- [x] Offer the same for a clip from the phone that the TV refuses, when it can still be read: "Make it play here". The
      refused file waits while "Add from phone" is open, and goes without an answer. Built on 2026-12-26 and tried on
      the owner's TV by Claude the same day with 1080p AV1: the offer, Back, the question before stopping, and the
      result work. The owner says that the clip looks fine as the wallpaper (2026-12-26). Since then 4K is a second
      choice, where the TV plays H.264 in 4K. Tried on the owner's TV with 4K AV1 at 60 pictures per second: it reads
      the video and offers both sizes, but the 4K result was refused after 155 seconds, because the WebM file does not
      say its speed. Fixed in `4f730f6`. Tried again by Claude on 2026-12-27 (`1a4e58b`): the 4K result has every second
      picture, is accepted and took 124 seconds (19 to 29 MB), and "Cancel" is white. The owner: sharp and smooth as the
      wallpaper. A 4K H.264 clip at 60 is refused as too fast, and its 1080p version keeps all 60 (51 to 16 MB, 124
      seconds). The links: <https://www.elecard.com/storage/video/CityHall_3840x2160.webm> and
      <https://www.elecard.com/storage/video/TheaterSquare_3840x2160.mp4>
- [x] Storage screen: what each clip takes, and what to remove when space is low. Built as the owner chose it from
      pictures (2026-12-25): "Storage" on the clips screen, and "Make room" when a clip from the phone does not fit.
      Deleting also works with not one byte free: Loopivy keeps 256 KB aside for it. Checked by the owner on the TV,
      also with the storage completely full (2026-12-25)

## 0.4 YouTube links from the phone

The owner chose yt-dlp on 2026-12-27, through `youtubedl-android` (GPL-3.0), and a guide where it fails.

- [x] Trial on the owner's TV (2026-12-27), outside Loopivy, with yt-dlp 2026.12.12 and three open Blender films: each came
      whole in 720p H.264, 56 to 90 MB in 6 to 9 seconds, without error 403 and without a token. Finding a video took
      about 100 to 120 seconds, nearly all of it the processor, with yt-dlp's cache off. NewPipe users still report 403
      ([NewPipe #13824](https://github.com/TeamNewPipe/NewPipe/issues/13824)), so the guide stays needed
- [x] Make finding a video faster (`YtDlp`, on the owner's TV on 2026-12-27, inside Loopivy). Nearly all the time goes into
      reading YouTube's player, which is the same for all videos until YouTube changes it. yt-dlp can keep the result, but
      has that switched off because it never deletes old ones, so Loopivy switches it on and deletes them. A look takes
      about 100 seconds the first time and after each change of the player, and 18 seconds otherwise. The download uses
      that look instead of a second one: 59 to 95 MB in 11 to 22 seconds
- [x] Before it offers the part, it checks for 140 MB of free storage: about 35 MB for the split, 70 MB that it unpacks,
      and room for the download and Android's copy of it
- [x] Android pauses Loopivy when the user leaves it, and yt-dlp with it. Leaving ends the look, and the TV says so before
- [x] Guide on the phone page for a YouTube link: how to get your own video from YouTube, then upload it. Also shown when
      a download fails, and on Android 6, where yt-dlp cannot run. minSdk stays 23
- [x] First an almost empty split on the owner's TV (2026-12-27): Loopivy added it to itself through Android's installer
      (`MODE_INHERIT_EXISTING`), a program in it ran, and all clips stayed. With `setDontKillApp` (Android 14 and newer)
      Loopivy stayed open and could use it at once, from the folder that `PackageManager` names then, not from the one
      Loopivy started with. A full install of both together kept the split. It needs `useLegacyPackaging` in `app`
- [x] `source-youtube` is an optional split APK of Loopivy: the same app, icon and id. `release.yml` signs and publishes
      it as `loopivy-youtube-<processor>.apk`, and the TV offers it at the first YouTube link. About 17 MB. It is a split because Android 10 and newer do not run programs from
      an app's own folder, and all four kinds inside `loopivy.apk` would add about 62 MB
- [x] The updater installs Loopivy and its split together: Android wants the same version code and key for both. A full
      install, as with Downloader, removes the split, so Loopivy then offers it again. `loopivy.apk` stays as it is
- [x] Never send a token, cookies or a sign-in, and never fake a region (`--xff never`). By itself yt-dlp tries other
      ways round an age or sign-in limit, so keep those off (`player_client=default,-web_embedded,-ios_producer`)
- [x] Optional module `source-youtube`; the app builds and works without it
- [x] Paste a YouTube link on the phone page, watch progress on both screens, then trim. The video goes from yt-dlp straight
      into the library, so it never takes its room twice. H.264 up to 1080p, the sharpest that the TV reports
- [x] One-time notice about rights; a download starts only on the user's press
- [x] Clear message when YouTube changes and the import breaks, with a button to the updater
- [x] Check on the owner's TV (2026-12-27, debug app with the part): the notice, a first look of about two minutes, a film
      of 10:34 in 1080p at 60 fps, Trim opening by itself, a cut of 10 seconds, the text and the guide for a video that is
      not there, and leaving Loopivy during a look. The phone came back without a code
- [x] The owner judged the cut as a wallpaper in Projectivy: it looks good (2026-12-27)
- [x] Rehearsal of `release.yml` (2026-12-27, `904c3c0`): it signed Loopivy and all four parts with the release key. On the
      owner's TV the pair installed over 0.3.0, and the clip and the wallpaper choice stayed
- [x] Choose the resolution on the phone before the download (owner, 2026-12-27). The look already knows every format and
      its size, so after it the phone lists those that this TV plays, each with its size, with the sharpest one chosen.
      That splits the look from the download. Above 1080p YouTube has no H.264: first check that a VP9 file can be cut.
      Built on 2026-12-27, with VP9 up to 4K (`ClipCutTest` cuts it). On the owner's TV the same day: five resolutions of a
      film of 10:34, with 4K (1.5 GB) and 1440p (522 MB) marked as too large for its free room, and 1080p chosen at first.
      480p then came as chosen, 32 MB in seconds, and Trim opened
- [x] Fetch only the wanted part (owner, 2026-12-27; built the same day). First a trial on the TV, because none of this is proved yet:
      yt-dlp cuts with ffmpeg, which the part does not have, so Loopivy has to fetch the bytes itself. The files without
      sound are in pieces of some seconds (`mp4_dash`), and should have a list of them at the start (`sidx`): read that,
      then ask only for the pieces around the choice. Without such a list, fetch the whole video as now.
      In the cloud session on 2026-12-27, against a small local server: it needs no reader of that list of our own. With
      a `DataSource` that asks for 1 MB at a time and keeps what it got, `ClipCut` read files laid out like those of
      YouTube from the web. For 10 seconds out of two minutes it fetched 13 of 90 MB (H.264) and 19 of 133 MB (VP9), and
      every frame was there.
      **The trial on the owner's TV worked** (2026-12-27), four times, with 15 seconds of a film of 10:34 each. In 1080p at
      60 fps: 12 and 14 of 282 MB, cut and saved in 4 and 6 seconds. In 4K at 60 fps (VP9): 42 and 54 of 1469 MB, in 8 and
      13 seconds. YouTube answered every request, and each part had its picture and its keyframes. So a TV without room for
      a whole film in 4K can still have a part of it. The start moves back to a keyframe, by 0.7 to 2.5 seconds here. The trial
      took a lost connection for the end of the video, because Media3 does. `WebVideo` now remembers the problem, so no
      shortened clip gets in. What it fetched stays on the disk until the clip is written, so a part needs twice its room
- [x] Choose that part on the phone before the download, with a start and an end over YouTube's own small still pictures
      (`storyboard` in the look; built on 2026-12-27). They are some seconds apart, so Trim still opens
      afterwards for the exact cut. At first 15 seconds are chosen, or all of a video of up to a minute. Moving the start
      takes the end along. The pictures come through the TV, so the phone asks YouTube for nothing.
      On the owner's TV the same day (`cb39643`), with a film of 10:34: 15 seconds in 4K at 60 fps (VP9, 38 MB) were there
      and open in Trim 12 seconds after the press, and 5 seconds in 1080p (H.264) after 3. The start moved back by 2.5
      and 3.1 seconds. Cancel in the middle of a part left nothing behind
- [x] A second rehearsal and TV check after these, then 0.4.0. `d40a616` was signed and installed on the owner's TV
      (2026-12-27). The owner pasted a link and chose a part on his phone, and says that it went well (2026-12-28)
- [x] Hide the wait after a YouTube link (owner, 2026-12-28: as much as possible). `youtube_looks.py` starts with "Add from
      phone", for who has the part and agreed to the notice. It looks at a free film, which does all that is the same for
      each video, and stays for all links, with the player loaded in QuickJS. Timed on the owner's TV the same day, with
      three films: 4.5 to 5.3 seconds for a link instead of 18. Getting ready takes about 20 seconds, or 100 with a new
      player, and YouTube had two players in use at once. While it waits it takes about 82 MB of memory.
      The owner tried it with his phone in the debug app: it went well (2026-12-28)
- [x] 0.4.1 with the faster links is out (2026-12-28)
- [x] An update that brings the part for YouTube links along: the released 0.4.0 replaced itself with 0.4.1 on the owner's TV
      (2026-12-28), and the clips and the wallpaper stayed. Its first look for the update failed at random, because GitHub
      did not say how large its answer was. Fixed in 0.5.0
- [ ] Check on the owner's TV: adding the part from GitHub, on a Loopivy without it. The debug app cannot do that, because the
      parts on GitHub only fit the release

This comes after the updater on purpose. YouTube imports break often, and fixes must reach TVs quickly.

## 0.5 Exact times from the phone

- [x] Type the start and the end of a part with the keyboard (owner, 2026-12-28: in a long video the handles are too
      sensitive for a finger). For both screens on the phone page: the part of a YouTube video
      and Trim. The times between − and + are fields for minutes and seconds. A typed time is taken as it is, and the other
      end goes along when it is in the way. In Trim without an exact start, the start goes to the nearest mark and says so.
      On the owner's TV the same day (`d2623bf`), with the laptop in the place of the phone: 0:20.5 became the mark at 0:22.0,
      and 0:20.5 again with "Exact start", which the TV began to cut. In a film of 10:34, 3:23 showed the right scene
- [x] Show the version in the bottom right corner of "Your clips", and the name "Loopivy" next to the icon at the top of the
      screens (owner, 2026-12-28). Seen on the owner's TV the same day, over ADB
- [x] The owner tried both himself and confirmed the TV check (2026-12-28)
- [x] "Update" finds a new version also when GitHub does not say how large its answer is

## 0.6 More ways in

- [ ] USB drives, without the system file picker. In the code since 2026-12-28, and tried
      on the owner's TV with a virtual drive. Released in 0.6.0 like that. Still open: a real drive
- [x] “Report a problem” on the phone page (owner, 2026-12-28): opens a new GitHub issue with the versions, the TV, the
      browser and the errors on the page filled in. No server and no new permission. In the code since 2026-12-28, and
      tried in Chrome with a stand-in for the TV. The owner's TV filled in the right facts the same day, opened from the
      laptop. The owner tried it with his phone, and it works (2026-12-28)
- [x] How full the TV is on the phone page, and the clips in Storage on the TV by name or by size (owner, 2026-12-28). In
      the code since 2026-12-28. The order works on the owner's TV: both ways, reached with the arrows, from the first
      clip. The owner looked at the page on his phone, and it is right (2026-12-28)
- [ ] Network folders: the shared folders of a computer, a network drive or a router (SMB 2 and 3)
  - [x] Read them: list what a computer shares, open folders and files, as a guest or signed in. In the module `shares`,
        tested with a real file server (Samba), also one that signs and encrypts everything
  - [x] Android 6: smbj needs `Set.removeIf` to sign in, which came with Android 7. `desugar_jdk_libs` brings it along.
        Tried on Android 6 in the emulator with a trial build of the app, shrunk by R8 (2026-12-28): it read a real
        Samba as a guest and signed in, refused a wrong password, and read one that signs and encrypts everything
  - [x] Screens on the TV: type an address, sign in, open folders, copy a video. An open folder is read again every 30
        seconds. A sign-in that failed is never tried again by itself, because Windows locks an account after a few
  - [x] Show a picture of the video that the remote is on, as for USB drives. Android reads the video through a
        `MediaDataSource`, only the parts that it needs, and ends when the remote moves on. A sign-in that the computer
        refused is not tried again for a picture either. On the owner's TV on 2026-12-28, both videos in a shared
        folder of a computer had their picture within about two seconds: an HDR10 clip and one filmed with a phone. The
        owner tried it himself the same day, and it was fine
  - [x] “Add from network” on the phone page (owner, 2026-12-28): choose a computer, open folders, tap a video. The TV
        copies it straight from the computer, so nothing goes through the phone, and the page shows the same progress
        and Cancel as for a link.
    - [x] The computers that the TV knows: it signs in with what it remembers, so no password is sent. `companion` may not
          use `shares`, so `app` hands it the folders, as it does with the clips. In the code since 2026-12-28, and tried
          in Chrome with a real Samba. A sign-in that failed is not tried again while the page is open, because Windows
          locks an account after a few. The owner copied a video from his laptop with his phone (2026-12-28)
    - [x] A new address and sign-in. In the code since 2026-12-28, and tried in Chrome with a real Samba: a bad address,
          a guest, a wrong and a right password, a folder that this user may not open, and a copy. Each sign-in reached
          the computer once. It worked on the owner's TV, phone and laptop the same day
  - [ ] Type them on the phone as well. The phone page has no https, so the password is encrypted before it is sent: with
        a key in the QR code, after the `#`, which a browser never sends. The one-time code there cannot be that key,
        because the page sends it to the TV. A phone that is linked already and did not scan has no key, so it has to scan
        once more. Without https, browsers leave out `crypto.subtle`, so the cipher (AES-GCM) is in the page, and a test
        in Node compares it with the one of the TV. Each sign-in works once, so a recorded one is worth nothing. This
        keeps out who listens on the Wi-Fi, but not who can change the page on its way to the phone: only https could.
        In the code since 2026-12-28. The QR code on the owner's TV has the key, and is still readable at a quarter of
        its size. The owner signed in to his laptop from his phone the same day. Still open: whether the TV still has the
        key after a restart
  - [ ] Find computers by itself, next to the ones it knows and “Type another address”, for the TV and the phone page.
        Network drives and Macs announce themselves over mDNS (`_smb._tcp`). Windows does not: it answers WS-Discovery.
        Home network addresses only. In the code since 2026-12-28, and tried here with a real Avahi and wsdd. wsdd leaves
        out where it tells its name until it is asked again, and Windows may do the same. The owner's TV found a
        Windows computer by name the same day, also with a VPN and a firewall on it, and opened it with the
        remembered sign-in. The list on the phone works too. Still open: a computer that the TV has never opened, and a real network drive
        or Mac
  - [x] Remember the user name and password, encrypted with a key in the Android Keystore, with a button to forget them.
        The Keystore itself is not in the tests on the JVM. On Android 6 in the emulator it remembered a sign-in over a
        restart, with a real Samba and the shrunk app (2026-12-28)
  - [x] Leave Bouncy Castle's data files out of the APK: nothing here reads them, and they made it 1.2 MB larger
  - [x] TV check with a shared folder on a Windows computer. Windows 11 refuses guests, and with a Microsoft account it
        wants that password and not the PIN. The screen says so. A VPN on the computer can keep the TV out.
        Tried on the owner's TV on 2026-12-28: typing with its keyboard, waiting and an address without an answer. The
        shared folder opened once the computer's firewall let the TV in. “Help with shared folders” on the
        phone page has the steps, and the TV points there. The TV still knew the sign-in after an update of Loopivy.
        The owner copied a video from it with his phone. The help on his phone is clear
- [x] The owner tried the rehearsal of 0.6.0 on his TV and with his phone, and confirmed the TV check (2026-12-28)

## 0.7 Playlists and schedules

- [ ] Several stored clips, in order or at random, then start again. Random plays every clip once before any repeats. The
      rule lives in `core`, and playing from elsewhere in 0.8 reuses it. In the code since 2026-12-29, with a screen on the TV
  - [ ] TV check: how often Projectivy really asks. On the owner's TV on 2026-12-29, a playlist of two clips was made with
        the remote. Projectivy asked once after “Make wallpaper” and Home, so nothing was skipped. Then the clips took
        turns every 31 to 33 seconds, and once after 95. That is less than any “Update delay”, so probably it asks at the
        end of a video, and repeats a short clip until its list of half a minute is too old. With a clip of one minute it asked again
        after one minute. Still open: the owner's look
        at it, at random, and with only “Update delay”
  - [ ] Playlists on the phone page (owner, 2026-12-29). In the code since the same day, and tried in Chrome with the real
        library behind it: quick taps, a playlist that the TV deletes meanwhile, and a TV that cannot save. The phone
        sends one change at a time, so it never overwrites what the TV changed. Still open: the owner's phone
- [ ] By time of day, weekday and season. The rule lives in `core`, and the TV has a screen for it. In the code since
      2026-12-29. A schedule has months instead of fixed seasons, because seasons differ by country. It has no timer of its
      own: Projectivy finds the change when it asks
  - [x] Several clips and playlists in one schedule, in the order that the user chose (owner, 2026-12-29, after trying it
        on the phone). In the code since the same day, on the TV and on the phone page. A random playlist stays random and
        keeps its place, and each clip plays once in a round. On the owner's TV on 2026-12-29, three clips were chosen with
        the remote, not in the order of the list. They came in the same order in every round, about every 33 seconds.
        The log had lost the first turns, so it does not show which one began. The owner tried it with his phone the same
        day, and it works
  - [x] TV check: how soon Projectivy changes the wallpaper. On the owner's TV on 2026-12-29, a schedule from 14:30 until
        15:00 was made with the remote, over a playlist with clips of one minute. It began at 14:30:49, at the end of the
        clip that was playing, and ended at 15:00:12, because a clip of 10 seconds is asked about every 33 seconds. The
        playlist then went on where it was. So there it takes one video at most, or half a minute
        when the video is shorter, and Loopivy needs no timer
  - [ ] The owner's look at the change itself, and a TV where Projectivy uses only “Update delay”
  - [x] Schedules on the phone page, where any minute can be chosen. In the code since 2026-12-29, and tried in Chrome with
        the real library behind it: quick taps, a schedule or its playlist that the TV deletes meanwhile, a TV that cannot
        save, and the time that passes. The owner confirms on 2026-12-29 that it works on his phone
- [ ] By Projectivy event: idle, now playing, focused app. In the code since 2026-12-29, as something that a schedule can
      wait for besides its times, so the order of the list decides here too. The library has format 5 for it
  - [x] TV check: idle. On the owner's TV on 2026-12-29, Projectivy told it two and a half minutes after the last key, and
        the clip for it began 0.7 seconds later. It is 10 seconds long, and Projectivy asked again at each end of it, also
        within its half minute, so nothing else came in between. The next key brought the playlist back, at its next clip
  - [x] TV check: an app. The same evening, the clip came when the remote reached the card of Downloader, stayed at each of
        its ends, and the playlist came back when the remote left the card. Icons at the top of Projectivy's home and its
        own cards have no app, and on those icons the last app counts until the remote reaches another card
  - [x] TV check: Projectivy comes out of idle just as its home opens. The first build kept a clip then that Projectivy could
        not read any more, and the TV stayed without a wallpaper for 8 minutes. With the fix, the same steps on the same day
        brought a clip at once, also after an update of Loopivy
  - [ ] Now playing: only passes the tests. Nothing played on the owner's TV during the TV checks
  - [ ] The owner's look at it, and choosing on his phone
- [x] Released as 0.7.0 on 2026-12-29, when the owner said so after the list of what to try. He did not report on each
      point, so what has no tick above stays open

## 0.7.1 A safety net under the library

Before 0.8 changes the library format (owner, 2026-12-29), so that nothing in 0.8 can cost a clip, a playlist or a schedule.
0.8 has all of it too, for a TV that skips 0.7.1. No new format.

- [x] A second copy of the list. It takes over by itself when the list is damaged or missing, and the damaged one is kept
      for a report. In the code since 2026-12-29
- [x] What is written is read back before it replaces the old list. Until then a list that reached the disk only partly
      replaced the good one. In the code since 2026-12-29
- [x] The first change in a new format keeps the list as the old version left it, as `library.v5.json`. In the code since
      2026-12-29
- [x] TV check: 0.7.1 over the version on the owner's TV. The clips, playlists and schedules are the same before and after.
      On 2026-12-29 (`16e3109`, debug app, over ADB): 11 clips, a playlist of two and a schedule came through the update.
      The picture of the schedule is the same to the pixel. A clip was put into the playlist and taken out again, and the
      playlist was right after a restart. Damage to the list cannot be tried there, so only the tests cover it
- [ ] Once, all text was missing that "Your clips" drew when it opened: title, buttons and size. Text that came later, such
      as the name of the next clip, was there. On the owner's TV on 2026-12-29, in 1 of 12 restarts, 9 of 0.7.1 and 3 of
      0.7.0. That time Projectivy had started Loopivy in the background one or two seconds before. Five more tries of the
      same steps did not bring it back, but Projectivy did not start it then. Cause unknown
- [x] Released as 0.7.1 on 2026-12-29, after the owner confirmed the TV check. The clip that was gone from the released app
      the day before was deleted by the owner himself, so no update took it

## 0.7.2 Tell about new versions

A notification when there is a new version of Loopivy (owner, 2026-12-30). It is a feature, but the owner chose 0.7.2, so 0.8
stays for the wallpapers that are not copied. No new library format.

- [x] "Update" says in short what is new: the first sentence of three points of the release notes
- [x] Look on GitHub once a day, after one question to the user, with a switch under "Update"
- [x] A notification that opens "Update", once for each version. "Your clips" names the version too
- [x] Say how to let Projectivy read notifications, when it may not. Without that nobody sees this one
- [x] TV check on the owner's TV (2026-12-30, `1446343` and the build before it, debug app, over ADB): the question, the
      look within seconds of the yes, the notification in Projectivy, pressing it, and the switch. All clips stayed
- [x] Released as 0.7.2 on 2026-12-30, after the owner's go-ahead. The published APK has the right version, checksum and key
- [ ] Not seen on a TV yet: the text with whole points only, a look a day later, and one after the TV restarts. The debug
      app on the owner's TV is still 0.7.1 (`1446343`), so its next daily look should tell about 0.7.2

## 0.8 Wallpapers that are not copied

A clip of the library whose video stays where it is: on a USB drive, on a computer at home or on the phone (owner,
2026-12-29). It can be the wallpaper and go into playlists and schedules like any other clip. What is away is left out, and
when nothing else is left, a clip stored on the TV plays. In this order, because the phone also needs a second app.

- [x] The library knows where such a video is. Format 6, which the owner allowed for all of 0.8 on 2026-12-29
- [ ] **Play from a USB drive**
  - [x] Choose on the drive: copy it, as before, or play it from the drive. Loopivy only reads the drive, so a video that has
        to be changed before this TV plays it can only be copied
  - [x] Notice by itself when the drive comes and goes, also when no screen of Loopivy is open
  - [x] TV check on the owner's TV with a virtual drive (2026-12-30, `8240266`, debug app, over ADB): Projectivy played a
        1080p video from the drive with the hardware decoder, all 30 frames per second and no errors. After an eject, and
        after the drive was pulled out during the video, a clip on the TV played within seconds. The same drive back: its
        clip played again within seconds. Neither Loopivy nor Projectivy stopped, and all clips and the playlist stayed
  - [x] Phone videos that are just too fast, corrected on their way as from a computer (owner, 2026-12-30). On Android 8 and
        newer. On the owner's TV on the same day (`577d5af`, debug app, over ADB) with a test video in 4K HEVC at 60.02
        frames per second on a virtual drive: the hardware decoder played it at 59.99996, no errors, 3 to 5 of 480 frames
        dropped in a round. After an eject during the video a clip on the TV played within seconds, and after the drive came
        back so did its clip. Loopivy kept running all the time
  - [x] A working copy on the drive (owner, 2026-12-30). A video that needs a real change, because it is too large or in a
        format that the TV does not play, can get a version that plays on the drive itself. Loopivy offers it when “Play from
        the drive” does not work, next to “Copy to this TV”. The video itself stays as it is.
        It goes into the folder that Android gives every app on a drive, `Android/data/<id>/files`. That takes no permission
        on any Android, so Android 9 and older have it too, and the plan with Android's media library was not needed.
        Deleting the clip deletes its working copy as well, and the question says so. While the drive is away the copy stays
        there: the same folder can hold copies that another TV uses, so Loopivy never tidies up by itself.
        At most 4 GB, the limit of FAT32, on every drive: that is over 40 minutes in 1080p at 60 frames per second
  - [x] TV check of the working copy on the owner's TV with a virtual drive (2026-12-30, debug app, over ADB). A test video
        in 4K HEVC at 120 frames per second was refused, and Loopivy made a 4K version on the drive in 16 seconds. At first
        Projectivy showed black: from Android 11 on, it cannot read a file in Loopivy's own folder. Now the version goes
        through Loopivy, and the hardware decoder played it with no errors, at most 1 of 90 frames dropped in a round. After
        an eject during the video a clip on the TV played within seconds, and after the drive came back so did the version.
        A cancel left nothing on the drive, deleting the clip deleted the version, and all videos on the drive were the same
        as before, byte for byte
  - [ ] Dolby Vision and other HDR that the screen does not show: “Play from the drive” still says to copy it
  - [ ] Not tried yet: a real drive, 4K, a restart of the TV, and Loopivy not running when a drive comes. The owner looks at
        the picture
- [ ] **Stream from a computer or a network drive**, with the sign-in that the TV remembers
  - [x] Trial on the TV: whether Projectivy plays a `content://` address that Loopivy fills from the network while it plays
        (`openProxyFileDescriptor`, Android 8 and newer). It does. On the owner's TV on 2026-12-30, a 1080p video of 65
        seconds with 60 frames per second came ten times from a Windows laptop, without a copy: hardware decoder, 5 to 11
        of 3,956 frames dropped, no errors. It drops as many when it plays from the copy
  - [x] Choose on the TV under "Add from network": copy it, as before, or play it from the computer
  - [x] Notice when the computer is there or away. `getWallpapers()` never waits for it. Nobody tells when a computer wakes
        up, so Loopivy asks again when Projectivy asks, at most once a minute, and only while a video is away
  - [x] Read a loop once, and repeat it from a temporary copy with a size limit. It never pushes out a clip of the library.
        Android 6 and 7 play a clip once its whole copy is there. On the owner's TV the copy of 53 MB was there after 13
        seconds, and played from then on. Projectivy's player opens such a video again every ten seconds, so all of them
        share one copy
  - [x] Phone videos. Many are slightly too fast for the decoder, such as 60.02 frames per second, and from a computer such
        a video was refused (one of the owner's, 2026-12-30). Now Loopivy corrects two numbers in the file on their way to
        Projectivy, as it does in a clip on the TV. On the owner's TV on 2026-12-30 (`2bb2845`, debug app, over ADB) the same
        video in 4K HEVC was accepted, and played with the hardware decoder at 59.9998 frames per second, no errors: 4 to 10
        of about 290 frames dropped in a round of 6 seconds from the computer, and 3 to 6 from the copy. The owner has not
        looked at the picture yet
  - [x] Choose it on the phone page too (owner, 2026-12-30). In the code since the same day, and tried in Chrome with a
        stand-in for the TV
  - [x] The owner tried it on his TV, also with the laptop asleep, and it works (2026-12-30, chosen on the TV)
  - [ ] TV check: a 4K loop for an hour, then the computer goes to sleep and comes back
- [x] Bug: "Your clips" could open with the wallpaper in the last row half out of sight, and the first "down" did nothing.
      Android gives the focus to a row above first, and the list scrolled there. Fixed in `c42bb79`, and seen right on the
      owner's TV with 14 clips (2026-12-30)
- [x] “Manage” instead of “Storage” and “Delete” (owner, 2026-12-31): all clips in one list with their place and size, to
      delete one, several or all, or to make a big one smaller. “Delete” could only be reached from the last row of clips.
      On the owner's TV on 2027-01-02 (`606cfc1` and `94830b9`, debug app, over ADB) it opened on the clip that the remote
      was on, and “Choose all” and “Choose none” worked. A copied test clip and one on a virtual drive were deleted
      together: the question told them apart, the videos on the drive stayed the same byte for byte, and the owner's 14
      clips stayed. Another order began at the clip that the screen had opened on, and not at its top. Fixed in `03b713a`,
      and seen right on the TV.
      Once, in `606cfc1`, Back did nothing on this screen until it was pressed again. The next twelve presses worked, also
      after the same question and after four and a half minutes, so the cause is not known
- [x] “Your clips” makes the pictures in sight first (`551e8c2`). On the owner's TV on 2026-12-31, with 34 clips and the
      wallpaper far down, 7 of the 10 in sight were there 10 seconds after a fresh start. Before, all 10 were still black
- [ ] **Stream from the phone over Wi-Fi**, up to 4K, with a small optional phone app. Off until the user sets it up.
      How it works is under "Streaming from the phone" below
  - [x] The line between the two: the module `phonelink`, encrypted, with a clear answer when one of the apps is too old
        (2026-12-30, `7924881`)
  - [x] The TV's half (2026-12-30, `f1b9db3`). What the user chooses on the phone becomes clips by itself, and what he
        takes back there leaves. The videos go into playlists like all others, play through Loopivy, and repeat from the
        temporary copy, so the phone's battery is spared. When the phone is away, a clip stored on the TV plays. The TV
        looks for the phone by itself. Tested against a real phone server on the JVM. On the owner's TV (2026-12-30, debug
        app, over ADB) all clips, pictures and the playlist are as before and nothing crashed. No phone could be linked yet,
        and clips from a USB drive or a computer were not tried again there
  - [x] Link them once, on the phone page: a card "Play from this phone" gets the app, and hands it the key. "Forget the
        phone app" on the TV and "Forget this TV" in the app undo it. The clips stay then, and wait. Tried in Chromium with
        the real page and a stand-in for the TV's phone, but not yet with Firefox on a phone
  - [x] Phone app: choose single videos and whole folders, see what became of each on the TV, share them in the background,
        stop with one press. Goes on by itself after a restart of the phone. A video that was deleted on the TV comes back
        with "Share again". The finished APK ran on Android 6 in software (2026-12-31): the link with its question, a folder
        and a single video, both read from outside byte for byte with the TV's own code, sharing on after a restart and after
        an update of the app, and "Stop sharing". On the owner's phone, with Android 17, it crashed at the link and then at every
        start: it announced itself before Android had asked for the home network. Fixed the same day, and tried on Android
        17 in software: the question, sharing after the yes, and going on after the app was killed in the background
  - [x] Its notification "Sharing is on" needs `POST_NOTIFICATIONS` on Android 13 and newer. The owner allowed it on
        2026-12-31, for this and nothing else. The app asks when sharing is on and the home network is allowed, and after a
        no it shares all the same and does not ask again. It shows on the owner's phone (2026-12-31)
  - [x] The user can hide that notification (owner, 2026-12-31). Android lets no app hide it while it shares, so a button
        opens Android's page for this one notification, and the app says whether it is hidden. The owner tried it on his
        phone, and it works (2027-01-02, `ecac1ba`)
  - [x] First try with the owner's phone and TV: link, choose, play, take back, screen off (2026-12-31, `1695d1a` on the TV
        and `a609ddd` on the phone). All worked, but for two things, both corrected the same day. TV check pending:
    - A 4K video at 60 pictures per second stopped every second or two. Projectivy's own numbers: straight from the phone
      it stopped 3 to 71 times in 10 seconds, for up to 2.3 seconds, and from the temporary copy 0.4 to 3.6 times for a
      single picture. So the copy comes first now, and a clip on the TV plays until it is there. The same for a computer
    - A wallpaper that he took back on the phone went on, and the next visit to Loopivy left a black screen. The TV asked
      the phone only every 5 minutes, and then nothing was chosen. Now a question stays open at the phone, and another clip
      takes over
  - [x] TV check of a video that is too large for a copy (2026-12-31, `76648ea`, debug app, over ADB): 28 seconds in 4K HEVC
        at 60 pictures per second, 239 MB, 69 Mbit/s. The TV had room for 177 MB. It played for 49 minutes, in 105 rounds.
        498 of 171,440 pictures were dropped, and in 98 rounds at most 8. Once it stopped for 1.6 seconds, and nobody knows
        why: the TV had dropped the log of that moment. Otherwise it stopped for 0.2 seconds at most. A trial build that logs
        each read had the start in memory after 1.3 seconds, and while the video played, Projectivy never waited longer than
        18 ms
  - [x] TV check of the copy, the phone's screen and the phone's Wi-Fi (2026-12-31, `551e8c2`, debug app, over ADB):
    - A video with room for a copy, 104 MB in 4K HEVC at 60 pictures per second: the copy was there after 8.8 seconds. In
      15 rounds from it, 65 of 13,048 pictures were dropped, and it stopped twice for 0.2 seconds
    - The one of 239 MB straight from the phone, for 11 minutes with the phone locked by the owner: in 23 rounds, 97 of
      37,715 pictures were dropped, and it stopped for 0.15 seconds at most
    - The owner turned the phone's Wi-Fi off during the video. After 5 seconds without data a clip on the TV took over,
      and between the two the picture stood for about 0.2 seconds. When the phone was back, the start of its video was in
      memory after 1.7 seconds, and it played again as soon as the round of that clip was over, 8 seconds later
    - Each round starts after a pause of 1.1 to 1.8 seconds. Clips on the TV have it too (1.2 seconds), so it comes from
      Projectivy and not from the phone
  - [ ] TV check, still open: a video of a minute. None was among the phone's videos on 2026-12-31
  - [x] A video that the TV refuses gets a version that plays, made by the phone, if that is possible (owner, 2026-12-30).
        The owner tried it with his phone and TV and says that all is good (2026-12-31, `e1bbd8b` on both). How long his
        phone takes is not measured, and the TV had dropped its log of that moment. Before, the finished APK ran on
        Android 6 in software, with a program in the TV's place: 3 seconds in 720p at 120 pictures per second became 360p
        at 60 in 77 seconds, with the right picture (SSIM 0.98). The version was still there after a restart of the app,
        "Take back" deleted it, and the video itself stayed the same, byte for byte
  - [ ] Offer 4K only where the TV decodes it in hardware and the measured Wi-Fi speed is enough for the clip
        (2027-01-02, `908e471`). The TV took only what its hardware decodes before, also from the phone. Now it measures the
        Wi-Fi too. Passes the tests. TV check pending: a video without room for a copy on a fast Wi-Fi, and a trial build
        that takes the Wi-Fi for too slow
  - [x] `scripts/ci.sh`, `release.sh` and `release.yml` build, sign and check the phone's APK too (2027-01-02). Every
        release gets it as `loopivy-phone.apk`, the name that the phone page links to. It has to have the release key, its
        own id and the same version as the TV app. A rehearsal on GitHub made both the same day (`606cfc1`). Nobody has
        installed that phone app yet
  - [ ] TV check: a 4K loop for an hour, then the phone leaves and comes back. Also with the phone's screen off, because
        phones like to put apps to sleep

## 0.9 Clean loops

- [ ] Suggest a loop point and preview the seam
- [ ] Optional crossfade (re-encodes)

## 0.10 Backup and restore

- [ ] The whole library in one file, to USB or the phone, and back

## 0.11 Monet Launcher

Loopivy as the wallpaper source of [Monet Launcher](https://github.com/Klevico/Monet-Launcher) too (owner, 2026-12-30).
Monet takes wallpaper plugins since 1.1.8. Another plugin for Projectivy,
[Sofadrop](https://github.com/rfmarcos/projectivy-plugin-sofadrop), says that it works there and that Monet asks no money
for plugins. Monet's code is not public and nothing here is measured yet, so the trial comes first. This needs nothing from
0.8 to 0.10 and no new library format, so it can move up.

- [ ] Trial on the TV, with a debug build that answers Monet: does Monet list Loopivy, play a `content://` video and repeat
      it? When does it ask again, which events does it send, and does it listen to `WALLPAPER_PROVIDER_UPDATED`? Does it
      need Monet's Premium? Write the answers in `CLAUDE.md`, next to the ones for Projectivy
- [ ] Answer Monet (`com.klevico.monet`) in the service: the check of the caller, the permission to read a clip, the message
      after a change, and `<queries>`. Each launcher may read only the clip that it was given. Every other app is refused
- [ ] Both launchers on one TV: a call from one never moves the playlist or the schedule of the other
- [ ] First start: Projectivy or Monet is enough, with the steps for the one that is there. Texts that name Projectivy
      also fit Monet
- [ ] Say so when the launcher never asks for the wallpaper (owner, 2026-12-30, after a question on Reddit about wallpapers
      that are chosen but never show). Today a clip is marked “Your wallpaper” even when Projectivy uses another source or
      has no Premium. Remember when each launcher last asked. When Loopivy is opened again and nothing has asked since the
      clip was chosen, show the setup steps. Silence right after “Make wallpaper” means nothing: on the owner's TV,
      Projectivy asked after Home. Loopivy cannot tell a wrong source from missing Premium, so it names both
- [ ] The notification about a new version of Loopivy: whether Monet shows it, and what it needs for that
- [ ] README and release notes: Monet 1.1.8 and Android 8.0 as its requirements, and the steps to choose Loopivy there
- [ ] TV check: a clip, a playlist and a schedule in Monet, and then the same in Projectivy, which must work as before

## 0.12 Hardening

- [ ] Reports in [DEVICES.md](DEVICES.md) from an Android TV or Google TV, a Fire TV, and a projector or box
- [ ] Memory and speed on a 1 GB device
- [ ] A TV without a hardware decoder for H.264 refuses an H.264 video and then advises an H.264 version. Seen in the
      emulator only
- [ ] Projectivy's minimum Android version checked again
- [ ] Install steps for Android TV and Fire TV

## 1.0.0 Stable

- [ ] Nothing open that loses a clip, and every TV check confirmed

## Pinned

- **Stream YouTube videos and playlists as wallpapers** (asked for by the owner on 2026-12-27, pinned by him on 2026-12-29).
  YouTube's terms were read again that day. They allow its own player, which Projectivy cannot show as a wallpaper, and
  nothing may cover that player. No code of it exists. If it ever comes back, these are the steps:
  - [ ] Trial on the TV: whether Projectivy plays the addresses that a look gives, or Loopivy has to pass the video on as
        `content://`. The Overflight plugin shows that Projectivy plays videos from the web, but not that it plays these
  - [ ] Play a playlist in order or at random, with the rule built for the playlists in 0.7. A video that needs a sign-in,
        or is closed for an age or a region, is left out and never worked around
  - [ ] Look ahead, also when Loopivy's screen is closed, because `getWallpapers()` never waits. The addresses expire after
        some hours, and a new look takes about 25 seconds, or 100 after YouTube changes its player, unless the program for
        looks stays open. Weigh what that costs a weak TV
  - [ ] A temporary copy with a size limit, because a wallpaper that repeats all day would fetch the same video again and
        again. It never pushes out a clip of the library
  - [ ] YouTube does not answer: play a clip stored on the TV. Never a frozen or empty wallpaper
  - [ ] TV check: a playlist for some hours, past the time when the addresses expire, and then without the internet

## Ideas, not promised

Add new ones here first; they move up when they get a version.

- Buttons that also work with an air-mouse remote, common on TV boxes (TV Material buttons only take keys)
- "Make it play here" for HDR10 and HLG too, on a TV that does not show them (owner, 2026-12-30). It needs tone
  mapping, which turns HDR colours into normal ones. Today such a clip is refused, with the advice to try a version
  without HDR. First measure how long it takes on a weak TV. The owner judges the colours
- Pause heavy clips on weak devices
- Loopivy's own dimming or colour filter for text that is hard to read over a clip
- More languages
- **Loopivy as a launcher of its own**, after 1.0 (owner, 2026-12-30). A home screen with the TV's apps and Loopivy's
  wallpapers behind them, for people without Projectivy or Monet. It would be 2.0, in the same app and off until the user
  turns it on, and Loopivy stays a wallpaper source for both launchers. The rules in `CLAUDE.md` do not change until the
  trial has passed and the owner has decided:
  - [ ] Trial on the owner's TV first: a debug build with a bare home screen that plays one clip. Does the Home button
        open it every time, also after sleep and after a restart? Does the clip stop when an app opens, and how much memory
        does it take? If Home is not reliable, the idea ends here. Loopivy may use an accessibility service for the Home
        button (owner, 2026-12-30), and for nothing else. It asks Android for as little as that takes, and only works
        after the user has turned it on
  - [ ] The player, because today only the launcher plays the wallpaper, and the home screen: rows of apps, favourites,
        order, hidden apps, clock and settings
  - [ ] Loopivy's own signs for idle, "something plays" and the app that the remote is on, which now come from Projectivy
  - [ ] A safe mode, because a crash would leave the TV without a home screen
  - [ ] Maybe later: rows such as "continue watching", which probably need `READ_TV_LISTINGS`, and the TV's inputs

  Others report this about the Home button, and nothing of it is measured here. On
  [a TCL with Google TV](https://hwbusters.com/software/ai-tv-debloating-tcl-98c7k-benchmarks/5/) it opened Google's screen
  even when another launcher was set as the home app. Projectivy uses an accessibility service instead, which
  [stopped working for some](https://www.androidauthority.com/google-tv-update-blocks-projectivy-override-3649445) after an
  update in March 2026. Android 13 and newer can hold that service back for an app from outside a store, as Loopivy is.
  Amazon [blocks other launchers](https://www.aftvnews.com/amazon-blocks-custom-home-launchers-with-latest-fire-tv-software-update/)
  on Fire TV since 2022, so Loopivy would stay a wallpaper source there

## Decided

- 2026-12-31: “Storage” and “Delete” become one button, “Manage”, a simple list of all clips (owner).
- 2026-12-31: when the wallpaper leaves the clips, another clip takes its place. Until now nothing played until the user
  chose again, and Projectivy could show black.
- 2026-12-31: a video from a computer or the phone plays from its temporary copy, once that is there. Before that, a clip on
  the TV plays.
- 2026-12-30: what the user chooses on the phone, single videos or whole folders, appears by itself in the list on the TV
  and on the phone. No press on the TV is needed.
- 2026-12-30: when the TV cannot play a video of the phone, a version that plays is made if that is possible. The phone
  makes it, without a press for each, and the original stays as it is.
- 2026-12-30: three more permissions for the phone app: `WAKE_LOCK` to stay awake while it sends,
  `CHANGE_WIFI_MULTICAST_STATE`, one of those that Android demands for such a service, and `RECEIVE_BOOT_COMPLETED` to
  share again after a restart when sharing was on. On 2026-12-31 one more: `POST_NOTIFICATIONS`, only for its notification
  "Sharing is on".
- 2026-12-30: Loopivy tells about new versions with a notification (owner), and may use `POST_NOTIFICATIONS` for that and
  for nothing else. Until now it asked GitHub only when the user pressed "Update", and said so. So it asks the user once
  before it looks by itself. Android's own job plans the look, which needs no other permission: it is forgotten when the TV
  restarts, and planned again when Projectivy starts Loopivy for its wallpaper. Installing stays with the user.
- 2026-12-30: measured on the owner's TV, Google TV with Android 14: it allows Loopivy's notifications without asking, and
  leaves them out of its own list, with and without Android's sign for a TV (`TvExtender`). Projectivy does show them, next
  to its clock, when it has "Notification access". So the texts lead there.
- 2026-12-30: Monet Launcher becomes the second launcher (owner), as 0.11, and hardening becomes 0.12. This changes the rule
  "not for other launchers" to "only Projectivy and Monet". Monet takes the same plugins as Projectivy, so this is a small
  change, and it helps people without Projectivy Premium. Other launchers stay out.
- 2026-12-29: streaming YouTube videos is pinned, because the owner wants no trouble with YouTube. 0.8 becomes wallpapers
  that are not copied: from a USB drive, a computer at home and the phone. Clean loops, backup and hardening become 0.9,
  0.10 and 0.11. The library may get format 6 for it, but only after 0.7.1 has put a safety net under it.
- 2026-12-29: "Your clips" has two rows of five clips and scrolls down (owner), instead of one row that goes sideways. The
  clip under the remote still fills the screen behind them. With five clips or fewer there is one row, as before.
- 2026-12-29: the version moves to the top right corner of "Your clips" (owner), so that every way has a button of its own
  again. “More” is gone. The buttons are a little narrower, and the row scrolls when larger text makes them wider.
- 2026-12-29: an event is a condition of a schedule and not a list of its own. One order decides everything, and "while
  idle, in the evening" needs nothing extra. Loopivy lists the apps on the TV through `<queries>`, which is no permission.
- 2026-12-28: the library format may change in 0.7, for playlists, schedules and events. Each step gets its own number, a
  migration and a sample. Format 2 has the playlists.
- 2026-12-28: a playlist moves on when Projectivy asks: after its “Update delay”, or at the end of each video when “ignore
  timer on video wallpaper” is on. Loopivy has no timer of its own.
- 2026-12-28: YouTube videos and playlists as streamed wallpapers get a version: 0.8, directly after the playlists. Streaming
  from the phone becomes 0.9, and clean loops, backup and hardening become 0.10, 0.11 and 0.12.
- 2026-12-28: 0.6.0 ships without streaming from the phone. It comes after the playlists. Nothing of it was in the code yet.
- 2026-12-28: network folders can be opened on the phone page too, not only on the TV.
- 2026-12-28: network folders may use `ACCESS_LOCAL_NETWORK` too. Until then it was for the phone page only.
- 2026-12-28: the TV remembers the user name and password of a shared folder, encrypted. They can be typed on the TV and
  on the phone.
- 2026-12-28: the app may include `desugar_jdk_libs` (GPL-2.0 with the Classpath Exception), for Android 6.
- 2026-12-28: shared folders are read with smbj (Apache-2.0). jcifs-ng is LGPL, and the usual library that lists what a
  computer shares, dcerpc, needs parts of Java that Android does not have, so that one call is our own.
- 2026-12-28: for USB drives, Loopivy may ask for `READ_MEDIA_VIDEO`, and up to Android 12 for `READ_EXTERNAL_STORAGE`.
  Android hides the videos on a drive without them. Asked when the USB screen opens, and used for nothing else. With
  them comes `READ_MEDIA_VISUAL_USER_SELECTED`, which only tells that the user allowed no more than some videos.
- 2026-12-28: one button, “Add a clip”, asks where the video is. A button for each way does not fit in the row with the
  version, and network folders will be another way.
- 2026-12-27: YouTube links use yt-dlp, as an optional split of Loopivy and not as a second app. The owner allowed
  `REQUEST_INSTALL_PACKAGES` for installing that split too. This widens the decision of 2026-12-24.
- 2026-12-26: "Make it play here" offers 4K as a second choice, because the owner prefers it. "Make it smaller" stays at
  1080p at most: 4K in H.264 saves little or nothing.
- 2026-12-25: "Update" is the last button under the clips, chosen by the owner from pictures. It is also there without
  clips, and when the clips were saved by a newer Loopivy.
- 2026-12-25: the debug app tests the updater by installing the newest release over the released Loopivy, so nothing has to
  be published for a test. The owner chose this over a test release on GitHub.
- 2026-12-24: the icon is three loops in a row made of small TV screens. The version before it, an infinity sign made of
  strokes, was dropped: it looked too much like EU trade mark 017366477 of Banking Circle. The new one was
  looked up at branddb.wipo.int the same day, by codes and by name, and nothing like it was found. Its own picture was
  not uploaded there. The details are in the owner's project files.
- 2026-12-24: the updater may use `REQUEST_INSTALL_PACKAGES`. It is added together with the updater, not before, and used
  for nothing else. Android still asks the user to allow it, and to confirm each install.
- 2026-12-24: the exact start for trimming, which re-encodes, and the marks on the trim bar come in 0.3.
- 2026-12-24: the repo is public since today, ahead of 0.1. The earlier plan was to wait for that release. The owner
  changed it on GitHub.
- 2026-12-24: the phone stays linked after its first code. The TV remembers one phone, and the page still runs only while
  its screen is open.
- 2026-12-24: the first clip becomes the wallpaper by itself. An import never replaces a choice that was made.
- 2026-12-24: HDR comes in 0.3, after a TV test by the owner. He saw it on 2026-12-27 and it looks good.
- 2026-12-24: the library is one JSON file with a format number, next to the videos. Any change to its fields after 0.1.0
  needs the next number, a migration and a sample.
- 2026-12-24: a small optional phone app for streaming. This replaces the earlier "no phone app" rule.
  Android only. Its permanent application id is `io.github.valeng.loopivy.phone`.
- 2026-12-24: permissions for the phone app: local network access, reading the videos the user picks, and a background
  service with its notification.
- 2026-12-24: developer verification waits. Nothing before the first public APK depends on it.
- 2026-12-23: application id `io.github.valeng.loopivy`.
- 2026-12-23: licence GPL-3.0-only, so the maintained YouTube library can be used.
- 2026-12-23: permissions for the phone page: `INTERNET` and, on Android 17 and newer, `ACCESS_LOCAL_NETWORK`. Android
  asks the user for the second one, so request it when the phone page opens, and explain what to do after a refusal.

## Streaming from the phone

Asked for on 2026-12-24, and decided the same day: **a small, optional Loopivy phone app** shares the loops. Clips
stored on the TV stay the normal way to use Loopivy.

- The phone app does one job: pair with the TV, choose loops, share them. No library, editing or playback in it.
- Adding clips to the TV still goes through the web page and needs no app.
- A web page cannot share in the background, and other people's file-sharing apps are too much to set up.
- It is a separate APK with its own version check against the TV app, so an old phone app gets a clear message.
- Google's developer verification applies to phones first (see below). The phone app is published without it for now
  (owner, 2027-01-02). Settle it before 1.0.

How it works, decided on 2026-12-30:

- The phone listens (`PhoneServer`), and the TV asks (`PhoneLine`). The TV app has no service of its own that runs all the
  time, so the phone cannot call it. The TV asks every 5 seconds while Loopivy is open. Otherwise it asks when Projectivy
  asks: each minute while the phone is away, every 5 minutes while it is here, and every 20 seconds while the phone makes
  a version that plays. While a video of the phone is the wallpaper, one more question stays open there for up to 4
  minutes. The phone answers it as soon as something changes, and the line breaks when it stops sharing (2026-12-31).
- Each question tells the phone what became of its videos: in the clips, or refused, why, and what the TV would play
  instead. The phone app shows that next to each video.
- The key goes over the network only once, encrypted. The phone page makes it, encrypts it for the TV with the key from
  the QR code, and hands it to the phone app in an `intent:` link that only this app can open. The app asks the user before
  it links, because any website could send such a link. One press does both, so that the browser sees a press of the user.
- The TV remembers where the phone was. When it is not there, the TV looks for `_loopivy._tcp` over mDNS, which the phone
  app registers with Android under the id that its `Shelf` has.
- A folder on the phone has an id, and a video in it that id, a slash and its own. The app only names what the user took
  back (`removed`), so a card that is out or a folder that cannot be read for a moment costs no clip.
- The phone app picks videos with `ACTION_OPEN_DOCUMENT` and folders with `ACTION_OPEN_DOCUMENT_TREE`. Neither needs a
  permission. Android's photo picker looks nicer, but it tells an app a number instead of the name of a video, and that
  would be the name of the clip on the TV. Android can hand an app a converted video instead of the real one, so the app has to say that it takes HEVC
  and HDR (`media_capabilities`).
- Its service is of the type `connectedDevice`. That has no time limit, and may start after a restart of the phone.
  `dataSync` may not.
- While the TV reads a video in order, four parts of 1 MB are on their way at a time. The phone answers them one after the
  other, so it needed no change (2026-12-31).
- What the sources of Media3 and Android say, and a simulation of 40 seconds at 100 Mbit/s over an uneven link of 130
  Mbit/s (2026-12-31). Before, the player stopped 8 times, for 11.5 seconds in all. With four
  questions at a time alone it stopped 10 times, with 16 MB in memory alone once, and with both not at all. Parts of 256
  KB instead of 1 MB were worse: 5 times.
- Measured between the owner's phone and TV (2026-12-31, both on 5 GHz, 15 seconds each): one part at a time 93 Mbit/s,
  four parts of 1 MB at a time 198, eight or sixteen of 256 KB 194, and two connections with four parts each 212. Four
  parts for 90 seconds came to 195 Mbit/s, never under 175 in a second, and without a silence of over 0.1 seconds. So
  four parts on one connection stay.
- Whether the Wi-Fi is fast enough (2027-01-02): only a video without room for a copy needs that. Another clip plays until a
  copy is there, however long that takes. The TV reads up to 33 MB of the video in order, for 3 seconds at most, and leaves
  out the first part, because the connection opens for it. One measurement counts for 30 seconds. The Wi-Fi has to bring 1.5
  times the average of the video: in the simulation above, 1.3 times was not quite enough. A video in 4K HEVC at 60 pictures
  per second, as the owner's phone films it, needs some 70 Mbit/s, so 105 on the Wi-Fi.
  - When a new video is too much for it, the phone hears both numbers and what to make: the best H.264 version that has
    room for a copy or is slow enough for the Wi-Fi. The first wish counts, so a bad moment of the Wi-Fi can cost quality.
    "Take back" in the phone app and choosing the video again measures anew.
  - The owner allowed the version without a press for this too (2027-01-02), if the user can see why. So the phone keeps the
    reason with the version, and shows it as long as there is one. The list on the TV does not say it.
  - When the Wi-Fi gets too slow for the wallpaper later, the phone makes nothing. Another clip plays, the list on the TV
    says why, and the next try comes after 5 minutes.
- Not taken: a rolling window on the disk writes some 45 GB an hour, which wears out the storage of a TV. A Wi-Fi lock
  does nothing on Android 14 and newer when the screen is off or the app is not in front. A version with a lower bitrate
  only makes sense when the Wi-Fi turns out to be too slow.
- After 5 seconds without a part, the phone counts as away and another clip plays.
- A version that plays (2026-12-31): with its reason, the TV says which H.264 it would play instead (`Wish`), and the phone
  makes that one, one video after the other. Until it is ready the phone offers the video as it is, which the TV refuses,
  and then the version under the same id, with a size and a date of its own. So the TV looks again by itself.
  - Only the first wish for a video counts, so that versions do not go in a circle.
  - The versions are in the app's own folder. One goes with its video, when the user deletes the clip on the TV or links
    another TV, and when the video changes. While a folder cannot be read for a moment, they stay.
  - At least 500 MB stay free on the phone. After three tries it gives up, until the user presses "Share again". A try
    counts from its start, so that a video which brings the app down does not do so at every start.
  - The phone does not stay awake for this on its own, only for the questions of the TV. While it makes one, the TV asks
    every 20 seconds at most, and otherwise leaves it in peace.
- On Android 17 the phone needs `ACCESS_LOCAL_NETWORK` to be reached at all, also when the TV starts it.

## Android developer verification

Checked 2026-12-23 at <https://developer.android.com/developer-verification>. Check again before the first public APK.
Checked again 2027-01-02: for the rest of the world the page now says 2027, without a month. It does not mention TVs.

- The worldwide rollout starts in January 2027 and reaches all install sources on Google-certified devices over the
  following months.
- **TVs are not settled.** For the first countries, Google says it enforces the rule on phones and tablets only, and it
  advises registering apps for every kind of device. No date is given for TVs.
- Installing with ADB stays as it is.
- Where the rule applies, an unregistered app installs or updates only through ADB or a longer "advanced" install. That
  would also stop the in-app updater.
- Registering ties the application id to the signing key. Losing the key means losing the registration.

| Account | Cost | Needs | Reach |
|---|---|---|---|
| Limited | Free | No identity document | 50 devices |
| **Full** | $25 | Legal name and address with a government identity document, an email address and a phone number confirmed by code | Unlimited |

A limited account can become a full one, not the other way round. Google's guide for full accounts also mentions proof
of address.

Order: create the release key and back it up, open the account, then register `io.github.valeng.loopivy` with an APK
signed by that key. The owner does the account steps.
