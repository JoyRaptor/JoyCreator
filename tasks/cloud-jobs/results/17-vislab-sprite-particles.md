# Job 17: sprites and GIFs on VisLab particle/effect cards — PARTIAL (the timing rules are done, the card and drawing are not)

## What was wrong
VisLab particles are plain dots; a particle cannot play a sprite sheet, and a particle or effect cannot be saved as a sheet.

## What I built (pure Java, no Android)
- `app/src/main/java/com/fadcam/vislab/gl/ParticleSpriteFrames.java`: which frame one particle shows from its age alone
  (loop, ping-pong, random start frame; at the sheet's frame rate, or tied to the particle's life so the sheet plays once from
  birth to death, ping-pong going there and back). Reuses `SpriteClock.wrap`. Age-only means seek and export match playback.
- `app/src/main/java/com/fadcam/vislab/gl/SheetRenderPlan.java`: for "save as sheet": frame count for a loop (capped at 64 for the
  Note 9), the look's clock at each frame (last frame stops short so the loop does not double its first frame), GIF delays that add
  up to the loop length exactly, and the sheet's frame rate.
- Test `tools/jvm-harness/ParticleSpriteTest.java`, run with `tools/jvm-harness/run-particle-sprite.sh`.

## Test, failing first then passing
First run, before the classes existed, failed to compile (`17-fail-first.txt`). Then `ParticleSpriteTest: 36 passed, 0 failed`.
Neighbour `run-sprite.sh` still passes (SpriteClockTest, VisReviewTest 35). I did not run the Gradle compile.

## Not done (needs a session that can run a GPU, and the Job 15/16 sheet asset)
- Wiring the frame function into the particle shader/`LivingLayers.Particles` (one `SpriteAtlas`, frame index and per-particle seed
  computed in the vertex shader, no texture switching) and the emitter card's knobs (Sprite, Play mode, frame rate, tie to life).
- The sprite picker with a tiny preview beside each part, in the house look with hover labels.
- Save-as-sheet: render the frames offscreen (`OffscreenGl`) at `SheetRenderPlan.frameTimes`, write the sheet asset, optional GIF via
  `GifEncoder` with `delaysMs`.
- Job 15's GIF import into a sprite-sheet asset is itself not wired yet, so a GIF particle waits on that.

## Phone (Note 9) check owed
An emitter with a GIF particle; a particle saved as a sheet and used on a second emitter; GPU cost with a big count.
