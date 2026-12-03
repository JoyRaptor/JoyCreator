Picked: An FX'd title bends in export (TextLab / Studio titles; audit Studio-TextLab table, TEXT-1 "an FX'd title never bends in export", medium)

Queue position 69 (slot 9). Most of the ranked list and the room tables were already built, landed or taken by the ~40 other
`cloud-job/20-*` branches (several audit rows were stale: Joybot tricks tool, SpriteLab Sources rail, the key-colour picker
"wrong pixel" (not a bug: it samples the raw sheet and only runs while no key is set), the VisLab unreadable-look fallback).
This item was open, checked in code, and not named by any branch.

## What was wrong
A title that carries an effect (Brightness, Invert, etc.) is drawn by one shared routine, `TextFxRaster`, for both the export
and the preview. It applied the corner pin but never the **bend**. So a bent title looked bent with no effect, but the moment
you added an effect it exported (and previewed through the effect layer) flat. A bent title wearing a TextLab look had a second
hole: the GPU-texture route places the look flat, so it ignored the bend too.

## What changed
- `app/src/main/java/com/fadcam/ui/faditor/export/TextFxRaster.java`: bends through the same `SpriteMeshDraw` the plain words
  and a look's picture already use, on the title's own clock, with the pin inside the bend. New overload takes a reusable bender;
  the old call still works. The preview's picture shares one bender instead of making one per frame.
- `.../export/TextFxGlEffect.java`: the export keeps one bender across frames; a bent look title skips the flat GPU-texture
  route and takes the bending picture route (unbent titles keep the fast route as before).
- `tools/jvm-harness/TextFxBendTest.java` (new), `tasks/audits/UNBUILT_ASKS_20261202.md` row marked built.
- No new buttons or settings: it is simply how a bent, effected title now looks. No off switch.

## Tests
- Failing first, run against the files at HEAD: `FAIL` on all 7 checks, "0 passed, 7 failed"
  (`tasks/cloud-jobs/results/20-textfx-bend-fail-first.txt`).
- After the fix: 7 passed, 0 failed (`20-textfx-bend-pass.txt`).
- `run-textfxpreview.sh` (neighbour): 5 passed.
- `./gradlew :app:compileDefaultDebugJavaWithJavac`: compiles.
- Honest limit: the test reads the source (there is no Android on the host), so it proves the bend is wired in, not the pixels.

## Needs the real phone (Note 9)
Put a bend on a title, add Brightness or Invert, export, and check the exported title is bent like the preview of the plain
title. Do the same with a TextLab look title (it now goes through the picture route: check the export is not noticeably
slower). Also check the preview with the effect on shows the bend while paused and playing.

## Not done
- No STATE.md row added (small fix to an existing behaviour; the audit row says "phone check owed").
- Not covered: bend plus effect on a title with the GPU route unavailable (it already used the picture route, so it bends).
