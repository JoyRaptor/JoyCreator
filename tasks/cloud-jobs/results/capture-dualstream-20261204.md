# Dual-stream: screen plus webcam file (SHELL-54, 12-04)

**What was missing.** With auto-split on, the screen recording broke into parts but the webcam file stayed one long file,
so pairs stopped matching. Nothing on the timeline showed that two clips were linked. Trimming a pair with different
speeds trimmed only one of them.

**What changed.**
- The webcam file now starts a new part whenever the screen file does, named after it (`..._part2_webcam.mp4`), at the next
  whole picture (`WebcamSegments`, `WebcamEncoderPipeline.rollToNext`).
- Both halves of a linked pair wear the chain badge: the screen clip on the main track and the webcam layer (`LinkBadge`).
- Trimming and splitting mirror across different speeds too: both halves lose or keep the same length of time
  (`LinkedPairMirror`). One trim or split is still one undo step.

**Failing first (today's code):** `bash tools/jvm-harness/run-dualstream.sh` could not compile
(`file not found: .../WebcamSegments.java`). **After:** `DualStreamTest: 22 passed, 0 failed`, `dual-stream wiring: ok`.

**Still needs the phone:** a webcam + screen recording with auto-split on a small size; check each part pair plays, then add
a pair in Studio and trim it.

**Noticed, not changed:** the screen file's own split does not wait for a whole picture, so the start of a later screen part
may not show until its first key frame (up to 2 s). Worth checking on the phone.
