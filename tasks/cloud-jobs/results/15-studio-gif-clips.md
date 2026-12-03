# Job 15: animated GIFs as sprite clips — PARTIAL (engine and timing rules done, no UI yet)

## What was wrong
Studio has no GIF frame decoder, so a `.gif` only shows its first frame.

## What I built (pure Java, no Android, no third-party code, so no licence notice needed)
- `app/src/main/java/com/fadcam/ui/faditor/gif/GifDecoder.java`: all frames (already composed), per-frame delays, disposal 0–3,
  transparency, interlace, Netscape loop flag. A one-frame GIF reports `isAnimated() == false` (stays a still).
- `GifEncoder.java`: writes an animated GIF (loop flag, delays, transparency; exact colours up to 255, else a 6×6×6 cube).
- `GifClipTiming.java`: the rules you described. GIF delays become the sprite weights (`SequenceTiming` style) plus a default
  frame rate. Changing the frame rate keeps the frame range so the time length shrinks or grows. With the rate locked, dragging
  either caret slides start and end together. Start here / end here / expand-whole are there. Loop and ping-pong frame choice is
  one function, so preview and export can share it.
- Test: `tools/jvm-harness/GifTest.java`, run with `tools/jvm-harness/run-gif.sh`; tiny GIF fixtures in `tools/jvm-harness/fixtures-gif/`.

## Test, failing first then passing
Before the code existed the test would not even compile (`tasks/cloud-jobs/results/15-fail-first.txt`). With it: `GifTest: 38 passed,
0 failed` (frame count, delays, loop flag, transparency, disposal, encode→decode round trip, every timing rule).
Neighbours still green: `run-sequence.sh` (50/50), `run-sprite.sh` (pass). `:app:compileDefaultDebugJavaWithJavac` compiles.

## Not done (needs a follow-up session; I stopped short rather than guess at UI I cannot run)
- Import: wiring the Add sheet and drag-in to make a GIF into an ordinary sprite-sheet asset (decode into memory/cache, project keeps
  a ref to the .gif, `isImageName`/`ImageMime` must stop treating animated GIFs as stills). Use `GifClipTiming.weights/defaultFps`.
- Drawer controls (Loop/Ping-pong, frame-rate field + lock, in/out carets, checker flags) hooking `GifClipTiming.Clip` into the
  existing sprite drawer/DopeSheet; one undo step per action.
- Export-as-GIF menu entry for sprite sheets/clips (encoder is ready), and the preview-vs-export frame test against the real
  renderer (the test I wrote only checks the shared timing function).
- Sending GIFs to JoyBrush/VisLab rooms.

## Phone (Note 9) check still owed
Import a looping GIF; it plays; ping-pong; change frame rate with and without lock; set a range; export and compare.
