Picked: Studio time scrubber for sprites, sound and picture-in-picture (ranked #11, Studio), sprites and visualizers built; audio and picture-in-picture not (see "Not done")

# Job 20 result (queue position 3, run 47164152153)

## Why this pick
Ranked #1 to #10 are landed or covered by result notes; #12, #14, #15 already have slices from earlier runs; #13 waits on the owner's front-door pick. #11 was left open.

## What was wrong
"Move in time" (the shuttle that slides an object along the timeline) existed for text only. Sprites and visualizers had no way to be moved precisely.

## What changed
- `move/ObjectTimeSpan.java` (new): the shift maths (whole span moves, open end stays open, never zero length).
- `FaditorEditorActivity.java`: the text-only wiring became one shared `attachObjectTimeScrub` (collision lock, snap, typed time, one undo step); text, sprites and visualizers each only say how to read/write their start and end.
- `WaveformOverlayInstance.moveTimeRange`: a visualizer's `setTimeRange` is a trim and shifts its keys; a move must not, so it has its own setter.
- Strings for the undo labels; `tools/jvm-harness/run-objtime.sh` runs the new test; `STATE.md` row and audit row updated.

## Test
Failing first (`results/20-fail-first.txt`): `ObjectTimeSpanTest` did not compile on today's code (no `ObjectTimeSpan`). After: `7 passed, 0 failed`, with the existing mover and session tests in `run-objtime.sh` still passing.
App compile: see the line at the bottom.

## Needs the real phone (Note 9)
Long-press a sprite and a visualizer: "Move in time" appears, dragging slides it, it stops flush at neighbours, typed time jumps, Undo restores in one step, keyframes keep their place relative to the object. Locked objects show no shuttle.

## Not done
- Audio clips and picture-in-picture: audio has no object menu; PiP uses the object drawer, which has no shuttle host. Needs a design for where the control sits.
- Push-through relayering and the cross-lane glide (spec §2/§9) remain off, as for text.
- The shuttle itself is not tested on screen (no emulator here).
App compile: `:app:compileDefaultDebugJavaWithJavac` passed (exit 0, no errors).
