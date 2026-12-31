# Best encoding for small, good-looking wallpapers

Decided 2026-12-23. The table under "What to do per TV" is the rule; the rest is the evidence.

## Short answer

1. **Do not re-encode a clip that already plays.** Cut it and copy the stream. It costs no quality, and TV
   boxes have weak encoders.
2. **Pick the right source.** For a link that offers several versions, take the best codec this TV decodes in
   hardware: AV1, then HEVC, then VP9, then H.264. That is where most of the saving is.
3. **H.264 at 1080p is the version that must always exist as a fallback.** It is the only safe assumption on
   weak devices.
4. **Drop the sound track by default.** A wallpaper is silent for most people, and sound takes 1 MB a minute
   at 128 kbit/s.
5. **Keep loops short.** 10 to 30 seconds. Length changes the size more than any codec does.

## What to do per TV

Ask the TV what it can do (`MediaCodecList`), and count only hardware decoders. Playing a wallpaper in
software would slow the whole launcher down.

| TV reports in hardware | Preferred video | Target at 1080p, 24 or 30 fps | 20-second loop |
|---|---|---|---|
| AV1 10-bit | AV1 Main, 10-bit | 1.5 to 2.5 Mbit/s | 4 to 6 MB |
| HEVC Main10 | HEVC, 10-bit, tagged `hvc1` | 2 to 3.5 Mbit/s | 5 to 9 MB |
| HEVC Main only | HEVC, 8-bit | 2.5 to 4 Mbit/s | 6 to 10 MB |
| VP9 | VP9, 8-bit | Not measured. Expected between HEVC and H.264 | |
| H.264 only | H.264 High, level 4.1 | 4 to 6 Mbit/s | 10 to 15 MB |

`bestVideoHere` in `media` holds this order. The phone page shows what this TV plays, best first, with the largest picture
and its speed (4K, 1080p or 720p, at 60 or 30). VP9 is in it because many sites offer 4K only as VP9 or AV1.

The rates are starting targets, to be tuned on real TVs. Loops are sized as rate × 20 s ÷ 8.

- **4K** only when the TV decodes it in hardware *and* the user picks it. It has four times the pixels, behind
  a launcher's cards. Many TVs also draw their home screen at 1080p.
- **24 or 30 fps.** 60 fps costs more and adds little to slow scenes. Never change a clip's frame rate: that
  causes judder. One exception (owner, 2026-12-25): a clip up to 1% above a whole speed that the TV's decoder refuses,
  such as 60.02 from a phone, plays that much slower. It keeps every frame and is not re-encoded, so there is no judder.
  Only two numbers in the file change. When the video stays on a computer or a USB drive, they change on
  their way to the player.
  A second one: "Make it play here" keeps every second or fourth frame of a clip that is too fast for the TV. The steps
  stay even, so there is no judder either. Only for a clip that the TV refuses, and the screen says so before it starts.
