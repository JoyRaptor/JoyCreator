# Job 11 result: Avatar arrange, looks and stage (PARITY rows 9, 18, 19, 23 done; 22, 24, 25, 28, 29 not done)

**Short version:** four of the nine rows are built, compiled and tested on the PC: 9, 18, 19 and the missing Mirror of 23. They are
marked 🟡 (built, not seen on a phone), not ✅. Rows 22, 24, 25, 28 and 29 were **not started** (reasons below). The brief said
"complete rows only", so I did not leave any of them half-built.

## What was wrong
- Row 9: a limb drawing could not be put in front of, behind or half behind the body, and a limb behind another part could not
  bring its hand or foot round in front of it.
- Row 18: no masks (show a part only inside another, or hide it where another is).
- Row 19: a part could not be carried by a hand, foot or tail tip; a part with several looks had no usual look and no way to
  change a look's picture.
- Row 23: size and turn had sliders but no Mirror.

## What changed (files)
- `app/.../avatar/file/PartOps.java` (new): every edit as plain data: drawing side (front / behind / half, which end, where it
  changes over; remembers what it passed behind), the hand comes in front and Comes in front from, masks (add, remove, drawn or
  invisible, which layers may be a mask), carriers, Turns with it / Loose wrist / Always in front, usual look, change a look's
  picture (centred on the old one, the old picture dropped if unused), Mirror.
- `ui/ArrangeSections.java` (new): the cards for all of it. Every control has a hover label and is one named undo step.
- `ui/LimbSections.java`: "This drawing and the body" on a limb's Set up card. `ui/PartsView.java`: Masks and Mirror on Arrange,
  Carried by and Its looks on Set up, the hand-comes-in-front controls under the stack.
- `AvatarRoomActivity.java`: `partEdit` (one undo step for any part), `bounds`, and a picture picker for "Change its picture"
  (same reading as the limb's rider picker).
- `strings_avatar_room.xml`: two words. `tools/jvm-harness/PartOpsTest.java`, `run-avatar-partops.sh` (also in
  `run-studio-all.sh`). PARITY rows 9, 18, 19, 23 and a STATE row.

## The tests
New code has no "before", so the failing-first proof is planted faults on the finished test (45 checks):
- masks that leave an empty list behind: "last mask removed drops the list" failed;
- a drawing that forgets what it passed behind: "in front then behind again remembers..." failed;
- both restored: 45 passed, 0 failed.
Also run and passing: avatar-limbs 54, stack 13, stances 22 + 10, edit 29, solve 54, format 81, english-lint (the first run
caught a hard-coded toast, moved to a string), `check_joybrush_docs.py`. `./gradlew :app:compileDefaultDebugJavaWithJavac` compiles.

## Still needs the real phone (Note 9)
Everything on screen: the new rows of chips and sliders, the choose-from-a-list dialogs (mask layer, carrier), the picture
picker for Change its picture, and that the picture on the stage really changes (half and half, masks, mirror are drawn by the
solver, which already read these keys). No emulator test and no screenshots; `AvatarCardsTest` does not open these cards yet.

## Not done
- **22** What is this? needs the pilot's `applyRole` (guess a limb's pins, make a leg, guess a swing, mouth, head turning point):
  a port of about 40 lines that call four other guessers on pixels. **Pin it again** needs the PinWizard wired to a part. Left for a job of its own.
- **24** labelled body map and path tabs, **25** a picture per stance and the A new stance sheet: room-layout work that needs
  to be seen to be right.
- **28** Hold this pose and **29** Onion skin: the phone's solver has no held pose and no ghost of the other drawings
  (grep finds neither); each needs a solver change first.
- Not in the pilot's masks or carried-by cards: the grip point, "drawn for one direction", swap by direction, and
  "A button for each look", Blend into another look, Add looks. Change its picture takes the whole picture shrunk to 256 px.
