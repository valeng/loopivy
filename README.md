# Loopivy

Turns short videos into moving wallpapers for Projectivy Launcher on your TV.

https://github.com/user-attachments/assets/29449e91-fc6b-4ead-8da2-84f952917276

> **Early development.** You can add clips from a phone, a link or a shared folder, and choose one as the wallpaper, let
> several take turns, or give them a schedule. This is confirmed on [one Google TV](docs/DEVICES.md) so far. See the
> [roadmap](docs/ROADMAP.md).
>
> [Does it work on your TV?](#does-it-work-on-your-tv) Please tell us.

## What it does

**From your phone, with no app:** scan the code on the TV, then send videos, paste a link, trim and make playlists.

![Three screens of the phone page: adding clips, trimming one by touch, and choosing the clips of a playlist](docs/images/phone.jpg)

| | |
|---|---|
| ![Your clips on the TV, ten in view, with Northern lights as the wallpaper](docs/images/clips.jpg) | ![A playlist on the TV, with two clips chosen in their order](docs/images/playlist.jpg) |
| **Your clips.** Press OK on one, and it is your wallpaper. | **Playlists.** Several clips take turns, in order or at random. |
| ![Schedules on the TV: while idle, while something plays, at the weekend, and by time and month](docs/images/schedules.jpg) | ![A shared folder on the home network, with a preview of a video](docs/images/network.jpg) |
| **Schedules.** By time, day and month, or by what happens on the TV. | **Shared folders.** Copy videos from a computer or NAS at home. |
| ![Storage on the TV, with the largest clips first and a button to make one smaller](docs/images/storage.jpg) | ![The question before a clip is deleted, with Keep it selected](docs/images/delete.jpg) |
| **Storage.** See what takes space, and make a clip smaller. | **Nothing is deleted without asking.** |

The pictures show version 0.7.1 with example clips.

## What you need

- [Projectivy Launcher](https://projectivylauncher.com) **with Premium**. Projectivy needs Premium to use
  wallpapers from other apps.
- Android 6.0 or newer, on Android TV, Google TV, Fire TV with Fire OS 6 or newer, an Android projector or a TV box.
- Fire TV sticks with Vega OS cannot run Android apps, so Loopivy does not work on them.

## Install

These steps use [Downloader by AFTVnews](https://www.aftvnews.com/downloader/), a free app from the TV's own app store.
Menu names differ a little between brands. The number in the steps stands for
`github.com/valeng/loopivy/releases/latest/download/loopivy.apk`, which works in Downloader too.

### Android TV and Google TV

1. In Settings → System → About, press OK on **Android TV OS build** seven times. Some devices do not need this step.
2. Install **Downloader by AFTVnews** from the Play Store.
3. In Downloader, enter the number **1838996**. It always gets the newest Loopivy.
4. When the TV refuses to install it, choose **Settings** and allow Downloader. Then go back and choose **Install**.
5. Open Loopivy and follow the steps on the screen.

### Fire TV

1. In Settings → My Fire TV (or Device & Software) → About, press OK on the device name seven times.
2. Install **Downloader** from the Appstore.
3. Go back to My Fire TV → Developer options → **Install unknown apps**, and turn on Downloader.
4. In Downloader, enter the number **1838996**, then choose **Install**. It always gets the newest Loopivy.
5. Open Loopivy and follow the steps on the screen.

### Projectors and TV boxes without an app store

Download [loopivy.apk](https://github.com/valeng/loopivy/releases/latest/download/loopivy.apk) on a computer, copy it to a
USB drive, and open it with the file manager on the device.

### Update

From version 0.2.0 on, choose **Update** under your clips. Loopivy looks on GitHub, says in short what is new, checks what
it downloads, and then Android asks before anything is installed. The first time, Android also wants you to allow Loopivy
to install apps, and the screen shows how.

From version 0.7.2 on, Loopivy asks once whether it should tell you about new versions. After a yes it looks on GitHub once
a day and shows a notification with what is new. It never installs anything by itself. You can turn this on and off under
**Update**.

The notification is behind the icon next to Projectivy's clock. Projectivy can only show it when it may read notifications:
in the settings of the TV, open Apps → Special app access → Notification access, and turn on Projectivy Launcher. Some TVs
name this differently or leave it out. Google TV's own list does not show notifications of apps like Loopivy.

You can also install the new version over the old one in the same way as the first time. Either way your clips stay. Do not
uninstall Loopivy first: that deletes them.

## Does it work on your TV?

[Tell us](https://github.com/valeng/loopivy/issues/new), also when all is well: the TV or box, its Android or Fire OS
version, the Projectivy version, and what worked or did not. “Report a problem” at the bottom of the phone page fills in
most of that for you.

## Special requests

All of Loopivy is free. For a special request, or an app of your own, see my
[services on Ko-fi](https://ko-fi.com/valeng1/commissions).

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

No analytics, no accounts, no developer server. Clips stay on the TV. A schedule can be for some of the apps on your
TV. For that, Loopivy reads their names. It sends them to your phone when you choose apps or change such a schedule on the
phone page. For “Add from USB”, Android asks whether Loopivy may read videos. Loopivy uses that only for the drive you
open and the videos that you play from it, and never changes them. Only when you ask for a version that plays does it
write to the drive, into a folder of its own, `Android/data/io.github.valeng.loopivy`. “Add from network” asks your home network who shares folders. It reads only the shared
folders of the computer that you choose, on your home network only, and changes nothing there. When you use it on the
phone page, the TV also sends your phone the names of the computers that it finds, and of the folders and videos that you
open there. The TV
remembers its address, and your user name and password, encrypted, until you choose “Forget this one”. When you paste a
link, the TV gets the video straight from that website. It asks GitHub for the newest version when you press “Update”, and
once a day if you said yes to that. It asks for the part that reads YouTube links only when you paste such a link without
having it. Like every website, GitHub then sees your internet address, and the model and Android version of the TV, which
Android adds. It learns nothing about your clips. Once you have the part for YouTube links and have agreed to its notice, opening “Add from phone” also makes the TV ask
YouTube for a free film, without downloading it, so that it is ready for your links. “Report a problem” on the phone page
shows what it fills in, without the names or links of your clips. Your phone passes that to GitHub only when you press
“Write it on GitHub”, and it becomes public only when you submit it there. The page
for adding clips is served by the TV itself, on your home network only, to one phone at a time and only while its screen is open. That connection is not
encrypted, so use it on a network you trust. The one exception is a user name and password for a computer: the phone
encrypts them with a key from the QR code, which is never sent, so nobody who listens on your Wi-Fi can read them.

## Credits

- The Projectivy plugin API is by [spocky](https://github.com/spocky/projectivy-plugin-wallpaper-provider)
  (Apache-2.0).
- The idea was inspired by [projectivy-video-wallpaper](https://github.com/VideoWallpaperPL/projectivy-video-wallpaper).
  Loopivy shares no code with it.
- The example clips in the pictures are from [Mixkit](https://mixkit.co) and
  [Hugues Hoppe](https://github.com/hhoppe/data). They are not part of the app.

## Licence

Loopivy is free software under the [GNU GPL, version 3 only](LICENSE).

Loopivy is an unofficial app. It is not affiliated with or endorsed by Projectivy, Google or YouTube.
Other libraries and their licences are listed in [THIRD_PARTY_LICENSES.md](THIRD_PARTY_LICENSES.md).
