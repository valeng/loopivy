# Third-party licences

Update this file in the same commit that adds or removes a dependency.

## In the app

| Library | Licence |
|---|---|
| Projectivy wallpaper provider API, by spocky, vendored unchanged in `vendor/projectivy-api` | [Apache-2.0](vendor/projectivy-api/LICENSE) |
| AndroidX: Activity, Annotation, Core, Compose, TV Material and the AndroidX libraries they bring in | Apache-2.0 |
| Kotlin standard library, kotlinx.coroutines, kotlinx.serialization, JetBrains annotations | Apache-2.0 |
| AndroidX Media3, cuts clips | Apache-2.0 |
| [x264](https://code.videolan.org/videolan/x264), the H.264 encoder for an exact start and for versions that play, also in the phone app, from commit `31e19f92f00c7003fa115047ce50978bc98c3a0d`, vendored unchanged in `vendor/x264` | [GPL-2.0-or-later](vendor/x264/COPYING), used here as GPL-3.0 |
| Guava, which Media3 brings in | Apache-2.0 |
| [desugar_jdk_libs](https://github.com/google/desugar_jdk_libs) 2.1.5, newer parts of Java for old versions of Android | GPL-2.0 with the Classpath Exception |
| JSpecify | Apache-2.0 |
| ZXing core, draws the QR code | Apache-2.0 |
| [smbj](https://github.com/hierynomus/smbj) 0.15.0 and its asn-one, read shared folders on the home network | Apache-2.0 |
| MBassador and SLF4J, which smbj brings in | MIT |
| Bouncy Castle, which smbj brings in | [Bouncy Castle Licence](https://www.bouncycastle.org/licence.html), the text of the MIT licence |

The word "Loopivy" in the TV banner is drawn with the Inter typeface (SIL Open Font License 1.1). The font itself
is not in the app.

## In the optional part for YouTube links

Separate programs in `source-youtube`, unchanged. `loopivy.apk` does not hold them.

| Program | Licence |
|---|---|
| [youtubedl-android](https://github.com/yausername/youtubedl-android) 0.18.1, whose package of Python and QuickJS is used, without its code | GPL-3.0 |
| [yt-dlp](https://github.com/yt-dlp/yt-dlp) 2026.12.12 | Unlicense |
| [yt-dlp-ejs](https://github.com/yt-dlp/ejs) 0.9.0 | Unlicense, with parts under MIT and ISC |
| [CPython](https://www.python.org) 3.12.11, as built by [Termux](https://github.com/termux/termux-packages) | PSF-2.0 |
| [QuickJS](https://bellard.org/quickjs/) 2025-04-26 | MIT |
| Mutagen 1.47.0 | GPL-2.0-or-later, used here as GPL-3.0 |
| PyCryptodomex 3.23.0 | BSD-2-Clause and public domain |
| GNU Readline and GDBM, which Termux's Python brings along | GPL-3.0-or-later |
| OpenSSL 3.5.2 | Apache-2.0 |
| SQLite, xz, bzip2, zlib, libffi, Expat, ncurses, libcrypt | Public domain, 0BSD, bzip2, Zlib, MIT, MIT, X11, and BSD |
| LLVM's libc++ | Apache-2.0 with exceptions |
| Mozilla's list of certificate authorities | MPL-2.0 |

## Only used to build and test

| Tool | Licence |
|---|---|
| Gradle and its wrapper, Android Gradle plugin, Kotlin Gradle plugins | Apache-2.0 |
| detekt | Apache-2.0 |
| PMD (CPD, the duplicate-code finder) | BSD-style |
| PIT and its Gradle plugin | Apache-2.0 |
| Android NDK, compiles x264 | Its own [terms](https://developer.android.com/studio/terms), and LLVM's Apache-2.0 with exceptions |
| JUnit 4 | EPL-1.0 |
| Hamcrest | BSD-3-Clause |
| Robolectric | MIT |
| AndroidX Test | Apache-2.0 |

## Only in the pictures of the README

The pictures in `docs/images` show example clips. They are not in the app, and the GPL of Loopivy does not cover them.

| Clips | Source | Licence |
|---|---|---|
| Beach at dusk, Northern lights, Misty forest, Fireplace, Swiss Alps, Sunset at sea, City at night, Waterfall, Sunflowers, Starry sky, Rainy window | [Mixkit](https://mixkit.co/free-stock-video/), videos 1087, 4038, 28342, 1242, 4283, 4119, 3223, 2213, 4881, 1610 and 2846 | [Mixkit Stock Video Free License](https://mixkit.co/license/#videoFree) |
| River | [hhoppe/data](https://github.com/hhoppe/data), by Hugues Hoppe | CC0 1.0 |

## Only read by Claude while developing

Skills copied unchanged into `.claude/skills`, each with its licence file. They are not in the app.

| Skill | Source and commit | Licence |
|---|---|---|
| `leanback-to-compose-tv-migration`, `android-permissions-security`, `android-intent-security`, `jetpack-compose-performance` | [android/skills](https://github.com/android/skills), by Google, `8e780adf75c24cefcd8d0f239c4b9cd0a4227724` | Apache-2.0 |
| `systematic-debugging`, `verification-before-completion` | [obra/superpowers](https://github.com/obra/superpowers), by Jesse Vincent, `522986dabe61efd8bee711a6ffe30df679cf6195` | MIT |

The Android SDK has its own [terms](https://developer.android.com/studio/terms). It is not in this repository.
