# Best encoding for small, good-looking wallpapers

Decided 2026-12-23. The table under "What to do per TV" is the rule; the rest is the evidence.

## Short answer

1. **Do not re-encode a clip that already plays.** Cut it and copy the stream. It costs no quality, and TV
   boxes have weak encoders.
2. **Pick the right source.** For a link that offers several versions, take the best codec this TV decodes in
   hardware: AV1, then HEVC, then H.264. That is where most of the saving is.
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
| H.264 only | H.264 High, level 4.1 | 4 to 6 Mbit/s | 10 to 15 MB |

The rates are starting targets, to be tuned on real TVs. Loops are sized as rate × 20 s ÷ 8.

- **4K** only when the TV decodes it in hardware *and* the user picks it. It has four times the pixels, behind
  a launcher's cards. Many TVs also draw their home screen at 1080p.
- **24 or 30 fps.** 60 fps costs more and adds little to slow scenes. Never change a clip's frame rate: that
  causes judder. One exception (owner, 2026-12-25): a clip up to 1% above a whole speed that the TV's decoder refuses,
  such as 60.02 from a phone, plays that much slower. It keeps every frame and is not re-encoded, so there is no judder.
- **10-bit** matters for skies, fog and water, even from an 8-bit source. See the test below.
- **HDR**: keep out until a TV test shows that Projectivy displays it correctly. Planned for 0.3.
- **File layout**: MP4 with the index at the front (fast start), a first frame that is a keyframe, and a
  closed group of pictures so the loop restarts cleanly.

Projectivy decides which player it uses. So before a codec is offered, it must have played **as a wallpaper
in Projectivy** on that kind of device, not only appear in the decoder list.

## Where re-encoding can happen

| Place | Quality per megabyte | Use |
|---|---|---|
| Nowhere (copy the stream) | Perfect | Default for cut, trim and import |
| TV's own encoder chip | Lowest; H.264 is common, HEVC less so | Only when a clip cannot play, is too big, or needs a crossfade |
| Phone's browser | Possibly better | Not on the home network page: browsers allow their encoder (WebCodecs) only on secure (HTTPS) pages |
| A PC, by the user | Best | Commands below, for people who want the smallest files |

A cut without re-encoding must start on a keyframe. The trim screen snaps to keyframes, and offers "Exact start" as the
exception. That makes the part again on the TV, always as H.264: every TV can make and play it, while an HEVC encoder may
be missing or only take small pictures. It gets 0.1 bit per pixel (6 Mbit/s at 1080p and 30 fps), but never more than
twice the rate of the original. A start on a keyframe is still copied. An encoder that does not take 4K makes 1080p, with
the rate meant for 4K.

**Not good enough to release.** On the owner's Chromecast with Google TV 4K (Amlogic, 2 GB, 2026-12-26), for four seconds
of a 1080p clip at 30 fps:

- Its H.264 encoder made a poor picture at 6 Mbit/s. It ran out of video memory in 3 of 3 later tries, and at 1904 pixels
  wide it made only stripes. It takes sizes in steps of 16, so Media3 stretched 1080 lines to 1088.
- Its HEVC encoder finished 3 of 3, but at 9.4 Mbit/s it is softer than the original and turns greens to orange
  (luma SSIM 0.93, measured on the cut without stretching).
- x264 `superfast` in the cloud, at 6.1 Mbit/s: luma SSIM 0.95, right colours, the full 1080 lines. Its speed on a TV
  is not measured.
- 4K cannot be made again there: decoding it fills the video memory, and both encoders stop at 1080p.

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
The TV's own encoder was not tested. Trust the order (AV1, HEVC, H.264), not the exact percentages.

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

- Which codecs Projectivy plays as a wallpaper on an Android TV, a Fire TV and a projector or box.
- Whether the restart at the loop point is visible, and whether a longer loop hides it.
- How good each TV's encoder chip is, and how fast.
- HDR: whether colours look right, menus stay readable, and the TV goes black or changes brightness when the home
  screen opens.
