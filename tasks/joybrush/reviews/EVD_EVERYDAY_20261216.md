# EVD: the owner's four everyday jobs in JoyBrush (2026-12-16)

The question: why does the owner still use Infinite Painter and Concepts for real work? Answered by real use, not by
tests. The four jobs were read through the code (JoyBrush build at joy-creator 27617a5e2) and driven on the Note 9
(queues 1195, 1196, 1197; raw results in `C:\Temp\phone-queue\results\119[5-7]-evd-*`). Rows: `EVD-*` in
[POINTS.md](../../POINTS.md), JoyBrush section, ranked by how often he would hit each one.

## Ranked list (points)

| Rank | Row | Hitch | Pts |
|---|---|---|---|
| 1 | EVD-a | No way to bring a photo into JoyBrush: Files offers Save a copy / Open (drawings only) / Recent / Export | 5 |
| 2 | EVD-b | No pasting a picture onto the canvas | 3 |
| 3 | EVD-c | Colour adjust works on lines only: no hue/saturation/brightness for paint, a photo or a layer | 3 |
| 4 | EVD-d | New drawing asks no size: the page is the screen (1080x2220 on the Note 9) | 3 |
| 5 | EVD-e | No picking several pictures at once (collage, lecture) | 2 |
| 6 | EVD-f | Every export goes through Android's save picker (and the "Complete action using" chooser when two file apps exist) | 2 |
| 7 | EVD-l | First pencil stroke after a brush change hitches (p95 141 ms, worst 256 ms) | 2 |
| 8 | EVD-g | Bend (mesh warp) refuses paint: "paint cannot bend yet" | 5 |
| 9 | EVD-h | No liquify | 5 |
| 10 | EVD-i | The Overlay pill opens an old FadCam "Welcome Back!" box; no recorder control inside JoyBrush | 2 |
| - | EVD-j | Owner try of a recorded lecture (screen-capture consent is his tap) | 1 |

Total +33. Job by job: jobs 2, 3 and 4 all stop at step one, because a picture cannot get in (EVD-a, b, e).
Job 1 (sketch an idea) runs end to end.

## What worked smoothly (Note 9)

- **Five brush kinds on one layer, no refusal** (queue 1196 A): ink, HB pencil, watercolour wash, oil round and soft
  airbrush were painted one after another on one drawing with no clear in between. Frame gaps (p50 / p95):
  - ink 16.7 / 18.4 ms
  - airbrush 17.4 / 23.0 ms
  - oil 36.5 / 57.4 ms
  - pencil 20.4 / 41.1 ms
  - watercolour 57.4 / 80.4 ms (about 17 frames a second; already covered by ATL-e / MED rows)
- **Undo / redo:** undo, undo, redo took about 0.3-0.4 s a step.
- **Save:** a real save (49 paint tiles, 3.3 MB) took 762 ms. Reopening read it back in 1077 ms with
  0 of 49 paint tiles and 0 of 24 picture tiles different. Heap peaked at 82 of 512 MB.
- **Paint selection** (queue 1196 B, selectPaint bench): 14 passed, 0 failed, no refusals. Covered: clip inside the
  selection, the blob moved (paint where it went, none where it was), and the dim outside.
- **Free corners / perspective on a paint selection already exist** (`Homography.fromQuads`). The layer menu has blend,
  mask, duplicate, merge, flatten and clipping. Save and reopen work, and so do zoom, rotate and pan.
- **Logs:** no crash, OOM or memory refusal in any app run. The only refusal line was correct: "There is no paint
  inside that selection on this layer" after a loop over empty paper.

## Not checked

- Hand-drawn lasso, then move by finger: the scripted loop did not select (adb input cannot draw a real lasso path).
  The bench covers this, but by synthetic gestures.
- Two-finger zoom or rotate by hand: adb cannot do multi-touch.
- Brushes at large size on a photo: the 200 px bench case is a bench misuse that crashes the debug bench
  (`jb_bench_size_px` is only for replay cases; `BenchRunner.Spec` throws in `onCreate`). This is debug-only, not a
  user bug.
- The recording itself: the owner must tap Android's screen-capture consent, and the Note 20 is untouched.

## Evidence

