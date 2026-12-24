# Loopivy

Turns short videos into moving wallpapers for Projectivy Launcher on your TV.

> **Early development.** You can add clips from a phone and choose one as the wallpaper. This is confirmed on
> [one Google TV](docs/DEVICES.md) so far. See the [roadmap](docs/ROADMAP.md).

## What you need

- [Projectivy Launcher](https://projectivylauncher.com) **with Premium**. Projectivy needs Premium to use
  wallpapers from other apps.
- Android 6.0 or newer, on Android TV, Google TV, Fire TV with Fire OS 6 or newer, an Android projector or a TV box.
- Fire TV sticks with Vega OS cannot run Android apps, so Loopivy does not work on them.

## Install

There is no release yet. Steps for Android TV and Fire TV will come with the first one.

## If something looks wrong

**Vertical stripes in smooth areas such as the sky:** they can come from the shadow that Projectivy draws over every
wallpaper. In Projectivy, open Settings → Appearance → Wallpaper and lower **Shadows overlay opacity**.

## Build it yourself

You need Linux with a JDK, version 17 or newer. The recorded dependency hashes cover Linux only.

```sh
scripts/setup_env.sh                                 # checks the tools, shows the Android SDK licence
scripts/setup_env.sh --accept-android-sdk-licence    # installs the pinned SDK packages
scripts/ci.sh                                        # all checks, and the debug APK
```

The APK ends up in `app/build/outputs/apk/debug/`.

## Privacy

No analytics, no accounts, no developer server. Clips stay on the TV. The page for adding clips is served by the TV
itself, on your home network only, to one phone at a time and only while its screen is open. That connection is not
encrypted, so use it on a network you trust.

## Credits

- The Projectivy plugin API is by [spocky](https://github.com/spocky/projectivy-plugin-wallpaper-provider)
  (Apache-2.0).
- The idea was inspired by [projectivy-video-wallpaper](https://github.com/VideoWallpaperPL/projectivy-video-wallpaper).
  Loopivy shares no code with it.

## Licence

Loopivy is free software under the [GNU GPL, version 3 only](LICENSE).

Loopivy is an unofficial app. It is not affiliated with or endorsed by Projectivy, Google or YouTube.
Other libraries and their licences are listed in [THIRD_PARTY_LICENSES.md](THIRD_PARTY_LICENSES.md).
