Picked: Brushes from installed Joy packs on JoyBrush's shelf, PACK-1 / JBX-48 (JoyBrush, audit JoyBrush table row 10; queue position 5)

Most of the ranked list is already built or taken (items 1-10 have result notes, 11-15 were built in slices, 13 waits on the
owner). Several audit rows I looked at first were stale (Joybot tricks, VisLab unreadable-look fallback, tablet puppet drawer
are already landed), so I took row 10, which a grep confirmed was open.

**What was wrong:** Joy packs can carry `brush` entries, but JoyBrush never read them. Installing a brush pack changed nothing
in the brush drawer.

**What changed:**
- `joybrush-android/.../library/SuppliesBrushes.kt`: new `loadPacks` reads every installed pack's brush files through
  `PackShelf`. `load` now returns pack brushes first, then the person's own (old behaviour is `loadOwn`). Names read
  "Soft pencil · Film pack"; ids include the pack id (still under `supplies.`, so a saved tool holding one is restored).
  Nothing is written or copied; a broken, missing or removed pack brush is skipped.
- `SuppliesBrushesTest`: three new tests. Docs: STATE row, audit row 10, PACK-1 card.

**Test, failing first then passing:** before the code, 3 of 7 tests failed (`tasks/cloud-jobs/results/20-packbrushes-fail-first.txt`);
after, all pass (`...-pass.txt` is empty because the quiet run printed nothing). The other `library` and brush-chrome suites pass,
and `:app:compileDefaultDebugJavaWithJavac` succeeds.

**Still needs the Note 9:** install a pack with a `.brush.json`, open the brush drawer, check it is on the Imported shelf and paints.

**Not done:** papers and palettes (JoyBrush has no shelf for them); "edit makes your own copy" and proving a drawing keeps a
pack brush after the pack is removed; the Joybot help topic.
