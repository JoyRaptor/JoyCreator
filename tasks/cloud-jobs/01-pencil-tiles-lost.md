# Job 01: pencil shading blanks squares (top bug)

Read the findings first: `tasks/joybrush/reviews/NOTE20_PENCIL_TILES_LOST_20261128.md`.

**In short:** on the owner's Note 20, Proto Pencil at a slightly bigger size, ~15 strokes, then long back-and-forth shading.
1. The log line `JoyBrushMediaAtlas: media room: N MB held, 0 tiles' dry water let go so far` grew from 11 MB to 1116 MB.
   Nothing was ever released, although pencil has no water.
2. At ~420 MB, `GlPaintEngine.endMediaStroke` threw `IllegalArgumentException: duplicate after texture ownership` in
   `UndoLog.Step.<init>`, three times. One texture is listed as the "after" of two changes in one media stroke.
3. Then 3862 `tile texture N lost (… is texture false …)` lines appeared, meaning tiles were deleted while still in use, and the
   Java heap ran out (512 MB limit).

**Do, in this order (two separate fixes, two commits each: failing test, then fix):**
- **A. The duplicate owner.** Find how one media stroke can record the same texture as the `after` of two `TileChange`s.
  Look at `GlPaintEngine` media copy-on-write, `MediaStrokeChanges` (`addDrops`), `dropStalePayload`, `recycleLayerTex` and texture
  reuse from a pool while the stroke is still open. Write a host test in the JoyBrush core or androidkit test set that builds that
  sequence and hits the `require`. Fix the cause. Never weaken the `require` in `UndoLog.Step`: it is the safety net.
- **B. The media room never lets go for dry media.** Find why the "let go" path (dry water / media room budget) never releases
  pencil tiles. Make a long dry-media session stay bounded, with a test that runs many overlapping strokes and asserts the held
  amount levels off.

If B turns out to be large, finish A properly and write B up precisely in the result note instead of half-doing it.

**Phone check owed (write it in the result note):** on the Note 9, Proto Pencil, a bigger size, about 15 minutes of
back-and-forth shading with `media room` logging. Held memory should level off, with no duplicate-owner error and no
lost tiles. Then run all the media brushes against the same-hour main (house rule for any media window change).
