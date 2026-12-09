# STU-1 corner pin and ducking, Note 9, 2026-12-09

Build: `joy-creator` e21606b73 for the overlap and ducking checks; the text and picture corner pins ran on the build installed before it (12-08 land, d53748d93), and the sprite pin on the build another worker installed at 06:06. Project: "Restore video test" (throwaway). Every edit was undone afterwards, ending at undo count 49.

## Corner pin (STU-1a)
- **Text "hello 2"** (rotated, with Bend): long-press a corner to open the role ring, pick **Free**, drag the corner. The preview bends, and a one-frame PNG export (720x1280) matches it: the "e" sits at about 0.63,0.42 in the preview and 0.64,0.41 in the export. Undo says "Undid: Distort overlay".
- **Picture layer** (star grid, top IMG lane): same steps (`role_ring_free.png`). The preview shows a clear perspective bend (`picture_free_corner_preview.png`), and the exported frame has the same bend (`picture_free_corner_export_frame.png`). Undo restores the square (`picture_after_undo.png`).
- **Sprite "Starguy"** (flipped, rotated, off-centre): the ring names the on-screen top-right corner "bottom-right" (`sprite_role_ring.png`). Free, drag: the preview stretches the sprite toward the corner, and the exported frame has the same shape and place (`sprite_free_corner_preview_vs_export.png`: preview left, export right). Undo restores (count back to 49).
- Side find: the text "hello 2" shows bright in the paused preview and faint in the export at 0 s. It has a per-letter Neon flicker entrance, so the export draws the entrance state. Logged as POINTS STU-1g.

## Ducking (STU-1b)
- The "Audio" lane (the FadCam_20260621_145235 sound, split into two clips) carries the 17-key "Duck under" envelope from 11-24: it drops to 25% under the voice.
- Lane menu > Solo (`duck_lane_solo.png`), then Export > audio only. The export was compared with the source file x the lane volume (113%), window by window (`duck_env.py`, output `duck_measure.txt`):
  - where the envelope is at 25%: **-12.1 dB** (expected -12.0)
  - where it is at 100%: **-0.1 dB** (expected 0)
  - median error over 147 windows of 0.1 s: **0.1 dB**
- So the export applies the duck exactly as drawn. Whether the dip *sounds* right is for the owner's ear.
- "24.41 s" fade readout: explained 11-23 and 12-04 (a squared slider; its far end on a 48.8 s clip). No new phone check.

## Overlap clock follow-up (STU-5, dd398595d)
- "Agent overlap test" opens at 00:11. Unticking "Clips overlap at transitions" changes the total to **00:12** at once (`overlap_untick_total_00-12.png`). Undo brings back 00:11.
