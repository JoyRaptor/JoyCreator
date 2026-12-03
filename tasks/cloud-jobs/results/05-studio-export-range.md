# Job 05: Studio export a range (result)

**What was wrong:** The export sheet only had an "Export a range" tick box with two typed boxes, and it was hidden when
you came from the timeline marks. There was no "playhead to the end" choice and no live length, so the only quick route was
exporting from the bookmarks.

**What changed**
- `app/.../export/ExportRange.java` (new): the range choices as pure logic. Whole project, playhead to end, start to
  playhead, a marked region, or Custom From/To (m:ss.mmm or seconds). It clamps to the project and rejects To ≤ From,
  bad text, and an empty span (playhead at 0 or at the end, a region past the end). It hands the existing range export the same
  start/end it already took, so there is no second exporter.
- `FaditorEditorActivity.showExportConfirmation`: the tick box is now a "Range" row of flat pills (cyan for the chosen one;
  one pill per marked region; each pill has a hover label). Custom shows From/To, prefilled with the playhead and the
  end. A live line shows "Exports <length>" or a plain error. The Export button refuses a bad range and keeps the sheet open.
  Single-frame export stays exclusive with a range. The row is hidden for a marks-popup region batch, which has its own ranges.
- `strings_studio_polish.xml`: new English strings (other languages fall back to English for the new ones; the old
  "Export a range" label in them now reads as the row title).
- `tools/jvm-harness/ExportRangeTest.java` + `run-exportrange.sh`: 22 checks.

**Test:** first run, before `ExportRange` existed: compile failed (40 errors, class missing). After: `ALL GREEN (22)`.
Neighbours `run-topbar.sh` and `run-undosteps.sh` pass; `run-exportsafe.sh` could not run here (needs jars not in this
runner's Gradle cache). `./gradlew :app:compileDefaultDebugJavaWithJavac` succeeds.

**Needs the real phone (Note 9):** export "playhead to end" from the middle of a project and check the file length matches the
line the sheet showed. Also check the pill row looks right on the sheet and scrolls when there are many regions.

**Not done:** no `tasks/STATE.md` / roadmap row update (the reviewing session should add it); the new strings are not translated.
