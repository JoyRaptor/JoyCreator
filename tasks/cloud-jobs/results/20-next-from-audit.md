Picked: A picture picked by mistake in JoyBrush's brush import says "isn't a brush file", the small open leftover of audit JoyBrush row 11 (BRUSH-IMPORT card) (JoyBrush; queue position 26, slot 6)

Why this one: slot 6 of the open list. Every ranked item (1-15) is built, landed or has a result note or open branch. The audit is
stale on many table rows; I checked and found these already built: unreadable-look fallback (VL-01, `StudioVis.cannotDraw`), look key
knobs (Bright/Colour/Size/Speed), Studio export failure report (Details and Copy), Avatar hover labels (`RoomChip` tooltips), the
fade-in "24.41 s" readout (phone-passed), the sprite Sources rail (bake chips). Tuft tuning (row 29) cannot be built: its files were
never recovered. Brushes from packs, pack manager, SVG export and symmetry undo are taken by other branches.

## What was wrong
Picking a photo saved as .png in JoyBrush's "Import..." said "None of the brushes in "holiday" could come across. Nothing was added."
A Krita brush (.kpp) is itself a PNG, so the importer tried every PNG as a Krita brush and failed with a message that blamed the brush.

## What changed
- `joybrush/androidkit/.../BrushFileImport.kt`: a PNG that is not named .kpp and has no Krita `preset` text chunk now gets the plain
  sentence ""holiday" isn't a brush file JoyBrush can read. It takes Photoshop, Procreate, Krita and MyPaint brushes." Real .kpp files
  are unchanged.
- `joybrush/androidkit/.../BrushFileTest.kt`: new test `aPlainPicturePickedByMistakeIsNotABrushFile`.
- Docs: BRUSH-IMPORT card, STATE row, audit row 11.

## Test
Failing first (`results/20-picturebrush-fail-first.txt`): 1441 tests, 1 failed, got "None of the brushes in "holiday" could come across".
After the fix (`results/20-picturebrush-pass.txt`): 1441 tests, 0 failed (`tools/cloud/run-tests.sh jb-androidkit`).
App compile not run: only the JoyBrush kit changed, and the app takes no change from it.

## Needs the real phone (Note 9)
Pick a normal photo in Import... and read the toast; then import a real Krita .kpp and check it still works.

## Not done
- Krita speed response ("fast strokes vanish"): not reproducible here, it needs the owner's bundle. Code reading: JoyBrush's speed input
  is speed/3000 px/s; sensors with no curve become a straight 0..1 line and sizes multiply. Next step is to measure that bundle's real
  speed curve on the phone.
- BRUSH-IMPORT help mapping (step 6) is still open.
