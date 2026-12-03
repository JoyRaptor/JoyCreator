# Job 09 result: Avatar face rows

**Done: row 2 only (eyelids).** Row 1 and the rest of row 3 were already built (PARITY.md rows show it), so I went to row 2 first as the brief says. Rows 6, 21 and 33 are not started; the run was kept small on purpose.

## What was wrong
The pilot can give a character eyelids made by code (no art needed). The phone's solver already moves lids, but the Eyes card had no way to make them, so a character without lid art could not have lids.

## What changed
- `app/src/main/java/cc/joycreator/avatar/file/Lids.java` (new, pure Java): port of the pilot's `addLids` / `removeLids` / `lidMode`, the lid picture, tilt and cheek reach, and "tilt the other way".
- `ui/LidStore.java` (new): stores the made lid pictures in the character and reads the skin colour above the eye.
- `ui/EyeSections.java`: an Eyelids block on the Eyes card: Add eyelids; Invisible / Drawn; Tilt reach; Cheek reach; Blink by closing the lids; tilt-the-other-way chips per eye; Remove eyelids. Every control has a hover label and is one undo step.
- `ui/MotionSections.java` (Host hooks), `AvatarRoomActivity.java` (the four hooks, each one `edit.apply`), `strings_avatar_room.xml` (step names), `WalkSections.seg` made package-visible.
- `tools/jvm-harness/LidsTest.java`, `run-avatar-lids.sh` (added to `run-studio-all.sh`), `tasks/avatar/PARITY.md` row 2.

## Tests
- Failing first: `LidsTest` on the old code did not even compile (`package cc.joycreator.avatar.file does not exist` / no `Lids`).
- After: `bash tools/jvm-harness/run-avatar-lids.sh` gives PASSED 21 checks, 0 failures.
- Planted fault (invisible lids no longer cut the open drawings): the test failed with `No value for clips`; restored, passes again.
- Neighbours still pass: avatar-blink 6, avatar-solve 54, avatar-take 34, avatar-edit 29.
- `./gradlew :app:compileDefaultDebugJavaWithJavac` succeeded.

## Needs the real phone (Note 9)
Everything on screen: the Eyelids block layout and look, the lids showing in drawn and invisible mode, and the lids closing for a blink. Nothing was seen on a screen.

## Not done
- Row 2: "Show the lids" (see invisible lids as shapes) and the "Try: relaxed / angry / cheery" sliders (Perform's Mood already drives the lids).
- Rows 6, 21, 33 not started; row 2 is only partly closed, so its PARITY status is 🟡 not ✅.
- Lid pictures are read at the picture's own pixels (ignores `fine` art scaling); removed lids leave their small pictures in the file until it is cleaned.
- Known limit: the colour of a "drawn" lid comes from the first drawing under the point above the eye, as in the pilot.
