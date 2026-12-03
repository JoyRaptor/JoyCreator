Picked: Export SVG for editable-line drawings, the SVG half of audit JoyBrush table row 9 (JBX-19) (JoyBrush; queue position 74, slot 4. Ranked items 1-15 all had a result note or an open branch, so I took the next unclaimed row)

# Job 20 result (run 47176455720)

## What was wrong
JoyBrush could already turn recorded lines into SVG outlines in its core, but nothing used it. There was no way to get a vector file out of a drawing.

## What changed
- `joybrush/androidkit/.../io/SvgDrawingExport.kt` (new): walks a board (or the whole drawing), bottom layer first, shifts coordinates so the board's top-left is 0,0, scales fills by layer opacity, and calls the core `LineSvg`. It never drops anything quietly: hidden or 0% layers, paint pixels, blend modes, and lines the core refuses (erasers, watercolour, image tips) are each named in a plain-words warning shown after export. A drawing with no writable line is refused in words.
- `JoyBrushActivity.kt`: a new "Export as SVG ›" row in the Export menu. It uses the "This board / Whole drawing" choice already made there and opens the file picker with a `.svg` name. The choice survives rotation (`png_svg`). Existing PNG / layered export is untouched.
- `tasks/STATE.md` row, audit row 9 and the JoyBrush roadmap EXPORT-FORMATS row updated.

## Tests
- Failed first: `20-svg-export-fail-first.txt` (the new `SvgDrawingExportTest` did not compile on today's code, since `SvgDrawingExport` did not exist).
- Then passed: 7 of 7 (`20-svg-export-pass.txt`): one path per line in layer order, board offset, hidden layers named, layer opacity, paint warning, eraser skipped and named, no-lines refusal.
- Full `:androidkit:test` suite: green. `:joybrush-android:compileDebugKotlin` and `:app:compileDefaultDebugJavaWithJavac`: compile with no errors (a first combined run hit a Gradle config glitch, "Already watching path"; re-run alone, it was clean).

## Needs the real phone (Note 9)
Open the Export menu, tap "Export as SVG", save, open the file in a browser or Krita/Inkscape and check the lines match; check the toast that names what was left out. Not seen on a device.

## Not done
PSD and JPEG/WebP export (rest of row 9). SVG has no paper background (transparent). Joybot help text for the new row is pending.
