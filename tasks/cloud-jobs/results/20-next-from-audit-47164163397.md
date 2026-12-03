Picked: Studio time scrubber for sprites, sound and picture-in-picture (Studio, ranked #11, slot 4)

# Job 20 result (run 47164163397)

**What was wrong.** In the Studio you could drag text along the timeline with the "Move to" shuttle (springy slider, typed
time, Snap), but sprites, visualizers, sound clips and picture-in-picture had no such control. The code for it was text-only.

**What changed.**
- `app/.../faditor/move/TimeMoveController.java` (new, no Android): one shared mover for any object kind. Locks flush against
  neighbours in the same lane, snaps, stops at the timeline end, refreshes live, and records exactly one Undo step (none if
  nothing moved).
- `app/.../faditor/TimeMovePanel.java` (new): the "Move" tab body (time readout you can tap to type, shuttle, Snap box).
- `FaditorEditorActivity.java`: shared `timeMoveListener(...)`; sprites and visualizers get the section on the object sheet;
  sound and picture-in-picture get a **Move** tab in their drawer. Locked objects get no control. Visualizer keys are carried
  with the move (its range setter would otherwise slide them back).
- `strings_studio_labels.xml`: four undo labels and the tab name. Text was left as it was.
- Tests: `tools/jvm-harness/TimeMoveControllerTest.java`, `run-timemove.sh`. Audit item #11 and `tasks/STATE.md` updated.

**Failing first, then passing.** `20d-fail-first.txt`: the run stops because `TimeMoveController` does not exist. `20d-pass.txt`:
the new 11 checks (one Undo step, undo/redo, lock flush, no-change = no Undo, snapped jump, end cap) plus the older shuttle
suites (24 checks) all pass. `./gradlew :app:compileDefaultDebugJavaWithJavac` succeeds.

**Needs the real phone (Note 9).** How the shuttle feels on a sprite and a sound clip; the Move tab fits the sound and PiP
drawers; sound keeps playing in the right place after a move and after Undo; a moved visualizer keeps its animation timing;
the timeline follows the object while you push.

**Not done.** Push-through to another lane and the cross-lane glide (lock-only, same as text); Snap step is still a fixed 100 ms;
no help-page link yet; the older text path was not folded into the shared mover.
