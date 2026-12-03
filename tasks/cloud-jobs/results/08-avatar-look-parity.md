# Job 08 result: Avatar Studio look parity (first pass)

**Honest summary:** this is a first slice. I compared the web pilot's styling with the phone room, wrote the full difference list, and
fixed the shared pieces that are clearly right. It is NOT finished: the hint line, slider thumb, doors, menu cards, panel title and
the take bar are still open. Nothing was seen on a screen (no emulator in this job).

## What was wrong
The phone room used Studio's sheet sizes where the pilot has its own: section labels 8 sp (pilot 10), chips padded 13 / 12 sp (pilot 12 / 12.5),
sliders stacked on two lines (pilot: one line, 104 label / track / 44 value, value in mono), notes 12 sp (12.5), tick boxes 24 / radius 6 /
row 40 (22 / 7 / 34), top bar 44 (46), panel 48 % (47 %), stage row 13 sp (12.5).

## What changed
- `tasks/avatar/LOOK_PARITY.md`: every difference, pilot value, phone value, fix, status; four questions for the owner at the end.
- `app/.../avatar/ui/RoomLook.java` (new): the numbers, one place.
- Wired into `RoomType` (labels), `RoomChip`, `MotionSections` (slider row, notes; tablet 320 dp cap kept), `PerformPanel` (tick rows),
  `AvatarRoomActivity` (top bar, panel share, stage row text).
- `tools/jvm-harness/RoomLookTest.java` + `run-avatar-look.sh` (added to `run-studio-all.sh`): reads the pilot's css out of
  `tools/avatarlab/index.html`, checks each number, and checks the phone code really uses `RoomLook`.
- PARITY.md rows: none changed (this job is look only; no feature row was finished).

## Test: failed first, then passed
Before wiring: `RoomLookTest: 18 FAILED` (the phone code did not use the pilot numbers; saved at the time as /tmp/look_before.txt).
After: `RoomLookTest: all passed` (18 css checks, 18+ wiring checks). Neighbours still pass: avatar take 34, stick 39, stack 13, edit 29,
format 81. `./gradlew :app:compileDefaultDebugJavaWithJavac` compiles clean.

## Needs the real phone (Note 9) / emulator
Before and after pictures of menu, Set up, Arrange, Motion, Perform (owed from `avatar-emu`). Check especially the new one-line slider
on a narrow phone (label column 104 dp may ellipsize long names) and that `AvatarFitMenuTest` (drags the Size slider) still finds the bar.

## Not done
Hint line as a top pill, slider thumb/track, panel title 19 px, Parts/Layers pill, doors, menu cards, take bar sizes, Perform panel
39 %, ticks in StickSheet / FaceWalkDrawer, label hairline, hover-label audit. All listed in LOOK_PARITY.md.
