# Note 20: pencil shading lost 1496 tiles (11-28, build ececb1d81)

**Owner's steps:** JoyBrush, Proto Pencil, size a little bigger. About 15 test strokes, then shading back and forth over
and over. The app seized, and the toast said "1496 squares of this drawing were lost by the graphics chip and are blank
now." This is the top job after the 12-04 reset.

**What the log shows** (raw logcat kept off git at `C:/Temp/note20-tilelost-20261128/logcat.txt`, since it holds device details):

1. **The media room never lets go.** `JoyBrushMediaAtlas: media room: N MB held, 0 tiles' dry water let go so far` climbs
   from 11 MB (23:27) to 1116 MB (23:41). Nothing is ever released, even though the pencil has no water.
2. **An undo step breaks first.** At 420 MB held (23:39:39) `endMediaStroke` throws
   `IllegalArgumentException: duplicate after texture ownership` at `UndoLog.Step.<init>` (UndoLog.kt:118, from
   GlPaintEngine.kt:7532 → MediaCanvas.end:693 → JbCanvasView.finishMediaStroke). It happens 3 times (23:39:39, 23:39:48, 23:40:12).
   One texture ends up owned twice, so a later free of one owner deletes a tile the other still uses.
3. **Tiles are gone.** From 23:41:44, `JoyBrushTiles: layer layer-1: tile texture N lost (… is texture false …)` appears 3862 times.
   The texture names no longer exist in GL.
4. **The Java heap runs out.** At 23:41:45 there is an `OutOfMemoryError` with a 512 MB growth limit, failing 256 KB allocations
   (tile-sized buffers), then "Skipped 557 frames". That's the seize he felt.
5. Temperatures were normal (AP 40.6 °C); it's not thermal.

**Likely chain:** an unbounded media-room hold on a long dry-media session, then a duplicate texture owner in the media
stroke's undo step, then double-freed tiles, then blank squares and heap exhaustion.

**For the fix session:**
- Write a failing-first host test: a long Proto Pencil shading session (many overlapping passes) must keep the media room
  bounded and never produce a duplicate owner in `UndoLog.Step`.
- Prove it on the Note 9 by replaying his kind of session: many back-and-forth passes at a bigger size, with
  `media room` logging, for longer than 14 minutes.
- Find out why dry media never lets go. ATLAS-SOLID and the wet-sheet "let go" path may not cover pencil.
- Check whether autosave wrote the blank tiles over good ones. The kept-copy restore (Library → item →
  "Bring back an earlier copy") is the owner's way back.

Related: [ATLAS-SOLID card](../../jobs/ATLAS-SOLID_never_refuse.md), lost-tile cause was open there since 11-10.