- **10-bit** matters for skies, fog and water, even from an 8-bit source. See the test below.
- **HDR**: only a kind (HDR10, HLG or Dolby Vision) that both the hardware decoder and the screen report. Projectivy
  draws videos on a surface of their own, so HDR10 and HLG reach the screen as they are (owner's TV, 2026-12-27). Never
  make HDR anew: H.264 loses it.
- **Dolby Vision** of profile 8, which phones film in, is an HLG or HDR10 video with a label and extra notes. Where a TV
  refuses it, Loopivy hides the label (`dvvC`) in the file and leaves the pictures and notes as they are: decoders skip
  the notes. Profile 5, which streaming services use, has colours of its own and stays refused. On the owner's TV its
  decoder plays it, but not as HDR; nobody has looked at the colours.
- **File layout**: MP4 with the index at the front (fast start), a first frame that is a keyframe, and a
  closed group of pictures so the loop restarts cleanly.

Projectivy decides which player it uses. So before a codec is offered, it must have played **as a wallpaper
in Projectivy** on that kind of device, not only appear in the decoder list.

## Where re-encoding can happen

| Place | Quality per megabyte | Use |
|---|---|---|
| Nowhere (copy the stream) | Perfect | Default for cut, trim and import |
| TV's own encoder chip | Lowest, and not reliable: see below | Nowhere |
| TV's processor, with x264 | Good, at 2 to 3 times the length of a 1080p clip | Only when the user picks something that needs it |
| Phone's processor, with x264 in the phone app | As on the TV. Its speed is not measured yet | Only for a video that the TV refuses, with the settings of "Make it play here" |
| Phone's browser | Possibly better | Not on the home network page: browsers allow their encoder (WebCodecs) only on secure (HTTPS) pages |
| A PC, by the user | Best | Commands below, for people who want the smallest files |

A cut without re-encoding must start on a keyframe. The trim screen snaps to keyframes, and offers "Exact start" as the
exception. That makes the part again as H.264 with x264, on the TV's processor. A start on a keyframe is still copied.

- **Settings**: `superfast`, quality (CRF) 23, High, no B-frames, a keyframe every 2 seconds, at most 0.2 bit per pixel
  (12 Mbit/s at 1080p and 30 fps). The clip keeps its size, its speed and its colour tags. A 10-bit clip becomes 8-bit.
- **Making a clip smaller** ("Make it smaller" in "Manage") uses the same settings with half the limit, 0.1 bit per pixel
  (6 Mbit/s at 1080p and 30 fps), and a picture of at most 1080p, or 720p where the TV plays no more. Each new pixel is the
  average of those it covers. Only offered when it saves at least a quarter, counted with the most it can take. That
  is one second more than the length, because the encoder may use up a second's worth at once at the start.
  In the cloud session on 2026-12-26, with two computer-made 1080p clips full of detail and grain, half the limit cost
  0.01 to 0.03 SSIM, and the slower presets won back at most 0.01. On the owner's TV the same day, five seconds of a 4K HEVC
  clip from a phone (60 fps, 56 Mbit/s) went from 35 to 8.3 MB in 61 seconds, which is 4.8 frames per second.
- **Making a refused clip play** ("Make it play here", after "Add from phone") uses the settings of "Make it smaller".
  The TV's decoder chip reads the clip if it can, at its own pace, because then the speed does not matter. Otherwise one
  of Android's software decoders does, which not every TV has. Their size limits are about real time and do not count: the
  owner's TV says that its AV1 decoder ends at 720 x 720, and it read three seconds of 1080p in 9 seconds (2026-12-26).
  So Loopivy offers this only after the decoder has given one whole picture. More than 60 frames per second becomes 60 or
  fewer. After that a smaller picture comes before fewer frames. Where the TV plays H.264 in 4K, a version of at most 4K is
  a second choice (owner, 2026-12-26): four times the pixels, so about four times the time and the room. HDR is not
  offered: without tone mapping the colours are wrong.
  A file that does not say how fast it is, such as WebM, is measured first: on the owner's TV, 4K AV1 at 60 fps was made
  in 155 seconds (599 frames) and then refused, because the TV plays H.264 in 4K at 30 only (2026-12-26).
- **Only offered** when the TV's H.264 decoder plays that size and speed. A 4K clip at 60 fps can often only be copied.

Measured on 2026-12-26 on the owner's Chromecast with Google TV 4K (Amlogic, 32-bit, 2 GB), for four seconds of a 1080p
HEVC clip at 30 fps and 4.2 Mbit/s:

| Encoder | Time | Rate | Luma SSIM |
|---|---|---|---|
| **x264 superfast, CRF 23** | 10 s | 9.0 Mbit/s | 0.967 |
| x264 superfast, CRF 20 | 10 s | 14.8 Mbit/s | 0.980 |
| x264 veryfast, CRF 20 | 14 s | 13.3 Mbit/s | 0.978 |
| x264 faster, CRF 20 | 20 s | 12.2 Mbit/s | not measured |
| TV's HEVC encoder, asked for 10 Mbit/s | 4 s | 9.4 Mbit/s | 0.93, and greens turn to orange |
| TV's H.264 encoder | | | failed |

- Its H.264 encoder ran out of video memory in 3 of 3 tries, and at 1904 pixels wide it made only stripes. When it
  worked, 6 Mbit/s looked poor, and Media3 had to stretch 1080 lines to 1088.
- 4K fits in memory with x264, at 3.5 frames per second. With the TV's encoder it does not: decoding 4K fills the video
  memory.
- Almost half of x264's time goes into reading the decoder's memory, so a slower preset costs less than it seems.

## The test behind this

Run in the cloud session on 2026-12-23 with FFmpeg 6.1. Two clips: a computer-made 1080p night sky with a slow
aurora, and a 720p cut of Big Buck Bunny. Quality is SSIM against the source, and sizes are compared at equal
quality.

| Compared with fast H.264 (x264 veryfast) | Slow night sky | Cartoon with movement |
|---|---|---|
| HEVC 10-bit (x265 medium) | 61% smaller | 32% smaller |
| AV1 10-bit (SVT-AV1 preset 6) | 79% smaller | 48% smaller |

Seen by eye, with the dark part of the picture brightened: 8-bit H.264 shows blocks and bands in the sky at
1.4 Mbit/s. 10-bit HEVC is clean at 0.3 Mbit/s.

Film grain is expensive. With light grain added to the sky, one step up in H.264 quality took the clip from 1.5 to
8.7 Mbit/s, because the encoder starts to keep the grain. A light denoise before encoding is worth offering when a clip has to be re-encoded.

**Limits of this test.** Two clips are few, and the sky is unusually easy to compress. The workspace only runs
x264 at its fast preset, so a slow H.264 encode would narrow the gap. SSIM is not the same as a viewer's eye.
Trust the order (AV1, HEVC, H.264), not the exact percentages.

## Commands for a PC

```sh
# Smallest file for a TV with HEVC 10-bit
ffmpeg -ss 5 -t 20 -i in.mp4 -an -vf "scale=-2:1080" -c:v libx265 -preset slow -crf 22 \
  -pix_fmt yuv420p10le -tag:v hvc1 -x265-params "open-gop=0:keyint=60" -movflags +faststart loop-hevc.mp4

# Plays everywhere
ffmpeg -ss 5 -t 20 -i in.mp4 -an -vf "scale=-2:1080" -c:v libx264 -preset slower -crf 20 \
  -profile:v high -level 4.1 -pix_fmt yuv420p -g 60 -movflags +faststart loop-h264.mp4
```

## Still to find out on real TVs

- Which codecs Projectivy plays as a wallpaper on a Fire TV and a projector or box. On the owner's Google TV: H.264, HEVC
  and VP9 (2026-12-27).
- Whether the restart at the loop point is visible, and whether a longer loop hides it.
- How long x264 takes on the slowest boxes.
- HDR in 4K, and on other TVs. On the owner's TV, HLG looks good, menus stay normal, and nothing flashes when the clip
  restarts or the home screen opens (owner, 2026-12-27).
