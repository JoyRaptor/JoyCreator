# UX-GRP: picking, moving and keeping things together in Studio

**Milestone:** M2  ·  **State:** 🔨  ·  **Owner:** ux-grp-build  ·  **Checked:** 2026-12-22 against `b5d81eaa5`

## Why it matters (for the user)
Move several things at once, film clips and sounds too, without anything falling out of step, and reach the thing you
want even when it is behind something else.

## Done when
- [ ] a. One picked set shared by the timeline and the picture, for every kind of object. Moving it is one Undo.
- [ ] b. The push tab beside the playhead time slides everything after it.
- [ ] c. The pile lists what is under a finger on the picture, opened by a gesture that is not a hold.
- [ ] Emulator pictures looked at; thumb checks for a real phone listed below.
- [ ] STATE.md row.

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
- Emulator walk: `tools/cloud/emulator/scripts/ux_grp_pick.sh`.
