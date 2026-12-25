# Tested devices

Only real reports from real TVs belong here. JVM tests do not count.

Needed before 1.0: at least one Android TV or Google TV, one Fire TV, and one projector or TV box.

| Device | Type | Android / Fire OS | Projectivy | Loopivy | Result | Tested by, date |
|---|---|---|---|---|---|---|
| Chromecast with Google TV 4K (`sabrina`), on a Samsung QN700C 55" screen | Google TV | Android 14 | 4.74 | 0.1.0 debug (`7baa7d3`) | A clip sent from the phone plays smoothly and loops cleanly, and comes back after a restart. A deleted clip leaves the screen within about 30 seconds. HDR10 is refused with the reason. Vertical stripes in the sky went away with a lower "Shadows overlay opacity" in Projectivy. Links pasted on the phone (`e6cb677` or later): the TV downloads by itself, also while the phone is locked; Cancel works on both screens; a link to a web page is refused with the reason. Trimming (`da431a2` or later): dragging works in Firefox, and trimmed clips play and loop, also from an HEVC file. New look (`023ca08`): the large picture follows the remote, the focus stays clear, and the phone shows a picture of each clip. The icon, the banner and the question before deleting look good (`af6cb16`, 2026-12-25). Storage (`e44c0d6`, 2026-12-25): the sizes are right, only the ticked clips are deleted, "Make room" is clear, and a clip can be deleted when the TV is completely full. Its HEVC decoder refuses 4K at 60.02 frames per second, as the OnePlus 13 films, and Projectivy then showed black. With the fix (`278cfdc`, 2026-12-25) those clips play: the ones already on the TV, a new one from the phone, and a trimmed copy, which ends where it was cut. All other clips are still there and play. Pictures of 4K clips (`71b2767`, 2026-12-25): they show in "Your clips", in Storage and on the phone page, in the right colours, and upright videos stand upright. The released 0.1.0 and the debug app sit side by side and are easy to tell apart (`aa27711`, 2026-12-25). Phone page: OnePlus 13, Firefox | Owner, 2026-12-24 |

For each report, also note which codecs played as a wallpaper: H.264, HEVC, HEVC 10-bit, AV1.
