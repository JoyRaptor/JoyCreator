# Job 12 result: Avatar parity rows (only row 14 reached)

## What was wrong
The phone's Avatar room had no way to make or edit colour sets (PARITY row 14), though the shader, the solver and Perform's
button code already understood them. The web pilot has the whole card.

## What changed
- `app/.../avatar/file/Tone.java` (new, pure Java): add a set (and its button), remove, rename, another colour, remove a colour,
  Becomes / Reaches / More colour / Lighter (held to the pilot's slider ranges), How it arrives (It takes, Edge of the wave,
  Blotchy, It sweeps), Keeps its own colours, and finding a picture's main colours and pairing them (From a picture).
- `app/.../avatar/ui/ToneSections.java` (new): the Colour sets section on Set up: the set chips, From a picture…, Add by hand,
  See it, each colour's rows, Another colour, How it arrives, Rename, Remove, Done; every control has a hover label and is one undo step
  (See it and picking are previews, no step). "Keeps its own colours" shows on each part once a set exists.
- `AvatarRoomActivity.java`, `PartsView.java`, `SolverStage.java` (`setTones`: the stage shows the set being worked on), strings in
  `strings_avatar_room.xml`.
- `tools/jvm-harness/ToneTest.java`, `run-avatar-tone.sh` (added to `run-studio-all.sh`), `PARITY.md` row 14.

## Test
Failing first: `tasks/cloud-jobs/results/12-fail-first.txt` (the test could not run: no `Tone` class on today's code).
Then `bash tools/jvm-harness/run-avatar-tone.sh`: **29 passed, 0 failed**. Neighbours still pass: limbs 54/54, lids 21/21, look,
and the english, undo, copy, orphan, deadstate, persist and stub lints. `./gradlew :app:compileDefaultDebugJavaWithJavac` compiles.

## Still needs the real phone (Note 9)
Everything in the card: not seen on a screen. Check: the card opens on Set up, From a picture picks a file, See it sweeps the colours
on the stage, tapping the character after Pick on the picture changes the right colour, the set's button works in Perform.

## Differences from the pilot (so row 14 is 🟡, not ✅)
- From a picture pairs the main colours biggest to biggest. The pilot also lays the picture over a rendered rest pose and votes spot
  by spot; that part is not ported.
- Pick on the picture takes the main colour of the drawing you tap, not the exact pixel under the finger.
- Set chips show no colour swatches. Wide sliders and labels not looked at on a tablet.

## Not done
Rows 16, 20, 35, 36, 39, 40 were not started (the budget went to row 14 and its plumbing). Row 20's "Loop speed" already exists
for limbs (job 10, `LimbOps.setLoop`); the Stream controls are still owed. Nothing half-built is left in the tree.
