# Job 16: open an animated GIF in JoyBrush (result)

**Status: the engine part is built and tested. The picker and Library wiring on the phone is not done.**

## What was missing
JoyBrush had a GIF *encoder* but no GIF *reader*, and job 15's decoder had not landed. So I put one decoder in the shared
JoyBrush core, where Studio and VisLab can also reuse it. Nothing is duplicated.

## What changed
- `joybrush/core/.../export/GifImport.kt` (new). It does two things:
  - `decode(bytes)` reads a GIF into full-size frames. It handles local and global colour tables, transparency,
    interlacing, the "restore/clear" frame rules, the delay of each frame (a 0 or 1 hundredth delay plays at 10 hundredths,
    as browsers do) and the loop block.
  - `toSpriteSheet(bytes, name)` makes an ordinary sprite sheet, following the owner's later "animation-agnostic" note.
    It uses the existing `SpritePacker`, so the output is the same picture plus `.sprite.json` that SpriteLab and the Studio
    already read. Each GIF delay becomes the sheet's own frame hold (weights, with fps set to the common step: 100 ms and 300 ms
    gives 10 fps, holds 1 and 3). The loop setting becomes a `loop` or `once` clip.
  - A frame cap of 200 (`MAX_FRAMES`) returns a plain-English "too many frames" message, and an unreadable file returns a plain
    "doesn't look like a GIF" message. Neither throws.
- `joybrush/core/src/jvmTest/.../GifImportTest.kt` (new, 7 tests): frame count, size, colours, per-frame delays,
  transparency, loop kept, sprite-sheet output with timing, the cap message, and a non-GIF file. The tests round-trip the project's own encoder.

## Failing first, then passing
- Before the code: `tasks/cloud-jobs/results/16-fail-first.txt` ("Unresolved reference 'GifImport'", build failed).
- After: one test failed (a GIF with no loop block was read as looping; the spec says it plays once). I fixed the reader.
  Then `./gradlew -p joybrush :core:jvmTest :core:jvmJar` passed in full (all existing suites plus the new ones).

## Still needs the real phone / not done
- **Not wired into the app.** Import / open-picture does not yet offer GIFs. The next step is to call `GifImport.toSpriteSheet`,
  save the PNG and sidecar, and add a Library row. I did not build the app, since no app code changed and there is no emulator.
- Brief item 1's "animation board" form (a drawing with paint layers per frame) was **not** built. The owner's later note says a GIF
  should be an ordinary sprite sheet, so I built that path. Editable paint frames would need a sprite-to-board step on the phone.
- GIF **export** of any sprite sheet (the other half of the 12-02 note) is not done here. `GifEncoder` and `GifTiming` already
  exist for it.
- Phone check owed: open a GIF, see all frames, and confirm it plays at the right speed.
- Only my own encoder's files were tested. Real-world GIFs (large, interlaced) are covered by code paths but not by sample files.
