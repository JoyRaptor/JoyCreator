# JBX-41 / roadmap L6 result: Unibrush context loss and replacement-texture failure (host part)

Branch `claude/unibrush-ctxloss-20261204`, based on `origin/joy-creator` at `86b0f1802`. Not merged.

## In short

- **The gap:** when the phone had no graphics memory for a new **stroke tile** (the scratch picture a stroke paints into
  before it lands on the layer), the engine never noticed. Float tiles and layer tiles were already checked; stroke tiles
  were not. A tile with no memory behind it draws nothing, and the driver refuses to attach it, which leaves the stroke's
  previous tile attached. So that tile's clear and its dabs landed on another tile of the same stroke. At the lift the
  stroke was committed as if it were whole: half a stroke, partly in the wrong place, as one undo step.
- **Second, smaller gap (Unibrush colour):** a Unibrush colour tile with no memory raised
  `"Could not initialize a stamp color tile"`. The plain-words filter lets that sentence through, so the artist saw it.
- **The fix** (`GlPaintEngine.kt`, 7 lines): `newStrokeTile` now asks the same question as float tiles
  (`refuseUnusableTile`). A tile with no memory is let go (never pooled) and the stroke is refused with the engine's
  graphics-memory refusal (`GraphicsMemoryException`). The canvas already drops a refused stroke whole: no undo step,
  layer untouched, and the person sees the plain "That didn't work, and your drawing is safe..." sentence. The colour tile
  now gives the same refusal.
- **Context loss mid-stroke** was already sound at engine level (GlContextLossTest). A new guard test covers the Unibrush
  colour stroke too: its stroke and colour tiles are abandoned, never deleted in the replacement context, and the next
  stroke starts clean.
- `UndoLog.Step`'s checks were not touched. No media-window file was touched.

## The test

`joybrush/androidkit/src/test/kotlin/cc/joycreator/joybrush/androidkit/gl/UnibrushStrokeMemoryTest.kt`, on the host GPU
stand-in:

- `GLES30.refuseStorageAt` (new): the n-th texture given storage gets none behind it. No GL error is raised, and a
  framebuffer it is attached to reports incomplete, as a phone short of graphics memory does.
- `android/os/Build.java` (new, test only): the stroke path's Systrace wrapper reads the SDK level. It stays at 29 by
  default, so every other test still meets the missing `android.os.Trace` as before (`MediaWindowPinTest` relies on that
  host failure). This test sets 0.
- The four tests: a stroke tile with no memory; a Unibrush colour tile with no memory; the next stroke after a refusal;
  a context loss mid colour stroke (guard, passes on old code too). Each failure case checks that the canvas's drop leaves
  no undo step and nothing on the layer, and that every texture the engine still holds has memory behind it.

## Cloud runs

| Commit | What | Run | jb-androidkit | jb-android |
|---|---|---|---|---|
| `aaa4452e8` | test only (fail-first) | 47363744473 | 1453 tests, **3 failed** (the three refusal tests; guard passes) | not run |
| `f485298d4` | fix | 47364936497 | 1453 tests, **0 failed** | task-graph hiccup, rerun below |
| `f485298d4` | fix, jb-android alone | 47366056985 | | 661 tests, **0 failed** |

Earlier test-only runs (47359347806, 47360839959, 47362249357) failed for the wrong reason (no `Build` on the host, then
a `Build` stand-in that loosened `MediaWindowPinTest`), so they are not the fail-first proof. Commits `109c0d82d`,
`576b10845` and `c9c5f0da0` are those steps.

## Still owed (phone / not host-testable)

- **Note 9 / Note 20:** a real driver running short. The bench `DuplicateFailureBench` pattern could add a
  "stroke tile refused" probe, but that needs the phone.
- **Commit-time failure** (a new layer tile refused at the lift) cannot run on the host: the commit needs the real shader
  programs. By reading the code, it already refuses cleanly and the canvas drops the stroke. It is not retried after
  spare textures are given back (`freeSpareTextures`), so the stroke is lost, not recovered. Worth a phone look.
- **Unibrush U6 lift redraw:** the plain stroke is let go before its shaped replacement is drawn. If both the shaped and
  the plain redraw fail, the stroke is lost (dropped cleanly, the person told). Keeping the plain stroke until the
  replacement succeeds needs a second stroke buffer. Not done.
- **A failing replacement-context init** (`engine.init()` in `onSurfaceCreated` throwing) is not caught, so it would end
  the GL thread. That is view-level and has no host harness.
- No ROADMAP/STATE rows edited; the reviewing session decides after a phone check.
