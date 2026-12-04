# JoyBrush engine items: hand-over, 2026-12-04 (session "elastic-proskuriakova")

Task: the open JoyBrush engine rows of `tasks/audits/UNBUILT_ASKS_20261202.md`. Pencil tiles-lost check first, then
items 1-7 in order.

## Done
- **Item 1, oil heap (OIL-KNIFE ledger E2)**: built on `claude/oil-heap-e2` (pushed; 845344981 code, 0a756ec94 records).
  Cloud tests green: jb-core 3075, jb-androidkit 1449 (run 47339852267), jb-android rerun passed (the first run died in Gradle config, not code).
  Lab check `joybrush/tools/oil_heap_check.js` failed first and passes now. Result note:
  `tasks/cloud-jobs/results/claude-oil-heap-e2.md`. **Not landed**: it changes every oil hair brush's shader and adds about
  three texture reads a pixel. The house rule (all media brushes against a same-hour main on the Note 9, cost per step)
  could not run because the Note 9 was not attached. Land it once that check is clean.
- APK of today's `joy-creator` (e8b5609c4), for the same-hour baseline and the pencil check: cloud run 47335446859, fetched into
  this worktree's `build\cloud\` (`.\tools\cloud-build.ps1 fetch 47335446859` from another worktree).

## Blocked: the Note 9 was not reachable
`phone.ps1 devices` was empty all session. `Reconnect-Note9.ps1 -Quiet` timed out at its old Wi-Fi address. The owner needs to
plug it in by USB once. I asked the orchestrator.

### Pencil tiles-lost check (top bug), ready to run
The memory-limit fix (`CanvasMediaRoomFromStartTest`) is on `joy-creator`. Recipe, on the main APK:
1. `phone.ps1 claim <name> "pencil marathon"`, set `$env:JB_PHONE_HOLDER`, then install the APK.
2. Bench, no budget extra, so the canvas sets its own room from the phone's memory (that is the fix under test). Cases are
   bands repeated: `--es jb_bench "band0,...,band9"` (repeat the list 4x), `--es jb_bench_brushes "Proto Pencil"`,
   `--ei jb_bench_runs 10`, `--ez jb_bench_clear false`, `--ef jb_bench_size_px 60` (bigger), `--el jb_settle_ms 300`.
   Activity: `com.fadcam.beta/com.fadcam.joybrush.JoyBrushBenchActivity` via `phone.ps1 start` (never monkey). That is about
   400 strokes, over 15 minutes.
3. `adb logcat -s JoyBrushMediaAtlas JoyBrushMedia JoyBrushTiles JoyBrushPerf AndroidRuntime` the whole time, plus the
   temperature every 30 s (`dumpsys thermalservice` or `/sys/class/thermal`).
4. Pass: `media room: N MB held` levels off near 256 MB, `old tiles set to make room` lines appear, and there is no
   `duplicate after texture ownership`, no `tile texture N lost` and no OutOfMemoryError.
5. If the duplicate appears: build the diagnostic from `tasks/cloud-jobs/results/01-pencil-tiles-lost.md` §A (log every
   `recycleLayerTex(t)` where t is still a layer tile or named by the open `mediaStroke`, with the stack), then fix it at
   the root with a host test in `PencilShadingSessionTest`. Never weaken `UndoLog.Step`.
6. Also check the real screen path once (JoyBrush, Layers column shut, Proto Pencil bigger, finger shading via
   `phone.ps1 swipe`), since the bench sets the room its own way.

## Items 2-7 (not started). What each needs
2. Big brushes faster (MEDIA-SPEED card items 2-5): speed work is only provable on the Note 9 (timings). Phone needed.
3. Watercolour tile boundary where set paint meets live thick paint (ATLAS-SOLID lines 651, 664): never seen failing, so
   start with a lab or phone repro. `joybrush/tools/tile_wc_seam_check.js` exists.
4. Unibrush context loss / replacement-failure safety (L6, JBX-41): can be host-tested with the GLES30 stand-in in
   `joybrush/androidkit/src/test/java/android/opengl/GLES30.java` (it can refuse textures). Good next item without a phone.
5. Vector watercolour finish (cold first stroke, fade matrix): roadmap L9; cold first stroke needs phone timing.
6. Symmetry for tapered/dashed strokes, tuft and fill (JBX-22): host-testable; good without a phone.
7. Hover outline (JBX-08): only a real S Pen can hover; the owner's own try. Skip and list it.

Owner-only rows, skipped: Palette knife 3 / varied hairs verdict (row 16), Proto Pencil 2 verdict (row 14), S Pen side
button decision (row 17), the oil heap's look.

## Orchestrator's ruling, 12-04 (after this note was written)
Do not wait on the Note 9 (the owner has been asked to plug it in). Build items 2-7 phone-free, each on its own branch:
PC media lab (`node joybrush/tools/media_render.js`, playwright-core on NODE_PATH; scripted pressure and tilt), host tests,
cloud suites (`tools/cloud-build.ps1 test <branch> jb-core,jb-androidkit,jb-android`; a jb-android "Error while reading
task graph" is a build-machine hiccup: rerun it alone). Hold every media-window change for the all-brush Note 9 check
before landing (as with the oil heap). Work that does not touch the media window (symmetry for tapered and dashed strokes,
the hover outline) may land on `joy-creator` once its cloud tests pass and BOARD shows no overlap.
Traps met here: `Paste.kt` is stored CRLF in git and text=auto would rewrite every line; stage it with
`git hash-object -w --no-filters` + `git update-index --cacheinfo`. Lab pictures come out upright (doc y down = image up).
