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

## The owner's picks (12-23): `A1 B1 C3 D1 E1 F3 G2 H1`, exactly as recommended
Hold to pick; buttons by the thumb; a Together button or drop one on the other; a coloured tie; tap the group, tap again
for one; the push tab and After; hold the picture for the pile; a stitch between a sound and its film clip.

## To build, each landing by itself
- [x] d. Hold picks, drag on an empty lane for a box, a sweep adds, no mode to leave, the buttons by the thumb with
  After, the pile on a hold. Landed 3b7a2fd78 (12-23): Studio suite 423 passed, emulator walk `ux_grp_hold.sh` 21 of 21
  (run 51291766778), [pictures](../screens/ux-grp-hold-20261223/after_holding_and_sweeping.png). The Note 9 run is owed.
  Left out: the design page's Add button (a hold or a sweep adds). "More" stays until Joybot takes line up, fade and trim.
- [x] e. Together, in time and on the picture, with the tie and tap / tap again. Old links open unchanged. Landed 3677e29ee
  (12-23): Studio suite 423 passed, move checks 8,672, emulator walk `ux_grp_together.sh` 25 of 25 (run 51303050829),
  [pictures](../screens/ux-grp-together-20261223/after_together.png). The pieces of something cut stay in its group
  (`Timeline.carryLinks`; checked for film and sound cuts, the same call for titles, sprites, picture-in-picture and
  adjustment layers is not). Known limits: moving a group on the picture moves only the members showing at the playhead;
  a link for opacity alone can no longer be made, and the ones a project already has keep working. The Note 9 run is owed.
- [x] f. Drop one thing on another to join. Nothing moves. Landed 18f3f8d4d (12-23): rest it there half a second, it glows
  yellow and says what letting go does; Studio suite 423 passed, emulator walk `ux_grp_drop.sh` 13 of 13 (run 51310730015),
  [pictures](../screens/ux-grp-drop-20261223/after_drop_to_join.png). The Note 9 run is owed.
- [x] g. The stitch between a sound and its film clip. Landed 46fa08b96 (12-23): a small mark at the start of a sound under the
  film. Closed, the sound goes with the clip above it, as every sound did before; open, it keeps its own time when the film
  changes. One Undo, saved with the project, old projects open closed. Studio suite 423 passed, move checks 8,675, emulator
  walk `ux_grp_stitch.sh` 12 of 12 (run 51310730015), [pictures](../screens/ux-grp-stitch-20261223/after_stitch.png). The mark
  is left off bars lower than 60 dp and in gap mode. The Note 9 run is owed.
- [x] A note ("Together now. Nothing moved") shows above the buttons for what is picked, never over them (4470a4c4d, 12-23; phone
  and tablet emulators, [picture](../screens/ux-grp-together-20261223/after_note_above_buttons.png)). Any other row can ask
  for the same with the id `dialogkit_keep_clear`. With nothing picked, notes still cover the tool row, as across Studio.
- [x] One Note 9 run with 45 things on the timeline (queue 1364, 12-23, build bcba4a163): a box took 37 titles, Together kept
  them as one, they were still one after opening the project again, a tap on one picked all 37, one drag moved every one by
  1,995 ms and one Undo put every one back; the same on the picture, which was never black (0 of 7,033 ms filmed); freed, and
  nothing moved. The drag's middle frame is 24 ms against 19 ms for a plain scrub: a little slower, and it still follows.
- [x] The Note 9 check of a hold, a sweep, After, drop to join and the stitch: 16 of 16 (queue 1370, 12-23, build ec34fab66,
  `ux_grp_drop_note9.ps1`), one Undo each, pictures looked at.
- [x] Found on the way (queue 1366): a tap on the ICON of After, Together, More, Delete or Done did nothing, only the word
  under it worked. The icon had its own hover label, and Android gives the touch to any view with one. Fixed 88fd02442;
  `ux_grp_icons.sh` taps the icons: all five dead without the fix, all five work with it. The older walks missed it because
  the cloud phone reports the button's box cut short, so they tapped a strip above the icon.
- Older emulator walks that open a drawer by holding something on the timeline (`owed_studio_batch.sh`,
  `stu8v_line_up_many.sh`) now pick instead: they need a double tap, or the old hold in the Select button's settings.

## One hold rule (agreed with player-toolkit 12-23, whose sound editor pick B4 uses the same hold)
A hold takes what is under the finger. On anything on the timeline, a sound's bar included: let go to pick it, drag to move
it. Film is the exception (the owner, STU-8c): let go picks it, sideways goes on scrubbing, up or down lifts it. On an
empty spot: sweep a box. On the sound editor's big close-up wave: sweep a stretch of time. A plain swipe always
scrubs. Only one row of buttons by the thumb at a time.

## Settings (hold the Select button): today's ways stay reachable
- What a hold does: picks (A1), or opens the drawer (his 09-23 ruling).
- Where the buttons sit: by the thumb (B1), or above the selection.
- What the box takes: anything it touches, or only what is fully inside.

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

## 12-23: holds and sound editing tried together

`StudioHoldsTogetherTest` (motion-emu `holds`): hold and sweep on a clip, a wave, the words and empty lanes, with groups, stitches
and a picked stretch mixed, upright and sideways, finger and pen. One hold does one thing; Undo takes back one act.
Emulator: 4 of 4. Note 9 (12-23, queue 1425, 34907af28): 4 of 4, 138 checks, pictures looked at.
Found and fixed:
- One Undo of a cut that also moved a layer left a kept-together group 3 seconds off (`UndoManager.amendTopAction`).
- A pen that drifts a little while holding did not pick (`pick/HoldSlop`: pen 14 dp, finger 8).
- Sideways, the close-up was squeezed into the small picture; it stands beside it now.
- The tip about dragging swallowed the very drag it teaches.
