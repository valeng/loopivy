# Changelog

The format follows [Keep a Changelog](https://keepachangelog.com/en/1.1.0/), and versions follow
[Semantic Versioning](https://semver.org/). A released version gets a dated heading.

## [Unreleased]

### Added
- Videos on a USB drive can play straight from it, without a copy on the TV. After you choose a video under “Add from USB”,
  Loopivy asks whether to copy it or to play it from the drive. Such a clip works like any other, also in playlists and
  schedules. When the drive is away, a clip on the TV plays, and nothing leaves your clips. Loopivy never changes your
  videos on the drive. When you delete such a clip, its video stays there.
- A video on a USB drive that your TV cannot play as it is can get a version that plays, on the drive itself. It takes no
  storage on the TV, and your video stays as it is. Loopivy makes it only when you ask for it, in a folder of its own on
  the drive. It goes when you delete its clip, or when you remove Loopivy from the TV while the drive is plugged in.
- Videos in a shared folder can play straight from the computer or network drive, without a copy in your clips. After you
  choose a video under “Add from network”, on the TV or on your phone, Loopivy asks whether to copy it or to play it from
  the computer. While the computer is off or asleep, a clip on the TV plays, and nothing leaves your clips. Loopivy only
  reads there.
- A video from a computer or the phone plays as smoothly as one on the TV. Loopivy fetches a temporary copy first, and a
  clip on the TV plays until the copy is there. In a playlist, each of them gets its copy. All copies together take at
  most a quarter of the free storage, and never more than 2 GB. They leave by themselves when a clip needs the room. A
  video that is too large plays straight from the network, on Android 8 and newer. Loopivy keeps its next seconds in
  memory, so that a short pause of the Wi-Fi does not stop the picture, and gets its start before it begins.
- Videos from some phones, at 60.02 frames per second, are just too fast for some TVs. They can play straight from a
  computer or a USB drive too, because Loopivy slows them down by that tiny bit on their way. The video itself stays as it
  is. From a USB drive, this needs Android 8 or newer.

- A small, optional app for Android phones lets your TV play videos straight from the phone, in full quality and without a
  copy in your clips. Choose single videos or whole folders in it, and they appear on the TV by themselves. Take one back,
  and it leaves the TV too. The app shows what became of each, shares in the background until you stop it, and goes on after
  a restart of the phone. If you allow it, a notification says that sharing is on, with a button to stop it. “Hide the
  notification” in the app takes you to where you turn it off, and sharing goes on. Adding clips from the phone still
  needs no app.
- A video on your phone that your TV cannot play as it is gets a version that plays, without another press. The phone app
  makes it in the background and keeps it, and your video stays as it is. The app shows how far it is, and how much room
  the version takes on the phone, and why there is one. It goes when you take the video back or delete its clip on the TV.
  A video in HDR gets none, because its colours would come out wrong.
- A video from your phone plays straight over the Wi-Fi only when the Wi-Fi is fast enough for it. That matters for long
  videos in 4K that are too large for a temporary copy. Loopivy measures the Wi-Fi between the phone and the TV, and the
  phone makes a smaller version when it is too slow. The phone app says why, with what the Wi-Fi brings and what the video
  needs. When the Wi-Fi gets too slow later, another clip plays, and Loopivy tries again every few minutes.
- “Play from this phone” on the phone page gets that app and links it with the TV. “Forget the phone app” under “Add from
  phone” on the TV, and “Forget this TV” in the app, end the link. Your clips stay then, and wait.

### Changed
- “Manage” takes the place of “Storage” and “Delete”. It shows all your clips, also those that play from a USB drive, a
  computer or the phone, with where each one is and what it takes. Choose one, several or all to delete, or make a big one
  smaller. It opens on the clip that you were on.
- The pictures of your clips are there at once when you come back from another screen. Until now the TV made all of them
  again each time.
- “Your clips” makes the pictures that you see first, and then the others. Until now it started with the first clip, so
  further down they stayed black for a while after Loopivy started.
- The list of clips has a new format, 6. With the first change, Loopivy keeps the list as the old version left it.

### Fixed
- A clip in any row can be deleted. Until now the button could only be reached from the last row.
- When you delete your wallpaper, another clip takes its place. Until now nothing was chosen then, and Projectivy could
  show black.
- “Your clips” always opens with your wallpaper in sight. One further down, most of all in the last row, could be out of
  sight, and “down” on the remote then did nothing.
- The list of times in a schedule opens with the chosen time in sight, also late in the day.

## [0.7.2] - 2026-12-30

### Added
- A notification next to Projectivy’s clock when there is a new version of Loopivy, with what is new in short. Press it to
  open “Update”. Loopivy asks once whether you want this. After a yes it looks on GitHub once a day, and never installs
  anything by itself. You can turn it on and off under “Update”. When Projectivy may not read notifications yet, Loopivy
  says how to allow it.
- “Your clips” says next to the version when a newer one is ready.
- “Update” now says in short what is new in the version that it found.

## [0.7.1] - 2026-12-29

### Fixed
- Your clips, playlists and schedules now survive a damaged list. Loopivy keeps a second copy of it and uses that by
  itself. Until now it could only say that the list was damaged.
- A new list is read back before it replaces the old one, so one that the TV stored only partly can no longer do that.
- When a later version changes how the list is stored, the old one is kept as it was.

## [0.7.0] - 2026-12-29

### Added
- Playlists: several clips take turns as your wallpaper. Choose “Playlists” under the clips, press OK on the clips you
  want, and then “Make wallpaper”. They play in the order that you chose or at random, where every clip plays once before
  any repeats. Projectivy decides when the next one comes: after “Update delay” in its wallpaper settings, or at the end
  of a video, but not sooner than half a minute. Making a single clip your wallpaper ends the playlist and keeps it for
  later.
- Schedules: other clips and playlists are your wallpaper at certain times, and the rest of the time you see the wallpaper
  that you chose. Choose “Schedules” under the clips, and then what plays, from when until when, on which days and in which
  months. Several clips and playlists take turns in the order that you chose. When two schedules fit, the upper one in the
  list decides. A night counts as the day on which it began. Projectivy decides when it looks: after “Update delay” in its
  wallpaper settings, or at the end of a video.
- A schedule can also wait for something to happen on the TV: nobody has used the remote for some minutes, music or a video
  plays, or the remote is on one of the apps that you chose. The wallpaper changes at once, and goes back when it is over.
  Together with times, days and months, both have to fit.
- Playlists on the phone page too: tap the clips in and out, give the playlist a name and make it your wallpaper. The TV and
  the phone change the same playlists.
- Schedules on the phone page too, where a schedule can begin and end at any minute.
- The phone page can set what a schedule waits for too, also the apps: the TV sends it their names.
- The phone page says what is your wallpaper now because of a schedule, and what is when no schedule is on.

### Changed
- “Your clips” shows two rows of five clips on the TV, and the others come up when you go down. The clips are a little
  larger too.
- The version of Loopivy is in the top right corner of “Your clips” now, to make room for the new buttons.
- The list of clips on the TV has a new format, which also holds playlists and schedules. Your clips and your wallpaper
  stay as they are. An older Loopivy cannot open the new list.

## [0.6.0] - 2026-12-28

### Added
- Add clips from a USB drive or a memory card. Loopivy lists the drive itself, so it works on TVs without a file picker:
  open a folder, press OK on a video, and it is copied to the TV. The drive is only read. The first time, Android asks
  whether Loopivy may read videos.
- Add clips from the shared folders of a computer, a network drive or a router (SMB 2 and 3). The TV finds Windows PCs,
  Macs and most network drives by itself, and you can type the address of any other. Choose one, sign in if it asks,
  open a folder and press OK on a video. Loopivy only reads, and only on the home network. It
  remembers the computer, and your user name and password, encrypted, until you choose “Forget this one”. When the
  computer does not answer, “Help with shared folders” on the phone page has the steps for Windows, a firewall and a VPN.
- A picture of the video that the remote is on, also in a shared folder. The TV reads only a small part of the video for it.
- “Report a problem” at the bottom of the phone page, also when the phone cannot connect. It opens a new report on GitHub
  with the versions, the TV, the browser and the errors on the page filled in, and shows them first. You need a GitHub
  account, and nothing is reported until you submit it there.
- “Add from network” on the phone page too: choose a computer that the TV knows or finds, or type its address, open a
  folder and tap a video. The TV
  copies it straight from the computer, so nothing goes through the phone.
- Type the user name and the password for a computer on the phone. It encrypts them for your TV.
- How full the TV is, on the phone page: your clips, everything else and what is free, as in Storage on the TV.
- “Order by name” in Storage on the TV, and back to “Order by size”.

### Changed
- The QR code on the TV also gives your phone a key, for encrypting what only your TV may read. A phone that was linked
  before scans the code once more for that: choose “Connect another phone” on the TV.
- “Add from phone” under the clips is now behind “Add a clip”, next to “Add from USB” and “Add from
  network”.

### Fixed
- After an update of Loopivy on the TV, a phone page that was still open kept showing the old version. It now loads the
  new one by itself.
- After a video arrived from the phone, the TV hung up without an answer. The phone page asked again and showed the right
  result, so it only cost a moment.

## [0.5.0] - 2026-12-28

### Added
- Type the start and the end of a clip on the phone page, in minutes and seconds. In a long video that is much more exact
  than a finger. It works in Trim and when you choose the part of a YouTube video. Without “Exact start”, a clip starts at
  the mark nearest to the time you typed, and “Exact start” then takes your time as it is.
- The version of Loopivy in the bottom right corner of “Your clips”.

### Changed
- The name “Loopivy” stands next to the icon at the top of the screens on the TV, before the title of the screen.

### Fixed
- “GitHub gave no usable answer about updates” came at random, also when there was an update: at times GitHub does not say
  how large its answer is, and Loopivy refused such an answer. Until you have this version, “Try again” often helps.

## [0.4.1] - 2026-12-28

### Changed
- YouTube links are found much sooner: in about 5 seconds instead of 18 on a Chromecast with Google TV. The slow part,
  up to two minutes, now starts when you open “Add from phone”, and is done once for all links. For that, the TV asks
  YouTube for a free film, but only after you agreed to use YouTube.

## [0.4.0] - 2026-12-28

### Added
- Paste a link to a YouTube video on the phone page, and the TV looks for it. You choose how sharp it should be, up to
  the most that your TV plays, such as 4K, and see how much room each version takes. Trim opens by itself afterwards.
  Only for videos that are yours or that you may download: a notice says so first.
  Needs Android 7 or newer.
- Choose the part of a YouTube video before the TV gets it, with small pictures from the video. The TV gets only that
  part and a few seconds around it, so even a part of a long film in 4K takes seconds and little room.
- The first YouTube link offers an extra part of Loopivy of about 17 MB. An update brings it along.
- When YouTube does not give a video, Loopivy says why, and the phone page shows how to save your own video from YouTube.

### Fixed
- A long clip name scrolls on the TV, and is shown whole before you delete the clip. In narrow places its end stays, so
  that parts of one clip can be told apart.

## [0.3.0] - 2026-12-27

### Added
- HDR clips, in HDR10, HLG or Dolby Vision, on a TV whose decoder and screen both show that kind. On any other TV,
  Loopivy still refuses them and names the kind.
- Dolby Vision clips from a phone also play on a TV without Dolby Vision, as the HLG or HDR10 video that is in them.
  Nothing is made anew, so the picture stays as it was, and both screens tell you.
- “Make it smaller” in Storage, for one clip that takes a lot of room. The TV makes a new version of at most 1080p without
  sound, and shows the size before and after. Both stay until you choose to delete the large one; the small one then
  takes its place, also as your wallpaper. Only offered when it saves at least a quarter.
- “Make it play here”, after “Add from phone”. When your TV cannot play a video as it is, because it is too large, too fast
  or in a form that the TV does not know, Loopivy can often make a version that does play. You decide, and the video waits
  on the TV until you leave that screen. Where your TV can play it, you can keep 4K instead of 1080p. Not for HDR.
- “Exact start” when you trim a clip on the phone page. The new clip starts right where you choose, also when the video
  can only be cut at a few places. The TV then makes that part again, which takes longer and costs a little quality.
  Only offered when your TV can play the result.
- The phone page says which kinds of video your TV plays best, and up to what size and speed.
- The trim screen marks the places where a clip can start without that.
- The TV's own log says how a video was made anew, or why it failed, for a bug report.

### Fixed
- A button that has the remote on it is always white. After “Start”, for example, “Cancel” stayed dark on a TV.
- In Storage, “right” from a clip you ticked goes to “Delete”. On a TV it went to “Back to your clips”.

## [0.2.0] - 2026-12-26

### Added
- “Update” under your clips gets the newest Loopivy from GitHub, and only when you press it. The download is checked
  against its published checksum and Loopivy's own signature, and then Android asks before it installs. Your clips stay
  as they are, and a failed or cancelled update changes nothing. The screen shows how to allow it on each kind of TV.

## [0.1.1] - 2026-12-25

### Fixed
- 4K clips had a black picture in “Your clips” and on the phone page, although they played as the wallpaper. On a slow TV,
  Android gives up on a picture of such a large video. Loopivy now makes it itself, from the middle of the clip.

## [0.1.0] - 2026-12-25

The first release.

### Known problem
- On a slow TV, 4K clips can have a black picture in “Your clips” and on the phone page. They still play as the
  wallpaper. The next version fixes this.

### Added
- A storage screen on the TV: how full the TV is and what each clip takes, with the biggest first. Choose one or several
  clips to delete them together, after one question. “Your clips” says when less than 300 MB is free.
- “Make room” when a clip from the phone does not fit: the TV says how much is missing and when you have chosen enough.
- A new look for the TV and the phone page, in the colours of the icon. On the TV, the clip you are on fills the screen,
  as it would as the wallpaper, with all clips in a row below it. White marks where the remote is, mint means "your
  wallpaper" or "done", and the small text is larger. The phone page shows a picture of each clip on the TV.
- A new icon and TV banner: three loops in a row made of small TV screens, from blue to mint.
- Add clips from the phone: scan the code on the TV, choose videos on the page that opens, and watch the progress on
  both screens. No app is needed on the phone. The code works once, and the page is open only while the TV shows it.
- Paste a link to a video file on the phone page, and the TV gets the video by itself. The phone may sleep meanwhile.
  Only https links work, and a link to a web page is refused with the reason.
- Trim a clip by touch on the phone page: drag the start and the end while the loop plays. The TV cuts it without
  re-encoding, so the picture stays exactly as it was, and saves it as a new clip. The whole clip stays too. The start
  jumps between the places where a cut is possible, and the sound is left out.
- The phone stays linked: the next time, its page connects by itself without a code, until another phone takes over.
- The phone page shows the clips that are on the TV, and which one is the wallpaper.
- A screen with your clips: choose the wallpaper, or delete a clip after a question. The first clip plays by itself.
- Projectivy plays the chosen clip, and hears at once when you choose another.
- Projectivy lists Loopivy as a wallpaper source. With no clips yet, it leaves the current wallpaper alone.
- A setup screen that checks for Projectivy and shows the steps to choose Loopivy.
- A clip library that keeps its clips when an import fails, is cancelled or the power goes.
- A check that refuses a clip this TV cannot play and says why: the codec, its form, HDR, the size or the speed.

### Fixed
- Videos from some phones showed only black, and so did their trimmed copies: at 60.02 frames per second they were just
  too fast for the TV's decoder. Loopivy now slows such a clip down by that tiny bit, without re-encoding, or says that
  the clip is too fast. Clips that are already on the TV are repaired when you open Loopivy.
- Clips could not be deleted when the TV had no free space at all, just when it is needed most. Loopivy now keeps
  256 KB aside for that.
- The question before a clip is deleted was squeezed into a narrow window on the TV, with a button nobody could read.
- A deleted clip could stay as the wallpaper for up to an hour. Projectivy now asks again after half a minute.
- The phone page went on saying "On the TV" for a clip that was sent and then deleted on the TV.
