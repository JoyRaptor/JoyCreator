Picked: Studio time scrubber for sprites, sound and picture-in-picture (Studio), ranked #11 (slot 0; items 1-10 already have result notes or landed jobs)

# Job 20 result (run 47164228773): "Move in time" for sprites, sound and picture-in-picture

## What was wrong
Only text could be slid along the timeline with the precise "Move in time" shuttle (variable-speed push, tap-to-type time,
Snap). Sprites, sound clips and picture-in-picture clips could only be dragged by hand on the timeline.

## What changed
- `move/TimeMove.java` (new, Android-free): the shared move maths: shift a whole span (keeps length, keeps an open end open,
  clamps at 0), the length the scrubber moves, and apply / snapshot / restore for any movable object.
- `ObjectTimeScrubPanel.java` (new): the Move-in-time widget (readout, shuttle, Snap), lifted out of `ObjectMenuSheet` with no
  change to how it looks or behaves, so one widget serves the sheet and the drawers.
- `ObjectMenuSheet.java`: now uses the panel; its public API is unchanged.
- `FaditorEditorActivity.java`: the text-only wiring became one generic builder (`timeScrubListenerFor`). Text uses it as before;
  **sprites** get the section in their object menu; **sound** and **picture-in-picture** get a new "Move in time" tab in their
  drawers. One undo step per move ("Move sprite / sound / picture-in-picture in time"). Collision is the same "stops flush
  against a neighbour on its own lane" rule as text. Locked objects show the tab dimmed and do not move. Sound moves also
  refresh the audio players.
- Strings: `drawer_tab_move_in_time`, `studio_label_move_{sprite,sound,pip}_in_time`.
- Tests: `tools/jvm-harness/TimeMoveTest.java`, `run-timemove.sh`.

## Failing first, then passing
`20d-fail-first.txt`: the test cannot compile on the old code (no shared move class: 14 errors). `20d-pass.txt`: ALL PASS (16 checks).
Neighbour: `run-objtime.sh` (mover + scrub session) 24 passed, 0 failed.
App compile: `:app:compileDefaultDebugJavaWithJavac` result is recorded below.

## Needs the real phone (Note 9)
- Open a sprite, a PiP and a sound clip: slide each with the shuttle, tap the time to type one, tick Snap; check the timeline
  bar follows and one Undo puts it back.
- Sound: play after a move and check it starts at the new place (audio players are re-prepared).
- Tab placement in the PiP and sound drawers (added last, after Lanes / Clean).

## Not done
- Push-through to a lane above, and the cross-lane glide (spec section 9), are still the next slice (toggle stays hidden).
- Sprite sheets of the audit's wider scrubber row (STU-F5) beyond these three kinds, e.g. visualizer, adjustment layers.
