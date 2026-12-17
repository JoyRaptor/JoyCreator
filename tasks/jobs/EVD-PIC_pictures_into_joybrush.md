# EVD-PIC: pictures into JoyBrush, exports into the Joy Creator folder

**Milestone:** everyday jobs (EVD)  ·  **State:** 🟡 built, emulator-proven, Note 9 agent-checked; owner look owed  ·  **Owner:** jb-tools  ·  **Checked:** 2026-12-17 against `f59668ae1` (landed rebased)

## Why it matters (for the user)
Every photo edit, collage and lecture starts with a picture on the page. Until now JoyBrush could not bring one in. Every export also went through Android's save screen, and with two file apps installed it showed a which-app chooser first.

## Done when
- [x] EVD-a: Files > "Bring in pictures…" puts a photo on a new layer, fitted to the part of the page on screen, at full resolution up to the paste limit, and held as a paint selection, so it can be moved, turned and corner-pinned like paint. "New drawing… > From a photo…", Library "Paint in JoyBrush" on a picture, and Share-in "Paint in JoyBrush" each make a drawing at the photo's size (capped at 4096 a side and 8.4 MP, so the whole drawing still exports).
- [x] EVD-e: pick several pictures at once (up to 12). Each gets its own layer, laid side by side in a grid across the visible area. One Undo takes them all away.
- [x] EVD-b: Files > "Paste a picture" pastes the clipboard's picture onto a new layer. JoyBrush's own copied paint pastes through Select as before.
- [x] EVD-d: a new drawing asks its size: Screen, From a photo…, Square 2048, Wide 1920×1080, Tall 1080×1920, A4 print. A page bigger than the screen opens fitted to the screen. Every page fits one exported picture (8.4 MP): a 12 MP photo page is 3344×2508, A4 is 2433×3441 (295 dpi).
- [x] EVD-f + LIB-x1 (JoyBrush half): PNG, JPEG and board exports save straight into the Joy Creator folder, with no save screen and no chooser, and show the app's notice with Look and Show in Library. The Export menu tick "Save into the Joy Creator folder" brings Android's save screen back when unticked; it is shown only when a folder is chosen.
- [x] STATE.md row.

## Where it stands
- Fail-first `97055e81f` (6 of 877 failed on stubs), then 877/0 at `4e7c357d6` (run 49994252341).
- Emulator `jb_import_pictures` 9/9 at `fdcee1601`'s script (run 49998157599): photo drawing, one picture moved like paint, three side by side, clipboard, sizes pop-up, Square page.
- Emulator `jb_folder_export` 6/6 on the branch (run 49995146111); the same script on joy-creator before this work fails 5 of 6 (run 49995027861). The control step (untick, save screen opens) passes on both.
- Note 9 queue `jbtools-evd-import-export-r7` (build `f59668ae1`, through the debug door `RoomDoorActivity`): a drawing from a 4000×3000 photo opens in 3.6 s; three 4000×3000 photos land on three layers 2.1 s after it opens; Export as JPEG goes into the Joy Creator folder with no save screen and shows "Picture exported to your Joy Creator folder" with Look and Show in Library. The test export was removed afterwards.
- Found on the Note 9 (r5): a 4000×3000 page refused "Export as JPEG" of the whole drawing (more than one picture holds). Fixed by capping pages at 8.4 MP (`f59668ae1`, test `aTwelveMegapixelPhotoBecomesAPageThatExportsWhole`); 878/0.

## What is left
- [ ] Owner look on his Note 20.
- [ ] Other formats (OpenRaster, PSD, GIF, frames, sprite sheet) still use the save screen; only PNG, JPEG and board exports go to the folder.

## Specs, handoffs and evidence
- [EVD review](../joybrush/reviews/EVD_EVERYDAY_20261216.md)
- Scripts: `tools/cloud/emulator/scripts/jb_import_pictures.sh`, `jb_folder_export.sh`.
- Bench extras (debug builds): `jb_test_import` (file names, comma-separated, in the app's external files folder), `jb_test_clip`, `jb_test_picture` (NewDrawingActivity). On a real phone, open these through the debug door: `RoomDoorActivity -e room joybrush|joybrush-new`.

## Files and traps
- `joybrush-android/.../picture/` (PicturePlacement, PictureImport, PictureDecode, ClipboardPictures, NewDrawingSizes, SizedDrawing, NewDrawingActivity), `board/FolderExport.kt`, `JoyBrushActivity` (import, paste, fitBigPage, export intercept).
- Pictures go in through `SelectController.placePaint`, the same path as a paste, so the paste limits apply (2560 px on a side, 128 destination tiles).
- uiautomator can miss the sizes pop-up while Joybot animates. The script retries the dump and checks for "New drawing".
