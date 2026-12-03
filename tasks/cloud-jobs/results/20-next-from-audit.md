Picked: Preview zoom and a Fit-preview button (SpriteLab, audit table row 10, SPRITELAB_PARITY)

Slot 7 (queue 47). The ranked list and most small rows were already built or taken by earlier branches (capture, export range, bookmarks,
Library, scrubber, routing, before/after, keys, bulk name, FadCam slices, symmetry undo, luma key, layer names). Tuft tuning (JoyBrush
row 29) cannot be built: its orphan file never landed. "Retire AvatarToggleView" waits on an owner call. So I took this untaken row.

**What was wrong:** the Sprite editor's preview could not be zoomed, so you could not check a small detail (a pixel of alignment,
an onion ghost) up close, and there was no one-tap way back to the whole frame.

**What changed**
- `app/.../sprite/PreviewZoom.java`: small pure class for the zoom (100% to 800%, steps 150/200/300/400/600/800), the pan
  (clamped so the picture always fills the box), pinch-about-a-finger and Fit.
- `SpriteSheetEditorActivity.CellCyclePreview`: four buttons in the preview corner: minus, a percent readout (tap = Fit,
  back to 100%), plus, and a hand. The picture is drawn zoomed; the frame readout and buttons stay put. With the hand on, one finger
  slides the view and a pinch zooms the view (otherwise a pinch resizes the frame and a drag moves it, as before). Dragging a
  zoomed frame moves it by the matching smaller amount so it follows the finger. Zoom resets when a sheet is loaded.
  Hover labels on all four buttons (`strings_hover_puppet.xml`).
- Looking around does not touch the sheet, so there is no undo step; frame edits keep their one-step-per-gesture behaviour.
- `tools/jvm-harness/PreviewZoomTest.java`, `run-preview-zoom.sh`; STATE row; audit row marked built.

**Test:** failing first: the test could not build on old code (`results/20-preview-zoom-fail-first.txt`: file not found
`PreviewZoom.java`). After: `PreviewZoomTest: all passed`; `SpriteKeysTest` still passes; `:app:compileDefaultDebugJavaWithJavac` passes.

**Needs the real phone (Note 9):** the corner buttons' size and look, hand mode drag and pinch, that a zoomed drag follows the finger,
hover labels with a stylus. The drawing and touch code is compile-checked only, not run.

**Not done:** other languages use the English hover text (no translations yet); no help topic yet (help pending); no pinch-to-zoom
without the hand on, because a pinch already resizes the frame.
