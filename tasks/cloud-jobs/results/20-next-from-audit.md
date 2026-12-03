Picked: Auto-markers beyond Detect events, loud moments slice, ranked #15 (Studio timeline marks)

# Job 20 result (second run, 47132366454)

## Why this pick
Ranked 1-10 are built or taken by cloud branches. #11 is large. #12 got its slice in the earlier run. #14's disk-full half is already built (SHELL-31 in STATE; the audit was wrong there), and the tablet half needs a phone. #15 had a phone-free, self-contained slice.

## What was missing
The marks popup could only turn Detect's picture/motion events into marks. Nothing marked loud moments of the sound.

## What changed
- New `app/.../faditor/markers/LoudMoments.java`: finds the loudest peaks of a clip's sound (above 4x its typical level, never below a floor), merges ones within 2 s, keeps the loudest 200.
- `TimelineMarksPopup.java`: new button "＋ Loud moments in the sound" (hover label comes from the button text).
- `FaditorEditorActivity.java`: the existing Detect-moments flow now takes a "loud" mode: same picture list, best 20 ticked, nothing added unless tapped, one Undo step, no duplicates. Uses the cached waveform analysis.
- `strings_timeline_marks.xml`: three strings.
- Tests: `tools/jvm-harness/LoudMomentsTest.java`, `run-loudmoments.sh`. Audit row 15 and `tasks/STATE.md` updated.

## Tests
- Failing first: `20b-fail-first.txt` (class did not exist, test could not build). After: `20b-pass.txt`, 13 of 13 pass. `run-automarks.sh` still 23 of 23. `:app:compileDefaultDebugJavaWithJavac` OK.

## Needs the real phone (Note 9)
Open a clip with a clap or bang, tap the time, tap "Loud moments in the sound": check the list, pictures, marks land at the right time, one Undo removes them. Check a long clip does not stall (analysis runs off the main thread).

## Not done
Chapter regions, a Joybot idea for this, the owed STU-3 phone checks, a Help topic, reversed clips.
