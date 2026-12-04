Picked: Avatar room Stream controls (How many, Each lasts, Drifts, Fades out, Sways), the unbuilt half of PARITY row 20 (Avatar; queue position 37, slot 7)

Why this one: ranked items 1-15 each already had a result note, branch or landing; the room tables' open small items were taken (key-colour picker, symmetry undo, sprite shortcuts, help topics, Sources rail, row 21, row 33). Job 12 never reached row 20, and its note says Loop speed exists but Stream is owed.

## What was wrong
The Avatar room on the phone had no way to send a part out as a stream of copies (hover rings, bubbles, sparks, steam). The web pilot has the whole Stream section and the room's drawing code (`Frame.stream`) already draws it, but nothing on the phone could turn it on or change it.

## What changed
- `app/.../avatar/file/Stream.java` (new, pure Java): turn on (the pilot's starting values, or the earlier settings come back), turn off (settings kept), each knob held to the pilot's range and step, the pilot's words for the readouts, and "each copy plays the loop once".
- `app/.../avatar/ui/StreamSections.java` (new): the Stream section on Motion for any part in hand: tick box, then How many, Each lasts, Drifts up / down, Drifts sideways, Starts at size, Ends at size, Fades out over, Turns as it goes, Sways, and (for a looped set) Each copy plays the loop once. Every control has a hover label; every change is one named undo step.
- `ui/MotionSections.java` (one line to add the section), `tools/jvm-harness/StreamTest.java`, `run-avatar-stream.sh` (added to `run-studio-all.sh`), `tasks/avatar/PARITY.md` row 20, `tasks/STATE.md` (`avatar.stream`), the audit row.

## Test
Failing first: `tasks/cloud-jobs/results/20-stream-fail-first.txt` (no `Stream` class on today's code, test cannot compile). Then `bash tools/jvm-harness/run-avatar-stream.sh`: **30 passed, 0 failed** (`20-stream-pass.txt`). Neighbours: limbs 54/54, tone 29/29, lids 21/21, partops 58/58; english, copy, orphan, deadstate and persist lints pass. `./gradlew :app:compileDefaultDebugJavaWithJavac` compiles.

## Still needs the real phone (Note 9)
Not seen on a screen. Open Motion with a drawing in hand: the Stream tick turns the sliders on and off; Try it shows copies drifting, growing and fading; each slider changes the look; one Undo undoes one change; a looped set's "Each copy plays the loop once" starts each copy on frame one. Check the sliders fit on a narrow phone.

## Not done
- The pilot's other Row 20 half, Loop speed, was already built by job 10.
- Help topic for streams is pending (STATE row says so).
- Rows 35, 36 (show-off loop, voice meter, turn pads) of the same job-12 list are still open.
