Picked: Avatar room PARITY row 33, the body's own angles and "Follows the head" (Avatar; queue position 6). Ranked items 1-15 all had a result note, branch or landing; jobs 08-12 and other branches covered the other open Avatar rows I checked, but none named row 33.

## What was wrong
The phone's Avatar room had no way to give the body its own turn drawings (a front view, the other side) or to say how far the body follows the head. The web pilot has both. A body was one picture that could only flip.

## What changed
- `app/.../avatar/file/BodyAngles.java` (new, pure Java): turn a single body drawing into a set that turns through its drawings (the drawing keeps its picture, place, breathe and opacity, and sits on the side it was drawn facing); "Follows the head" 0 to 150 percent; mirror the missing side; remove the mirrored ones.
- `ui/ArrangeSections.java` `bodyAngles(...)` and one call in `ui/PartsView.java`: on the torso's Set up card, section "Its own turn drawings": the chip "Give the body its own angles", the "Follows the head" slider, "Mirror the other side" / "Remove the N mirrored". Each control has a hover label and is one named undo step.
- `tools/jvm-harness/BodyAnglesTest.java`, `run-avatar-bodyangles.sh`; `tasks/avatar/PARITY.md` row 33 and the audit row updated.

## Test
- Failing first: `20-bodyangles-fail-first.txt` (the class did not exist; compile error).
- Passing: `20-bodyangles-pass.txt`, 25 checks. Neighbours `run-avatar-partops.sh` (58), `run-avatar-stances.sh` (10), `run-avatar-limbs.sh` (54) still pass.
- App compile: `./gradlew :app:compileDefaultDebugJavaWithJavac` passed (exit 0).

## Needs the real phone (Note 9)
Open a character, pick the Body, Set up: give it angles, move Follows the head, mirror the other side, Undo each, and turn the head in Perform to see the body turn.

## Not done
Adding a further angle from a new picture, copying an angle, and dragging the angle dots on a pad (the pilot's "Add a drawing", "Copy this angle", "Tip/Size of the whole angle") are not built.
