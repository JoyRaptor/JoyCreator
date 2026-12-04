# Sprite warp net looks detached (owner 10-15, STU-4)

**What you saw:** the box and bend dots did not sit on the sprite.

**Two causes found and fixed**
1. A flipped sprite (or title) was drawn mirrored, but its box and bend dots were not. Dragging a dot on the left
   moved the picture on the right.
2. Pulling the top-left or bottom-left corner of a sprite or title out of shape could resize or move it instead of
   bending that corner, so the corner ran away from the finger.

Flipped sprites can now also be corner-pulled (before, the drag was refused).

**Changed:** `transform/AffineTransformHost`, `TransformQuad.relabelMirrored`, the sprite and title hookups in
`FaditorEditorActivity`.

**Tests:** `bash tools/jvm-harness/run-flipped-handles.sh` drives the real host. Old code: 37 failures
(`sprites-flipped-handles-fail-first.txt`). New code: all pass. Neighbours pass: pinbudget, speck, specq, specr,
spect, clipwarp, mesh, rotation, scalesnap.

**Not checked:** on the Note 9. Flip a sprite, turn Bend on, drag a dot; then pull each corner. Whether his 10-15
report was one of these two is not confirmed: the report has no steps or picture.
