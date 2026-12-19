# JoyBrush ledger: smaller fixes for Opus or Sonnet sessions

Kept by the Atlas / wet-sheet session (Claude Fable 5.2) from 2026-11-10. Each line is a job a mid-tier model can do in
one sitting. **Found by reading the code on the date given, not each tried in the app: check before you fix**
(`tasks/AGENT_START.md`, "Check your sources are current"). Tick a line and add the commit when it lands.

The owner's bar for all of them (2026-11-10): his three-year-old picks any brush and makes a mark. She is never turned away
for the wrong brush or the wrong layer. His rule for how: **an automatic guess keeps a way back** (do the sensible thing,
then offer one tap to change it); never a sentence that explains a rule.

## A. Strokes that are refused today (the "any brush, any layer" list)

Found 2026-11-10 at `e9b1dfb16`. Sentences are in `joybrush/androidkit/.../JbCanvasView.kt` unless said.

| # | Today | What should happen instead |
|---|---|---|
| A1 | Pencil, watercolour, oil, smudge, push or wet paint on an ink layer: "... an ink layer has no pixels for them" (`core/brush/BrushRules.refusalFor`) | Paint on a paint layer: the nearest one above, or a new one made above the ink layer and selected. One-tap way back: undo removes the layer with the stroke |
| A2 | Realistic paint while a layer's mask is selected: "A mask is painted with paint brushes..." (line ~1929) | Paint on the layer itself and leave the mask selection as it was, or switch the selection to the layer |
| ~~A3~~ | ~~Painting on a hidden layer~~ | **Done 11-13 (JBX-05, screens lane):** the layer is shown and painted, with one notice ("... was hidden, so it is shown again for your paint."). Showing stays outside Undo (JB-2.04 Decision 7), so Undo takes the stroke and leaves the layer shown; Hide is the way back. Tests: `StrokeGuessNotRefusalTest`, `FillPenDispatchTest` |
| A4 | Symmetry with tuft, watercolour or fill: "Symmetry is not available for this brush." (`core/symmetry/SymmetryLanes.refusalFor`) | Watercolour: works on the wet sheet once it is the default (remove WATERCOLOUR from the refusal then). Tuft and fill: paint the plain stroke, or build the lanes |
| ~~A5~~ | ~~Fill pen with a mask selected~~ | **Done 11-13 (JBX-05):** that one fill goes to the layer's own pixels; the mask stays selected for the next brush; one notice says so |
| ~~A6~~ | ~~Multiply or screen brush on a mask~~ | **Done 11-13 (JBX-05):** the glaze paints the layer itself, the mask stays selected, one notice. Media brushes with a glaze blend still meet A2 (engine lane) |
| A7 | Realistic paint where editable lines cross: "Realistic paint can't go where editable lines are yet" (`GlPaintEngine.writableMediaTiles`, a `check`, so it surfaces as a stopped stroke) | Larger job (K26 on the JoyBrush roadmap); until then paint on a new layer above |
| ~~A8~~ | ~~Screen-width wire brushes~~ | **Done 11-13 (JBX-06):** `BrushShelf.paintsToday` leaves Unibrush wire brushes off every shelf (the older Wire line brush paints and stays); one still in hand says "This wire brush can't paint yet. Pick another brush from the drawer." |
| ~~A9~~ | ~~"Turn tiling off to use <tool>"~~ | **Done 11-13 (screens lane, with the paint-engine session's OK):** tiling turns off ahead of the stroke on the GL queue and the stroke paints; one sentence names the way back (Tap Tile); not an undo step. Tablet: pencil, watercolour, oil |
| A10 | "This phone has room for N layers..." (~1252) | Keep (a real limit), but check the wording against the no-jargon rule |
| A11 | Symmetry with pencil or oil in the atlas: "Symmetry is not available for pencil, watercolour and oil on this build." (`MediaCanvas.begin`) | The atlas has no edge to pin: build the lanes without a pin, as the wet sheet does (`MediaCanvas.beginOnSheet`) | **DONE in code 11-11 (2a23c082e, checked 11-13):** symmetry for pencil and oil in the atlas, every copy its own lane with no pin; phone use by the owner not recorded. Watercolour already symmetric on the wet sheet.

## B. Small features

| # | Job | Notes |
|---|---|---|
| B1 | **Zoom readout.** While pinching, show the zoom as a percent in the house style, fading out after; a gentle detent at 100 % | Owner's idea 2026-11-10. 100 % is life size on the Notes (20 px per mm of paper; the screens are about 20.3 px per mm), so say so in its hover label. No readout exists today (grep 2026-11-10). `JbCanvasView.requestRender` already publishes the zoom |
| B2 | A "back to 100 %" gesture or button next to the readout | Check what double-tap already does first |

## C. Wet sheet follow-ups (after it is the default)

Design and limits: `tasks/joybrush/specs/WET_SHEET_20261110.md`. Each item below is self-contained work for Opus or Sonnet.
The big pieces (carrying wet paint over when the view moves, printing with the paper's fine grain, toning down lift) stay
with the session that built the sheet; they are on the job card, not here.

| # | What the person meets today | What to build | Where |
|---|---|---|---|
| ~~C1~~ | ~~The autosave 30 s after the last stroke dries a wash that is still wet~~ | **Done 2026-11-11** (8188b9791): `snapshot(keepWet)` and `GlPaintEngine.withOverlayStamped`; Note 9: a save taken wet left the wash running, and a stamped save matched the real print byte for byte | |
| C2 | After very many big wet strokes without a pause, Undo stops at a stroke (the sheet's copies passed 128 MB) but the Undo button still looks live | Report "nothing more to undo" from `GlPaintEngine` when `sheetUndoBlocked` says so (`canUndo` as the UI reads it), and say the usual trimmed-history sentence once (`UndoLog.trimmedSentence`) | `GlPaintEngine.undoStep`, `JbCanvasView.reportHistory` |
| ~~C3~~ | ~~Zoomed far out over fine pencil hatching, a wet wash's colour is computed against a slightly noisy copy of what is under it~~ | **Done 2026-12-19** (aafc4571f): a ground cell wider than 1.25 document px is drawn through `jb_tile.frag` JB_BOX, a 4 x 4 average of its footprint; Note 9 at zoom 0.2, HB under a Wash: same picture as before (0.4 % of pixels, run to run 0.2 %) | `GlPaintEngine.layerLookInto`, `WetSheet.refresh` |
| ~~C4~~ | ~~A wash on a layer with a blend mode, a mask or a clip is drawn plain over the layer until it dries~~ | **Done 2026-12-19** (022cac8a4): the composited path stamps the wash into temporary copies of the layer's tiles (`GlPaintEngine.stampOverlays`) and composes those through the blend, mask and clip; Note 9, a blue wash on a Difference layer: before, blue while wet and orange once dried; after, orange both, wet and dried identical | `GlPaintEngine.drawComposited`, `renderStrokePreviews` |
| C5 | Every phone gets the same water grid (1280 cells along the screen, 896 on Fast) | Pick it from what the phone manages: the sheet already knows whether it keeps the clock's pace (`WetSheetMath.Pace`). Raise `WetSheet.longCells` for the next sheet when there is room for twice the steps, lower it when a full-screen wash runs under two thirds of the clock. Keep the owner's Detailed / Fast switch as the override | `WetSheet`, `WetSheetMath` |
| C6 | Watercolour on a layer that has editable lines still uses the old water in the atlas (squares possible on big washes). **Animation frames: done 2026-11-13** (spec rule 17: the sheet has a plane, drawn and printed only where that plane owns the pixels) | Print through the item-safe path on layers with lines. Not small: it needs the recorded-line engine, which has no owner since Codex left (2026-11-13). Take it only with that engine's files claimed on the BOARD | `MediaCanvas.begin` (`layerHasLines`), `GlPaintEngine.printOverlay`, `layerLookInto` |
| C7 | (The Wash evenness and Paper grain rows and "Dry the wash now" were added 11-11.) The speed running water may reach is fixed (2.7 mm/s, as approved in the lab) | A "Water speed" row in the ⋯ menu stepping `WetSheet.flowSpeed` through 0.5, 1, 1.5, 2 (the step rule already follows it: `WetSheetMath.maxDt`). Film each on the Note 9; above 1 the water needs more steps a frame | `JoyBrushActivity.moreMenu`, `JbCanvasView` |
| C8 | Nothing shows while the sheet prints a very large wash (a few hundred tiles in one frame) | Measure the print on the Note 9 (`JoyBrushSheet: printed` log line, frame time); if a frame passes about 50 ms, print over several frames (tiles in batches, the overlay clipped to what is still unprinted) | `WetSheet.print`, `GlPaintEngine.printOverlay` |

| C9 | The very first wash after opening a drawing can hitch while the sheet's textures and programs are made | Read the `JoyBrushSheet: sheet made: W x H cells in N ms` line on the Note 9 (added 2026-11-13; the sheet's own programs are already built at the stroke's start, `MediaLayerEngine.prewarmSheet`). If N passes about 80 ms, make the sheet when a watercolour brush is picked instead of at the first touch | `WetSheet.begin`, `JbCanvasView` brush change |
| ~~C10~~ | ~~The tail of a frame copies the sheet's look once more than it needs (seen in the 11-13 speed profile, a few ms a frame on the fine grid)~~ | **Measured and declined 2026-12-19**: Note 9 profile (queue 1004): `wet.tail` 3-4.7 ms a frame is the odd-step copy of state 1 into state 0 over the job's parts, which keeps both halves equal outside the next job's parts; dropping it would leave stale water there. No other extra look copy found | `WetSheet.refresh`, `MediaLayerEngine.sheetRender` |

## E. Oil follow-ups (2026-11-13)

Card: `tasks/jobs/OIL-KNIFE_real_knife_and_glop.md`. The lab draws oil on the PC again (`node tools/media_render.js out.png "test=oilover&tool=Oil round"`; `?pb=pull:0` retunes every hair brush).

| # | What the person meets today | What to build | Where |
|---|---|---|---|
| E1 | Palette knife 1 (the trowel) still leaves a hard line where it crosses wet paint; the hair brushes now pull the colour along | Its pull costs 17 % a step on the Note 9 as written (two more surface reads a pixel). Try reading the pulled paint only where the trowel's cover is above a threshold, or at half the rate, and measure `paste.frame / paste.steps` before and after | `jb_paste_dab.frag` (`u_pull`), `Paste.kt` Palette knife 1 |
| E2 | The pull moves colour only; thick paint is not heaped up ahead of the brush or left in a ridge where it stops | Owner's words 11-11: "if thick the paint would be pulled as something went across". Moving thickness with the colour flattened every ridge to the canvas weave (tried 11-13). A bow wave needs its own small term: a share of the thickness above the brush's underside pushed ahead along the travel, kept off the canvas grain | `jb_paste_dab.frag`, lab sheets `oilover`, `oildirty` |

## F. Found 2026-11-14

| # | What the person meets | State |
|---|---|---|
| F1 | Brush drawer previews of pencils blank and lilac, oils salmon on lilac (Note 9) | **Fixed 11-14**: the media engine's empty texture is given its zeros (`MediaLayerEngine.emptyTex`); stored pictures replaced (`BrushPreviewKey.RENDERER_VERSION` 3). [Before and after](evidence/preview-lilac-20261114/README.md) |
| ~~F2~~ | ~~A reopened drawing's pencil, watercolour and oil are a picture~~ | **Fixed 11-15**: saves keep the paint of ordinary layers again, the newest 128 MB of it (a quarter of the app's heap) as paint and older paint as its picture. Drawings saved between 10-11 and 11-15 stay pictures. Numbers and what is left (a save that rewrites only what changed): [ATLAS-SOLID](../jobs/ATLAS-SOLID_never_refuse.md), "11-14 and 11-15" |
| F3 | The hover outline under the pen: knives and oil brushes now have their real shape (`core/media/HoverFootprint`); pencils and watercolour still a circle | Give `HoverFootprint.outline` the stick's contact (the lead's side at a tilt) and the watercolour brush's belly |
| F4 | `Paste.kt` has one stray line ending (`) {` then CR CR LF, about line 131) and is stored with CRLF; cleaning it makes git rewrite every line (`* text=auto`) | Normalise the file on a quiet day, announced on the BOARD, in a commit of its own; until then edit it byte for byte |

## D. Paused work passed on by the launch-push session (2026-11-10)

Not this session's, recorded so it is not lost; the BOARD's "Paused work" table is the place of record.

- Studio bug batch (five Studio bugs and Joybot's add-a-marker undo): branch `claude/studio-bugs-20261110-f15370`, not on `joy-creator`.
- The rest of UI-1 (fullscreen camera preview, old Studio project list, Home sideways layout, Records sidebar): branch `claude/ui1-leftovers-20261110-38909d`, not on `joy-creator`.
- Restart sentence: "Continue the 11-10 launch push: check the two claude/*-20261110 branches and the Paused work table in tasks/BOARD.md."
