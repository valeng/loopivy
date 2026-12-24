# Changelog

The format follows [Keep a Changelog](https://keepachangelog.com/en/1.1.0/), and versions follow
[Semantic Versioning](https://semver.org/). A released version gets a dated heading.

## [Unreleased]

### Added
- Add clips from the phone: scan the code on the TV, choose videos on the page that opens, and watch the progress on
  both screens. No app is needed on the phone. The code works once, and the page is open only while the TV shows it.
- A screen with your clips: choose the wallpaper, or delete a clip after a question. The first clip plays by itself.
- Projectivy plays the chosen clip, and hears at once when you choose another.
- Projectivy lists Loopivy as a wallpaper source. With no clips yet, it leaves the current wallpaper alone.
- A setup screen that checks for Projectivy and shows the steps to choose Loopivy.
- A clip library that keeps its clips when an import fails, is cancelled or the power goes.
- A check that refuses a clip this TV cannot play and says why: the codec, its form, HDR, the size or the speed.

### Fixed
- A deleted clip could stay as the wallpaper for up to an hour. Projectivy now asks again after half a minute.
