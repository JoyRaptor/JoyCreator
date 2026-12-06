# JoyBrush leftovers, 2026-12-05 (L4, L5, EXPORT-FORMATS, PLAIN-ERRORS)

Code on `joy-creator` at f2c35462b (branch `claude/jb-leftovers-783598`). By Claude Opus 5.5.

## Tests (cloud)

| Change | Failing first | Passing |
|---|---|---|
| L4 last-view Library picture (`ThumbFrame`, `DrawingLibrary.thumbnailOf(contents, view)`, the shown view passed from `JoyBrushActivity.beginSave` to `DrawingLibrary.onSaved`) | 4ddb9bca4: 5 tests failed on a stub that always picked the whole board (the 3 fall-back tests passed, as designed) | 05238ec24: jb-android 750 / 0 |
| PLAIN-ERRORS (`ArchivePlain`, `JbArchive` open/save doors, `PlainWords`) | 1a46e070c: 5 of 6 `ArchivePlainTest` failed (the stream-reader-unchanged test passed, as designed); 1 `PlainWordsTest` failed | 05238ec24: jb-core 3110 / 0 (4 skipped), jb-androidkit 1480 / 0, jb-android 750 / 0 |

Rebased onto `joy-creator` with no JoyBrush code change upstream between 05238ec24 and f2c35462b.

## Cloud emulator (phone profile, 1080 x 2220, API 29), run 47568510114, script `jb_leftovers`

![symmetry](emulator-symmetry-undo-strip.png)

Left to right: symmetry on (line through the middle); after a finger drag on the line's body (moved right); Undo (back);
Redo (right again); Undo (back); after an adb "stylus" swipe on the line (it slid along itself).

- **Line moves are Undo steps (JBX-04): PASS.** Each Undo and Redo moved the line by exactly the drag.
- **Pen on the line paints (JBX-03): NOT CHECKABLE HERE.** On Android 10, `input stylus swipe` arrives with tool type
  finger, and `GuideOverlayView.bodyGrabsFor` lets a finger take the line, which it did. The test tablet (Android 15)
  reported adb's pen as a pen on 11-13 and passed. The owner's own S Pen try stays owed.

![export](emulator-export-psd-svg-strip.png)

Left to right: the Export menu (This board / Whole drawing, Flat picture / Layered file, Choose a format, Export as SVG,
Export as Photoshop (PSD), JPEG, WebP: one menu); the save screen for "Board 1.psd"; back in JoyBrush; the save screen
for "Board 1.svg" with **Board 1.psd, 533 KB** now in Downloads; back in JoyBrush.

- **PSD: PASS** (the file was written; the media scanner logged `Download/Board 1.psd`). Not opened in a desktop app.
- **SVG on a blank drawing: no file, as designed** (`SvgDrawingExport` refuses a drawing with no writable line). The
  refusal's words were not captured (the message had gone by the next shot).

## Note 9 (12-05 19:13-19:35, build 05238ec24 installed over the 19:10 build, phone lock held throughout)

Battery temperature fell from 35.0 °C to 32.0 °C over the run (logged every 30 s), so the run caused no heat load.

![symmetry on the Note 9](note9-symmetry-undo-strip.jpg)

Left to right: symmetry on; a finger drag on the line's body (moved right); Undo (back); Redo (right); Undo (back).

- **Line moves are Undo steps (JBX-04): PASS on the real phone.** The screenshots after the drag and after the Redo
  are byte-for-byte the same size, as are the two after Undo.
- **Pen on the line (JBX-03): not drivable by an agent here.** adb's "stylus" arrives as a finger on Android 10, and
  this phone is not rooted, so writing raw pen events to the S Pen digitizer is refused ("Permission denied"). The
  owner's own S Pen try stays owed.
- **L4 last-view Library picture: not drivable by an agent here.** A pen has been used on this phone, so one finger
  only moves the view and never paints (JB-2.02, as designed), and adb cannot make a two-finger pinch to zoom. The
  host tests (`ThumbFrameTest`, `ThumbnailLastViewTest`) stand; the owner's look is owed: draw in a corner, zoom in on
  it, go back to the drawings list, and the picture should be that corner.

![export on the Note 9](note9-export-strip.jpg)

- **Export menu: one menu** with Export as SVG, Photoshop (PSD), JPEG and WebP rows (left).
- **PSD, This board: PASS.** It wrote `TEST_board_psd.psd`, 15 MB (the paper at full size), starting with the
  Photoshop signature `8BPS`. Not opened in a desktop app.
- **PSD, Whole drawing, blank drawing: refused in plain words** ("Couldn't export. Your drawing is safe. nothing is
  drawn yet, so there is nothing to export", right) **but it left an empty 0-byte file in Downloads.** Android's save
  screen makes the file before the picture is made. Fixed in 3c5df8183 (`ExportWrite.prepare`: a refusal removes
  that empty file; `ExportWriteTest`, failing first on 0d1841a9e; jb-android 753 / 0 on 3c5df8183). Not yet re-checked on the phone. The two empty
  test files were deleted from the phone by hand.
- Seen in passing, not fixed here: the symmetry line and its handles draw on top of Joybot's panel and the Export
  menu, and after coming back from the save screen JoyBrush's buttons sat about 48 px lower, while the symmetry
  handles stayed put. The refusal's second sentence starts with a small letter.