- `tasks/screens/evd-everyday-20261216/files_menu_no_import.jpg`: Joybot → Files rows (queue 1197 R08).
- `tasks/screens/evd-everyday-20261216/overlay_pill_welcome_back.jpg`: the Capture page's Overlay pill (queue 1197 R11).
- `tasks/screens/evd-everyday-20261216/five_kinds_one_layer.jpg`: end of the five-kind run (queue 1196 A).
- Code:
  - `JoyBrushActivity` Open accepts only `.joybrush` / zip.
  - `ShareInActivity` files pictures into the folder.
  - `CanvasSelectionHost.canAdjustColour`.
  - `SelectController` "Bend works on lines".
  - `JbCanvasView` page = first layout size.
  - `core/brush/Push.kt`.
  - `LobbyFragment` Overlay → `OverlayLauncher.toggle`.

## Re-run 2026-12-17

The same four jobs against joy-creator 18bb5eb59, which has picture import, paste, page sizes and folder export
(8d7d34514), Bend and Adjust colour on paint (3482884ff), liquify (c1618f92b), the pencil fix (caa07b9b7), the
JoyBrush recorder and the lobby Overlay pill without its FadCam box (EVD-i). Note 9 queues `1210-evd-rerun-a` to
`1214-evd-rerun-d` (raw: `C:\Temp\phone-queue\results\121[0-4]-evd-*`); emulator `jb_everyday_collage` runs
50017148983 and 50019671330.

**What could not be driven on the Note 9.** adb cannot play a pen on Android 10: `input stylus` still arrives as a
finger, and once a pen has been seen one finger pans the page (by design, `JbCanvasView.fingersDraw`, Select's
`fingerSelects`). So strokes, the lasso, Bend, Adjust colour and liquify strokes by hand were not run on the
phone. They rest on the lanes' in-app Note 9 benches: `selectPaint` 17/0 incl. `bendPaint` and `recolourPaint`
(queue 1204) and jbpaint-liquify. The emulator, where fingers draw, did not take a scripted finger loop as a lasso
in two tries, so that route was stopped there.

### Ranked new hitches (how often he would hit them)

| Rank | Row | Hitch | Pts |
|---|---|---|---|
| 1 | EVD-q | Every New drawing stops at the size pop-up: a quick sketch costs an extra tap (owner's call) | 1 |
| 2 | EVD-m | Select reads only the current layer; in a collage each picture is its own layer, so a loop round another picture finds "no paint inside that selection on this layer" (code) | 2 |
| 3 | EVD-o | A brought-in photo is 80 paint tiles and a photo page 140; a selection lifts at most 64, so re-selecting a photo to move or Bend it is refused "too large" (code + Note 9 sizes) | 2 |
| 4 | EVD-n | Several pictures in at once: the last shows no box, though the notice says to drag it (one picture does show it) | 1 |
| 5 | EVD-p | A photo edit exports at 3344 x 2508, not the photo's 4000 x 3000 (8.4 MP page cap) | 2 |

### Job by job

- **Sketch:** works start to finish. The New drawing pop-up asks for a size first (EVD-q).
- **Photo edit:** a drawing from a 4000 x 3000 photo opens in about 3 s at 3344 x 2508, fitted to the screen.
  Export as JPEG goes straight into the Joy Creator folder in about 1.5 s with no save screen, at 3344 x 2508
  (EVD-p). Paint, select, Bend and colour were not run by hand (no pen).
- **Collage:** three 4000 x 3000 photos come in at once on three layers in 2.6-4.7 s, side by side. One photo onto
  a photo page lands at 2560 x 1920, selected with its box. With several, the box is missing (EVD-n). Moving or
  bending any picture other than the last means finding its layer first (EVD-m), and a whole photo is over the
  lift limit (EVD-o). Push, Pinch and Bloat are in the Smudge drawer.
- **Lecture:** works up to Android's consent. Joybot > Files > "Record the screen…" reaches "Start now" (backed
  out, never tapped) with no pill left behind. The lobby's Overlay pill starts the floating recorder with no
  "Welcome Back!" box and a second tap puts it away. The take itself is the owner's (EVD-j).

### Script lessons

- On the Note 9, read labels in ASCII only: the queue's screen dump turns "—" into "ΓÇö".
- The Bend and Done pills are drawn on the canvas but have screen-reader nodes ("Bend", "Done").
- After picking a brush the drawer closes itself, so a BACK then leaves JoyBrush.
- Undo with nothing selected takes back the whole import, which is one step.
