Picked: Multi-select trim, the unbuilt half of "Multi-select fade/trim" (STU-F4) (Studio, queue position 38, slot 8). Ranked items 1-15 and most nearby rows already had a result note, landed work or an open branch; the key-colour picker, tap-flag-to-jump, sources rail and tricks rows were already built.

## What was missing
Fade could be applied to several selected objects at once, but trimming could not: each object had to be trimmed by hand.

## What changed
- `layers/BatchTrim.java` (new): pure plan. For every selected object the playhead is inside, cut its start or its end at the playhead. Objects the playhead is not inside are untouched. An open-ended object keeps its open end on a start cut and gets a real end on an end cut. Nothing is left shorter than 0.1 s.
- `FaditorEditorActivity`: the long-press menu on a multi-selection gets **Trim selected at playhead…** (cut the start / cut the end). It applies to pictures, plain sprites and visualizers, as ONE undo step (undo restores every window exactly; the animation keys are kept in project time as a normal edge drag does). Frame-sequence sprites and sounds are skipped on purpose (their trim also re-times frames or source offsets, which stays with the edge drag); a note says when nothing fits or the playhead is outside every object.
- `strings_studio_opts.xml`: eight plain-English strings. `tools/jvm-harness/BatchTrimTest.java` and `run-batchtrim.sh`. STATE row added, audit row updated.

## Test
- Failing first: `tasks/cloud-jobs/results/20-batchtrim-fail-first.txt` (BatchTrim did not exist; the test did not compile).
- Passing: `20-batchtrim-pass.txt`, 14 checks. Neighbour `run-batchfade.sh` still 12 passed.
- App compile: see the end of this note.

## Needs the real phone (Note 9)
Select several pictures/sprites on the timeline, park the playhead inside them, long-press, Trim selected at playhead…, both choices; check the bars shorten, Undo and Redo, and that export matches.

## Not done
Trimming sounds in a batch (source offsets) and frame sequences; the playhead-rework half of the audit row. Help topic still pending.
- App compile: `:app:compileDefaultDebugJavaWithJavac` passes with the change.
