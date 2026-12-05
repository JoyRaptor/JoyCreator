# BRUSH-DRAG evidence, 2026-12-05

Job card: [BRUSH-DRAG](../../../jobs/BRUSH-DRAG_brush_button_drag_and_vector_defaults.md).

## Unibrush brushes as editable lines, Note 9 GPU
`note9_lineparity_unibrush22.log`: the `lineParity` bench (one stroke per brush kept as a line, then redrawn from its
record by two recolour edits and compared tile for tile) on all 22 Unibrush modes, build `79b5e9562`, a fresh unsaved
bench drawing. 22 of 22: kept as a line, redraw pixel-identical, one undo step per stroke and per edit (3 = the stroke
and the bench's two recolours), undo and redo walked. About 2.5 s per brush for the whole case; phone 27-28 °C, no
throttling. Command:

```
phone.ps1 start com.fadcam.beta/com.fadcam.joybrush.JoyBrushBenchActivity --es jb_bench lineParity \
  --es jb_bench_brushes unibrush:soft,unibrush:hard,...,unibrush:hatch --ez jb_lines true --ei jb_bench_runs 1
```

Before the bench fix (`79b5e9562`), every stroke was "refused at pen-down": the screen's start-up reset the lines flag
from the brush in hand after the bench had set it. Not a product fault (the product sets the flag from the brush on
every brush change), a bench one.

Not measured: editing or moving a very large Soft or Airbrush line (this stroke is the bench's moderate `slowC`).

## The brush button drag
- `n9_size_up.png`: Note 9, synthetic finger swipe up from the brush button: the size ring and "68 px", hint
  "Sideways onto the drawing: pick a colour". `n9_size_kept.png`: after the lift the strip shows the new size (110).
- `n9_colour.png`: a swipe sideways from the button: the eyedropper ring and the hint "Lift on the drawing to take its
  colour · back for size". `n9_colour_taken.png`: lifted on the paper: the brush disc and swatch take its white; the
  size stays 110 (it snapped back to that drag's start).
- `emulator_brush_drag_sheet.png`: cloud emulator run 47493959847 (phone profile, finger held down between shots with
  sendevent): up 6 → 9.5 px; sideways (strip back at 6, ring + hint); back inside (6.0, the colour dropped); up again
  7.4; lifted (7 kept); a sideways lift on the drawing takes the paper's white, size untouched; a tap opens the
  brushes. The last frame (hold) is inconclusive: the brushes drawer from the tap still covered the button. The hold is
  covered by `ToolStripBrushDragTest`, and the first emulator run (47492243305) opened the brush's settings when its
  press waited too long before moving.

Not tested: the sideways-and-back round trip on the Note 9 (`input swipe` is one straight line), a real S Pen, the
owner's own hand.
