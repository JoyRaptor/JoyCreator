# Front and back as two files for Studio (FOLD-1, first part, 12-04)

**What was missing.** The front-and-back camera only made one video with the small camera burned into a corner, so it
could not be rearranged afterwards.

**What changed.**
- Front-and-back camera settings: **Save as: One picture / Two files** (One picture stays the default).
- Two files: the main video holds the main camera alone (the screen still shows both while recording); the other
  camera gets its own video beside it, without sound, pausing with the main one.
- Named like a screen-plus-webcam pair, so Studio's Add offers the two together, as layers.
- A phone that cannot run both cameras with the extra file says so and records one picture.
- Swapping cameras is off during a two-file take, so each file keeps one camera.

**Failing first:** `bash tools/jvm-harness/run-dual-files.sh` could not compile (`file not found: ...SecondCameraPlan.java`).
**After:** `DualFilesTest: 10 passed, 0 failed`, `dual files wiring: ok`.

**Still needs the phone (Note 9):** choose Two files, record about 20 seconds with a pause in the middle. Check: two
files, both play, both upright, the main one has no corner picture; in Studio add the main one and accept the pair; the
two stay in time. If the Note 9 cannot run both cameras, check the message and that one normal video is saved.

**Not done:** a remote phone as another angle; more than two angles.
