# GOTO-1: JoyBrush becomes the go-to for photos, collages and lecture notes

**Milestone:** JoyBrush everyday  ·  **State:** 🔨  ·  **Owner:** jb-goto (side session of the orchestrator)  ·  **Checked:** 2026-12-17 against `47e06c3b7`

## Why it matters (for the user)
The owner ruled on 12-16 that JoyBrush must replace Infinite Painter and Concepts for his everyday jobs: edit a photo,
make a collage from several pictures, label lecture scribbles. On 12-17 he picked these five gaps as next.

## Done when
- [x] GOTO-a (landed 12-17, emulator jb_gradient run 50190234930; owner try owed) Gradient fill: linear and radial, two or more colours; into a selection, the whole layer, or the shape under a bucket tap. Holding the bucket opens its settings.
- [ ] GOTO-b Photo adjustments: brightness/contrast, levels, temperature/tint beside the existing hue/saturation; live preview, one undo step each, selection or whole layer.
- [ ] GOTO-c Distort: four-corner perspective and grid warp on a picture, proven on the emulator; one-tap way in.
- [ ] GOTO-d Editable text object: words, font, size, colour; re-editable until Flatten; exports correctly.
- [ ] GOTO-e Clone brush with a source point (long-press sets it) and a heal / spot-remove brush.
- [ ] Each: hover labels, Joybot help topic, STATE row, emulator or phone screenshots, landed on its own.

## Where it stands (inventory 2026-12-17, code read)
| Item | Exists | Missing |
|---|---|---|
| Adjustments | Select > More > Adjust colour: hue, saturation, brightness sliders (`SelectController.showAdjust`), live GPU preview (`jb_tile.frag` JB_HSB), one step (`SelectionColour.shiftTiles`, `PaintFloat.planRecolour`); whole layer through Select settings > Select all paint (EVD-c, jb-lines 3482884ff) | contrast, levels/curves, temperature/tint. Studio's maths to borrow: `ColorGradeParams`, `EffectStack.toEffects` (temperature), `FxRegistry.BODY_LEVELS` |
| Clone / heal | nothing in JoyBrush or Studio | all of it. Route: a new pixel-reading engine beside smudge and liquify (`BrushRules.READS_PIXELS`, `GlPaintEngine.beginStrokeBuffer`) |
| Distort / warp | Select box is Studio's `TransformOverlayView` (clean style): a tap pins a corner (FREE, at most two at once), dragging a pinned corner moves it alone, the quad becomes a full homography (`Homography.fromQuads`) and paint resamples through it; long-press a corner > ring W "Bend" = 3x3 net on lines, paint and pictures (`Resample.warpMesh`, EVD-g). Actions sit above the box, the rotate knob below (Concepts rule) | a one-tap way into four free corners; a picture proof |
| Text | Text button: TextLab look picked, words typed, baked to paint at once (`text/TextTool.kt`, W1-P037), floats in the Select box | an editable object (no text or picture layer kind in `DocModel`; the document board's data-plus-underlay pattern is the model to copy) |
| Gradient | tap fill (`JbCanvasView.tapFill`, `FloodFill`), fill pen, selection Fill; all go through `MaskPaint` and `FillPenRaster.plan`, one step via `replaceTiles(FillRequest)` | any gradient in paint. Studio's `GradientRamp` / `FxRegistry.gradient_fill` are GLSL for video, not reusable for tiles directly |

## What is left
- [x] GOTO-a: core `GradientShade` (stops, linear/radial, dithered), `MaskPaint` per-pixel colour, `FillRequest` shade for line planes; bucket settings pop-up on hold (Solid / Linear / Radial, colours); drag = gradient axis; a bucket drag or tap with a paint selection up fills the selection (the row's Fill button stays flat colour); whole layer.
- [ ] GOTO-b
- [ ] GOTO-c
- [ ] GOTO-d
- [ ] GOTO-e

## Files and traps
- Shared with jb-lines (Select: `SelectController`, `SelectTool`, `PaintLift`), jb-paint (`GlPaintEngine` strokes), jb-tools (activity). Check `tasks/BOARD.md` before each item.
- `MaskPaint` is shared by the fill pen, tap fill and selection Fill: keep the solid path byte-identical (its golden tests).
