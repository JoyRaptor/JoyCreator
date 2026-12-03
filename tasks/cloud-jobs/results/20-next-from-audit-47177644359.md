Picked: Name layers: drawer rename (Studio table, "Name layers" row, BOT-4 queue 24; queue position 62, slot 2). Ranked items 1-15 all had a result note or branch, so I took the next open phone-free-to-build Studio row no branch names.

## What was wrong
A layer could carry the person's own name (shown on its timeline bar) but nothing in the app let him type one. The name could only come from code.

## What changed
- `model/ItemLabel.java`: new pure rules `clean()` (trim, collapse spaces, cut to 40, blank = no name) and `changed()`.
- `FaditorEditorActivity.addObjectNameAction`: a "Name…" action in the object drawer for text, pictures, sprites and visualizers. One undo step, no step when nothing changed, a blank name restores the automatic label, bar redraws and autosaves.
- `strings_studio_opts.xml`: two new strings (English).
- `tools/jvm-harness/ItemRenameTest.java` + `run-itemrename.sh`.
- Audit row and `tasks/STATE.md` row updated ("built by cloud job 20 run 47177644359, phone check owed").

## Tests
- Failing first: `results/20-layer-names-fail-first.txt` (does not compile: `clean`/`changed` missing).
- Passing: `results/20-layer-names-pass.txt` (ALL PASS, 10 checks).
- `./gradlew :app:compileDefaultDebugJavaWithJavac` succeeds.
- `run-itemname.sh` (older save/load name harness) does not run on this Linux runner (49 compile errors from its Windows-style classpath); not caused by this change, not re-proven.

## Needs the Note 9
Open a text, sprite and visualizer drawer, tap "Name…", type, see the bar change, Undo, and clear the name. I did not see the dialog on a screen.

## Not done
- Picture-in-picture and audio bars (no name chip there today), the drawer's chips, and "missing file" text.
- Other-language strings for the two new labels.
