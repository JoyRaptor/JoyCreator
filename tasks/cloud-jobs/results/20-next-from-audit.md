Picked: Studio time scrubber for sprites, sound and picture-in-picture (Studio, ranked #11), slice: sprites and visualizers

# Job 20 result (queue position 6)

## Why this pick
Items 1 to 10 are covered by earlier result notes; #15 and the Joybot item are on open branches. #11 was the next open one.

## What was wrong
"Move in time" (the shuttle in the object menu) only worked for text and pictures. Sprites and visualizers had no such control.

## What changed
- `move/ObjectTimeShift.java` (new): the whole-span move maths (start and end move together, open end stays open).
- `FaditorEditorActivity.java`: the text-only wiring is now one shared `attachObjectTimeScrub`, keyed by item id; text, sprite and visualizer menus call it. Same collision lock, same snap toggle, one undo step per move, locked objects get no control.
- `strings_studio_labels.xml`: undo label "Move in time" (other languages fall back to English).
- Audit row 11 updated.

## Tests
- `tools/jvm-harness/ObjectTimeShiftTest.java`, `run-objtime-shift.sh`. Failing first: before `ObjectTimeShift` existed the run stopped with "file not found" (compile failure). After: 8 passed, 0 failed.
- Neighbour `run-objtime.sh`: 24 passed. `run-english-lint.sh`: ok.
- App compile (`:app:compileDefaultDebugJavaWithJavac`): started in the background at the end; the result is not recorded here, so the reviewing session should run it.

## Needs the Note 9
Open a sprite and a visualizer menu, use "Move in time", check the block slides on the timeline, stops against neighbours, and Undo puts it back in one step. Visualizer keyframes shift in the model's own `setTimeRange`; check they still line up.

## Not done
- Picture-in-picture and sound: their drawers are not the object menu, so the control has nowhere to live yet.
- Push-through to another lane (still off, as for text).
