# Which language to write Loopivy in

Decided 2026-12-23: **Kotlin for everything, with no native code until a measurement asks for it.**

## What the app really does

Loopivy spends almost no processor time of its own. Projectivy plays the wallpaper, the TV's video chip
decodes it, and Loopivy copies files, keeps a list and draws a few screens. The heavy step, re-encoding,
runs on the video chip through Android's `MediaCodec`, whichever language calls it.

So the language decides three things: how reliably Loopivy talks to Android, how much memory and storage it
takes, and how much can be tested without a TV. Raw speed is not one of them.

## Options

| | Projectivy plugin service | Speed for this work | Size and memory | Tests without a TV | Verdict |
|---|---|---|---|---|---|
| **Kotlin** | Direct; the plugin API is Kotlin | Same video chip, compiled code | Small, no extra runtime | JVM tests, Robolectric, mutation tests | **Chosen** |
| Java | Direct | Same as Kotlin | Smallest | Same | Works, but null errors are found at run time, and Compose for TV needs Kotlin |
| C++ or Rust | Needs a Kotlin layer anyway | Faster only for work on the processor | One library per processor type | Harder; a crash takes the app down | Only for a measured hot spot |
| Flutter (Dart) | Needs a Kotlin plugin | Same video chip | Ships its own engine | Good for screens, not for the service | Rejected: more to load on 1 GB of RAM |
| React Native, web view | Needs a Kotlin plugin | Slower screens | Ships or needs a JavaScript engine | Weak for the service | Rejected: old web views on many boxes |

The size and speed remarks are engineering judgement. They have not been measured on a TV.

## Why Kotlin is the reliable choice

- The Projectivy API is Kotlin and AIDL. No bridge means one less thing that can fail inside the launcher.
- The compiler rejects most null errors and unhandled cases before the app runs.
- `core` has no Android in it, so its rules run as ordinary JVM tests and take mutation testing.
- Coroutines make a cancelled import simple to clean up, which rule 1 (never lose a clip) depends on.

## What keeps it fast on weak devices

- `getWallpapers()` reads local state only.
- R8 shrinks the release build.
- Copy streams instead of re-encoding whenever the clip already plays on the TV.
- Load thumbnails at the size shown, a page at a time.

## When to look again

Native code earns its place only if a feature is too slow on a real 1 GB device after using the video chip.
The likely candidate is a crossfade at the loop point. `MediaCodec` with OpenGL comes first; if that fails,
the native part must ship for 32-bit and 64-bit ARM and x86.
