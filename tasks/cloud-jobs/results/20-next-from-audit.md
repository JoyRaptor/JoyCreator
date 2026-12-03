Picked: Auto-markers, chapter regions: a busy stretch of moments becomes one region (Studio, audit ranked #15, SPEC_AUTO_MARKERS owner decision 3)

# Job 20 result (run 47172054992, queue position 48, slot 8)

## Why this pick
Ranked #1-10 already have result notes or landed work, #11/#12/#14 were built or sliced by earlier runs, #13 waits on the owner. Items I checked and rejected: Joybot "trick" tool (already built: `do_trick` in `JoybotActions`, the audit row is stale); key-colour picker "wrong pixel after reorder" (the picker reads the sheet bitmap directly, so reorder cannot affect it; not a bug); tap-fill (needs the shared canvas files other lanes hold); retire the eye-colour preference (owner call). #15's remaining piece, "clusters as one chapter region", is phone-free and testable, so I took it.

## What was missing
Detect and loud moments could only become a row of single flags. On a busy two minutes that is a dozen flags where one chapter would read better.

## What changed
- New `app/.../faditor/markers/MomentChapters.java`: pure grouping. Moments within 15 s of the one before chain into a stretch; 3 or more becomes a chapter from the first moment to the last plus 2 s; the rest stay marks. Never a zero-length chapter, input not reordered, null/empty safe.
- `FaditorEditorActivity.showDetectMomentsSheet`: new button **As chapters** beside Add marks. It groups the ticked moments, adds one region per stretch (named "Busy stretch 1:10") and the leftovers as marks, in ONE undo step ("Add moments as chapters"). If nothing is busy enough it says so and leaves the list open.
- `strings_timeline_marks.xml`: five strings. `HelpBook` topic `detect_marks` now mentions Loud moments and As chapters.
- `tasks/STATE.md` row added; audit row 15 marked "built by cloud job 20 run 47172054992, phone check owed".

## Tests
- Failing first: `20-chapters-fail-first.txt` (class did not exist). After: `20-chapters-pass.txt`, 20 of 20 (`tools/jvm-harness/run-momentchapters.sh`).
- Neighbours: `run-automarks.sh` 23/23, `run-loudmoments.sh` 13/13, `run-ideas.sh` 1422/1422, `run-english-lint.sh` ok.
- `./gradlew :app:compileDefaultDebugJavaWithJavac`: see the line at the bottom.

## Needs the real phone (Note 9)
Open a project with a Detect recording (or a clip with several claps), tap the time, open the moments list, leave the best ticked, tap **As chapters**: busy stretches show as regions with names, stragglers as flags, one Undo removes all. Check the sheet's three buttons fit on a small screen.

## Not done
The Joybot "add the moments" idea button (needs a fact about stored moments read off disk plus an action that opens the sheet), the "automatic" option (owner decision 1), the owed STU-3 phone checks.
- Compile: `:app:compileDefaultDebugJavaWithJavac` finished with exit code 0 and no errors.
