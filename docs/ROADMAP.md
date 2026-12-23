# Roadmap to 1.0.0

Each version ends in something to try on the TV. Order follows the priorities in `CLAUDE.md`. A step is done
when its tests pass **and** the TV check is confirmed.

## Decisions waiting for the owner

| Decision | Needed before | Recommendation |
|---|---|---|
| Making the repo public | 0.2 (updater) | Public. The updater cannot read releases from a private repo without a secret inside the app |
| Permission to install apps (`REQUEST_INSTALL_PACKAGES`) | 0.2 (updater) | Yes. An updater cannot work without it |
| Android developer verification | The first public APK | Full account, $25. See below |

## 0.0 Skeleton (now)

- [x] Build, module layout, pinned dependencies, quality gates and CI scripts
- [x] Projectivy plugin service that refuses other callers
- [x] First-start setup screen
- [ ] TV check: installs, setup screen works with the remote, Projectivy lists Loopivy
- [ ] Compose 1.13 and newer needs Android 7. Stay on 1.12 while Projectivy supports Android 6, and look again at 0.9

## 0.1 A clip plays

- [ ] Library: versioned store, safe import (temporary file, verify, rename), never delete without asking
- [ ] Check the TV's decoders at import and say plainly when a clip cannot play
- [ ] Phone page: QR code with a one-time code, upload a video, progress and cancel
- [ ] Library screen: see clips, choose one, delete with a question
- [ ] Serve the chosen clip to Projectivy and announce changes
- [ ] Release signing key, `release.yml`, first library-format sample for the upgrade test

## 0.2 Updates and links

- [ ] **Update inside the app**: checks GitHub Releases when the user presses the button; downloads, checks the
      SHA-256 and the signing certificate, then opens Android's own install prompt. Never silent. The library
      stays as it was
- [ ] Direct video links, pasted on the phone page
- [ ] Trim by touch on the phone page, snapping to keyframes so nothing is re-encoded

## 0.3 Smaller and better video

- [ ] Choose the best codec per TV from the table in [ENCODING.md](ENCODING.md)
- [ ] Offer to shrink a clip that is too big or cannot play, and show the size before and after
- [ ] Storage screen: what each clip takes, and what to remove when space is low

## 0.4 YouTube links from the phone

- [ ] Optional module `source-youtube`; the app builds and works without it
- [ ] Paste a YouTube link on the phone page, pick the part to keep, watch progress on both screens
- [ ] One-time notice about rights; a download starts only on the user's press
- [ ] Clear message when YouTube changes and the import breaks, with a link to the updater

This comes after the updater on purpose. YouTube imports break often, and fixes must reach TVs quickly.

## 0.5 More ways in

- [ ] USB drives, without the system file picker
- [ ] Network folders

## 0.6 Playlists and schedules

- [ ] Several clips, in order or shuffled
- [ ] By time of day, weekday and season
- [ ] By Projectivy event: idle, now playing, focused app

## 0.7 Clean loops

- [ ] Suggest a loop point and preview the seam
- [ ] Optional crossfade (re-encodes)

## 0.8 Backup and restore

- [ ] The whole library in one file, to USB or the phone, and back

## 0.9 Hardening

- [ ] Reports in [DEVICES.md](DEVICES.md) from an Android TV or Google TV, a Fire TV, and a projector or box
- [ ] Memory and speed on a 1 GB device
- [ ] Projectivy's minimum Android version checked again
- [ ] Install steps for Android TV and Fire TV

## 1.0.0 Stable

- [ ] Nothing open that loses a clip, and every TV check confirmed

## Ideas, not promised

Add new ones here first; they move up when they get a version.

- Buttons that also work with an air-mouse remote, common on TV boxes (TV Material buttons only take keys)
- Pause heavy clips on weak devices
- Loopivy's own dimming or colour filter for text that is hard to read over a clip
- More languages

## Decided

- 2026-12-23: application id `io.github.valeng.loopivy`.
- 2026-12-23: licence GPL-3.0-only, so the maintained YouTube library can be used.
- 2026-12-23: permissions for the phone page: `INTERNET` and, on Android 17 and newer, `ACCESS_LOCAL_NETWORK`. Android
  asks the user for the second one, so request it when the phone page opens, and explain what to do after a refusal.

## Android developer verification

Checked 2026-12-23 at <https://developer.android.com/developer-verification>. Check again before the first public APK.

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
