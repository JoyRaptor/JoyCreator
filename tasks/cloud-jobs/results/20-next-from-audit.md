Picked: Studio time scrubber for sprites, sound and picture-in-picture (Studio, ranked #11)

# Job 20 result (run 47164206527, queue position 8)

## Why this pick
Items 1-10 are covered by other jobs' result notes or branches (04-14, 01-03, 08-12). #12-#15 already have a slice built by earlier job 20 runs. #11 had nothing, was phone-free to build, and no open `cloud-job/20-*` branch names it.

## What was wrong
"Move in time" (the shuttle and typed time that slides an object along the timeline) worked only for text. Sprites, sound, picture-in-picture clips and visualizers could only be moved by dragging the bar.

## What changed
- `move/SpanShift.java` (new, no Android): the span maths. A move shifts start and end together, clamps at 0, and an open end stays open.
- `move/TimedItemMove.java` (new): which object kinds can move (everything except master video/image clips and caption views), the right setter for each (sprite, visualizer, sound offset, PiP start, adjustment layer, text), snapshot/restore for undo, and lane-neighbour spans for the collision lock.
- `ObjectTimeTab.java` (new): the shuttle, tap-to-type time and Snap box as a drawer tab.
- `FaditorEditorActivity.java`: one generic `timedItemScrubListener`. Sprites get the "Move to" section on their object sheet. Picture-in-picture, sound and visualizer drawers get a new "Time" tab. Locked objects don't show it. One undo step, "Move in time". Text keeps its own working path.
- Strings `drawer_tab_time`, `studio_label_move_in_time`.
- Audit row marked built; `tasks/STATE.md` row added.

## Test
`tools/jvm-harness/run-timeditemmove.sh` (`TimedItemMoveTest`, 9 checks). Failing first: with `SpanShift` absent the test does not compile ("symbol: variable SpanShift", 11 errors). With it, 9 passed, 0 failed. Neighbours still pass: `ObjectTimeMoverTest` 21/0, `ObjectTimeScrubSessionTest` 24/0. `./gradlew :app:compileDefaultDebugJavaWithJavac` succeeds.
Limit: the model classes (Clip, AudioClip) can't load on the host, so the per-payload setter mapping in `TimedItemMove` is checked by compile and reading, not by a test.

## Needs the real phone (Note 9)
- Shuttle feel and the live bar update for a sprite, a sound clip, a PiP and a visualizer; typed time; Snap; Undo/Redo give one step.
- Whether the preview and audio follow the new position at once or only after the playhead moves (I refresh the timeline bars, not the player).
- That the "Time" tab fits the PiP, sound and visualizer drawers (tab count/width).
- Sound clips that live on lanes with crossfades.

## Not done
- Push-through to another lane and cross-lane glide (spec's next slice; the toggle stays hidden, as for text).
- Increment step is the fixed 100 ms already used for text, not frames.
- Help/Joybot mapping (STATE says pending).
