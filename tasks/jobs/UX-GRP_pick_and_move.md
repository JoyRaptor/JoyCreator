# UX-GRP: picking, moving and keeping things together in Studio

**Milestone:** M2  ·  **State:** 🔨  ·  **Owner:** ux-grp-build  ·  **Checked:** 2026-12-22 against `9bfb8d172` (landed)

## Why it matters (for the user)
Move several things at once, film clips and sounds too, without anything falling out of step, and reach the thing you
want even when it is behind something else.

## Done when
- [x] a. One picked set shared by the timeline and the picture, for every kind of object. Moving it is one Undo.
- [x] b. The push tab beside the playhead time slides everything after it.
- [x] c. The pile lists what is under a finger on the picture, opened by a gesture that is not a hold.
- [x] Emulator pictures looked at; thumb checks for a real phone listed below.
- [x] Note 9: forty things dragged, no black moment, the pile's list (queue 1342, 1348, 1349; 465a0efab).
- [x] STATE.md row.

## Settings (hold the Select button), all starting at today's behaviour until the owner picks
- What a hold does: opens the drawer (his 09-23 ruling) or picks things (A1).
- Where the buttons sit: above the selection (his canvas rule) or by the thumb (B1).
- What the box takes: anything it touches, or only what is fully inside.

## Waiting on the owner's picks (do not build yet)
Together, drop to join, stitches, After, cards. Page: `tasks/design/UI-Select-group-move-options.html`.

## Files and traps
- `ui/faditor/pick/`: `PickedSet` (the one set), `SetMove`, `PushMove`, `FilmRemoval` (plain model work, harness
  `tools/jvm-harness/run-pickmove.sh`), `PickController`, `PickBar`, `PicturePickLayer`, `PictureSource`.
- Undo wraps every action in a second structural bracket that shifts by a delta. Exact layer positions go back through
  `applyPendingPositionRestore()`. The harness models that same order; keep it that way.
- A set holding film is drawn as ghosts plus the purple line and only applied on release.
- Emulator walk: `tools/cloud/emulator/scripts/ux_grp_pick.sh`. Push tab and pile: `ux_grp_push_pile.sh`. Note 9:
  `tools/phone-queue/entries/ux_grp_forty_note9.ps1` (40 things against a plain scrub; how long the film goes black);
  `ux_grp_pile_note9.ps1` (how long the pile's list stays up after a choice: the emulator stops drawing there).
- Moving a film clip on the picture for the first time starts the effects engine (a plain Flip does not; a clip tapped on the timeline gets no handles on the picture, on the build without this work too, so there is no older drag to compare), and the picture is black until it is up. The swap is
  in `FxLivePreviewController`, which this job does not touch.

## Thumb checks a real phone still owes
- The push tab: easy to catch beside the time without catching the time, and never caught by accident.
- Scrubbing and pinching over a picked set: does it ever move something nobody meant to move?
- The buttons above the selection, and by the thumb: both reachable one-handed.
- The pile's chip: seen in time (four seconds), and not in the way of a second tap or a double tap on a title.
- The pen: hover labels on the tab, the chip and the buttons.
- Forty things picked and dragged, by hand.
