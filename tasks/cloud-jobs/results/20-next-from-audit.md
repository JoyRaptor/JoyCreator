Picked: Avatar room stance row with a picture per stance and the "A new stance" sheet, PARITY row 25 (Avatar; queue position 58, slot 8). Ranked items 1-15 all had a note, branch or landing; no open branch named row 25 (rows 20, 21, 22, 26, 28, 29, 33, 35 were taken).

## What was wrong
The Arrange stance row was plain text chips, and "+" asked only for a name and made an empty stance. The pilot shows a picture on every stance and offers a "new stance" sheet with starting points.

## What changed
- `avatar/file/StanceIcon.java` (new, pure): a small stick figure per kind (Standing, Sitting, Crouch, Lying down, All fours, plain).
- `avatar/file/Stances.java`: `addKind` (new stance named for its kind, "Sitting 2" if taken, picture written on it), `kindOf` (the written kind, else the all-fours stance, else a guess from old names like "sleeping"), `uniqueName`, `kindLabel`; a copy keeps the picture.
- `avatar/ui/StanceCard.java`: stance buttons are picture-over-name tiles with hover labels; "+ New" opens the sheet (Sitting, Crouch, Lying down, Blank, and All fours when the art allows it). The old separate "All fours" chip moved into the sheet.
- `AvatarRoomActivity.java`: the sheet dialog; a pick is one undo step ("Add a stance"), as before. `strings_avatar_room.xml`: title.
- Tests/harness: `StanceKindsTest.java`, `run-avatar-stancekinds.sh`. Docs: PARITY row 25, STATE row, audit row.

## Test
- Failed first: `results/20-stancekinds-fail-first.txt` (the stance code did not exist; compile stops).
- Passes: `20-stancekinds-pass.txt`, 40 checks (names, unique names, freed names reused, old-file guessing, copy keeps picture, every picture inside its box and different per kind).
- Neighbours still pass: `run-avatar-stances.sh` 22 + 10, PartOps 58, Limbs 59. `:app:compileDefaultDebugJavaWithJavac` passes. `check_joybrush_docs.py` OK.

## Needs the real phone (Note 9)
Look of the tiles (size, scrolling when many), the sheet dialog, tapping each pick, undo.

## Not done
- A new Sitting/Crouch/Lying stance starts empty; parts are placed by hand (the pictures are drawn figures, not a render of the character).
- Help topic pending.
