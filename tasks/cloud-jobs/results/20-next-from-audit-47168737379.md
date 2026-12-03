Picked: Luma key, the luma half of STU-G7 (Studio, medium, phone-free to build). Run 47168737379, queue position 28.

# Job 20 result: luma key

## Why this pick
Slot 28 mod 10 = 8. Ranked items 1-10 already have result notes or landed jobs, and the open ones (#11 scrubber, #12 FadCam,
#15 auto-markers, Joybot routing, before/after, AI launchers, zoom readout, sprite shortcuts) were each taken by an open
`cloud-job/20-*` branch. I first looked at the Joybot "tricks tool" (table row 7): it is already built (`do_trick` in
`JoybotActions`, `TrickWords`), so that audit row is stale. The luma key was untaken, in the audit's tables, and needs no
phone to build.

## What was missing
Only a colour key existed ("key out green"). Nothing could make black (a clip shot on a black background) or white (a drawing
on paper) see-through.

## What changed
- `studiokit/.../model/ChromaKey.java`: the one shared shader function now has a brightness mode (Rec.709 luma). The mode
  rides in the existing `params.x` uniform (0 off, 1 colour, 2 dark, 3 bright), so the function signature and every
  renderer (live preview, export, image overlays, adjustment layers) are untouched and cannot disagree. Java mirror
  `keepFactor(..., mode, ...)` added for tests; old signature kept and identical.
- `CompositingSpec.java`: new `keyMode` (default colour); copied by `copy`/`copyFrom` (so undo restores it); saved only when
  not colour (old files byte-identical, old projects read as colour); a luma key makes the save stamp the newer schema
  (`needsSchema13`), because an older build would silently read it as a green key.
- `PipDrawerTabs.java` + `strings.xml`: Chroma key tab gets Colour / Dark / Bright chips with hover labels; the swatches and
  eyedropper hide in the luma modes (they don't apply). Same single undo step as the other key edits.
- `LooksActions.java`: `set_chroma_key` takes `mode` (color / dark / bright) so Joybot can do it.
- `tools/jvm-harness/LumaKeyTest.java` (27 checks), wired into `run-key.sh`.
- STATE row and audit row updated.

## Test: failing first, then passing
- Before the fix, `bash tools/jvm-harness/run-key.sh` failed to compile LumaKeyTest: 18 errors, e.g.
  `cannot find symbol: variable keyMode / MODE_COLOR` (the feature did not exist).
- After: `LumaKeyTest` prints ALL PASS; `run-key.sh` all green including `ChromaKeyTest` (colour key unchanged),
  `run-mask.sh` ALL GREEN (26/26, 47/47), `run-actions.sh` 8 passed 0 failed.
- `./gradlew :app:compileDefaultDebugJavaWithJavac` succeeds.

## Needs the real phone (Note 9)
Open a floating video with a black background, Chroma key tab > turn on > Dark; check black goes see-through live in the
preview and the exported file matches. Same for white with Bright. Check the three chips fit and read well on a narrow
phone, and the one-step Undo.

## Not done
- STU-G7's second half, "parameter drivers", is not built.
- New strings are English only (other languages fall back); no HelpBook line for the Dark/Bright modes yet.
