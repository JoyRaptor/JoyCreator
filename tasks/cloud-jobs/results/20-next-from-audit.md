Picked: Avatar room Perform "Show-off loop" and the voice meter, PARITY row 35 (Avatar; queue position 48, slot 8). Ranked items 1-15 and most nearby small items already had a result note or open branch; nobody had Perform row 35.

## What was missing
The web pilot has a "Show-off loop" button: the character looks around, tilts, sways and talks by itself, and a bar that shows how open the mouth is. The phone room had neither (PARITY row 35 said "Let go only").

## What changed
- `perform/Inputs.java`: `setShowOff` / `showOff` / `mouthLevel`. In the loop the head looks round, tilts and sways on the pilot's own slow curves, and it talks for 4.2 s of every 7.5 s. Anything a finger holds (head pad, Hold to talk, the Mic, the face camera, the walking body) stays the finger's. Switching it off brings head and mouth back to rest. "Let go of everything" also switches it off.
- `ui/PerformPanel.java`: a "Show-off loop" chip at the top of "Alive by itself" (lit when on), and a thin voice meter under Hold to talk. Both have hover labels.
- `res/values/strings_avatar_room.xml`: the three strings.
- `tools/jvm-harness/InputsTest.java`: 9 new checks. Docs: `tasks/STATE.md` (new row `avatar.showoff`), `tasks/avatar/PARITY.md` row 35, audit row marked "built by cloud job 20 run 47246415752, phone check owed".

## Test
Failing first: the new checks did not even compile on the old code (`showOff()` did not exist); output in `20-showoff-fail-first.txt`. After the fix `run-avatar-take.sh` passes (30 + 43 checks); the face, stick, walk and blink suites still pass. `./gradlew :app:compileDefaultDebugJavaWithJavac` passes. `check_hover_labels` and `check_strings` pass. `check_hardcoded_english` (SpriteSheetEditorActivity) and `check_palette_hex` (FacePinsLayer, PinsLayer) fail, in files I did not touch.

## Needs the real phone (Note 9)
Avatar room > Perform: switch Show-off loop on and watch it move and talk; grab the head pad (it should win); hold Hold to talk; Let go of everything (loop goes off); watch the meter follow your voice with Mic on and when babbling. Look of the meter and chip not seen.

## Not done
- The pilot's loop also makes the hands wave by itself; the phone needs the rest-hand places for that, so hands stay still.
- Recording a take while the loop runs does not write the loop's movement (only what you drive is recorded, as before).
- Row 36 (more turn pads, Turn right round) is still open. Help topic: pending.
