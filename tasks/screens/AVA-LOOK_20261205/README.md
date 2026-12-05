# The room's look against Studio's numbers (AVA look, 12-05)

Pictures from `AvatarCardsTest` on the cloud emulator, halved, 256 colours. `BEFORE_` = joy-creator `f7d7e0c7b` (runs 47506307479
phone, 47506363184 Pixel 4 landscape). `AFTER_` = `da87e9aaf` (landed as `a1a3be126`; runs 47511719573 phone, 47511761140
landscape, 47511737294 tablet; all three passed). There is no tablet BEFORE: that run sat 25 minutes in `ActivityScenario.launch`
(the room never gives an idle screen on the tablet) and took no picture; the test now starts the room by its intent.

`AvatarCardsTest` now measures Studio's look at every picture (`LookSweep`): described controls, nothing past the screen's side,
no typed glyphs, pills 32 or 36 dp, corners 8 / 20 / fully round, no cut-off words, sideways rows fade at the edge. On the old
room it found 64 problems (run 47506969492); on the AFTER tree none, on phone, landscape and tablet. The tablet's blank right
half (a 600 dp card holding one column) is logged as OPEN and does not fail yet: it needs two-column cards.

Not photographed: the face settings sheet (opened in code, no dialog showing 2.5 s later; `perform-face-sheet` shows Perform)
and the export sheet (`door-export-sheet`: the emulator could not save the character first, so the sheet never opened).

## Look part 2 (12-05)

`BEFORE_` here = commit `7557f3a5d` (the room unchanged, only the new checks): tablet run 47515919485 (failed on 7 blank right
halves and the face sheet's undescribed tap-beside area), Pixel 4 landscape on the same commit (failed: "Hold to talk" took 2
lines in 40 dp). `AFTER_` = `88fae011c` (tablet run 47519747785, passed, sweep "all on Studio's look") unless said otherwise.

- Two-column cards on a wide panel: BEFORE/AFTER `setup-eye-lower`, `motion-top`; AFTER `perform-joystick` (tablet): the
  performer's pads span both columns.
- The first picture: AFTER `setup-eye-tablet` is no longer black (the test waits for the stage; it drew after about 1.4 s).
- Pin names: BEFORE/AFTER `setup-head` (tablet): names on dark pills, apart, one per spot.
- Body map: BEFORE/AFTER `setup-body-map`: Left arm off the tail line, Head centred in its circle.
- Face settings sheet and export sheet, photographed for the first time: `perform-face-sheet` (BEFORE: Studio-teal chips; AFTER:
  the room's solid cyan ON), `door-export-sheet`.
- Sheet cutter, photographed for the first time: AFTER `door-sheet-cutter`.
- Built PARITY rows with their own card step: `parity-NN-*` (rows 4, 5, 13, 15, 17, 27, 30, 32, 34, 37, 38).

## Look part 3 (12-05)

`BEFORE_p3-*` = `a8ccbc5b0` (the room unchanged, only the new checks; tablet run 47524804455, FAILED on every item below).
`AFTER_p3-*` = `b2d1f1069` (tablet, passed, sweep "all on Studio's look"). All tablet portrait.

- Face sheet over the whole width: `perform-face-sheet` (BEFORE 1280 of 1600 px with the layers rail showing beside it; AFTER 1600).
  The pink-to-purple bar across the take bar's corner is the dialog kit's title tab on a sheet's top edge (Studio's shared part,
  it rides above every kit sheet); it is still there and still lies over the body map's lower labels while the sheet is open.
  "Shoulder sensitivity" now has its words whole (slider label column grows to 150 dp for a long name).
- Layers eyes: `layers-list` (BEFORE: solid cyan squares; AFTER: a plain eye, Studio's icon font, no box).
- One Neck dot: `setup-head` (BEFORE 6 dots named Neck; AFTER 1).
- EYELIDS heading no longer ends the left column alone: `setup-eye`, `setup-eye-lower`.
- Scene cards: see "Scene cards" below.

## Scene cards (12-05)

Files `BEFORE_sc-*` / `AFTER_sc-*` (`-phone` Pixel 4 portrait, `-tablet` Pixel tablet portrait), steps of `AvatarSceneRoomTest`
(1 chair open, 2 new scene sheet, 3-4 Meadow in Perform with the frame, 5 Set up, 6 Night, 7 Who comes in, 8-8b Topps in / undone,
9 Motion, 10 Perform, 10b frame sheet, 11 left). `AFTER_sc-edge-*`: the waiting tab (AvatarSceneEdgeTest), AFTER only (nothing to fix).
`BEFORE_` = the unchanged room (phone: c5048bb75 for steps 1-11, baff5e9a1 for 10b; tablet: 9c36721f1, which already had the add
card fixed). `AFTER_` = fcb409745 (phone and tablet room runs and edge runs all passed, LookSweep "all on Studio's look").

- Add card (`1`, `10`): the "+" was a typed character on a 9 dp corner; now Studio's icon-font plus on an 8 dp corner. The play-all /
  stop-all card in the Scene part used typed shape glyphs; now icon-font play and stop (not photographed: needs two scenes).
- The chair's chips (`1`): Scene / Character / Shots sat over the stage's round tools, whose icons showed through the see-through
  chips (a hand over "Character", a pause over "Shots"). They now sit left of the tool column.
- Frame sheet (`10b`): shape and margin chips were 40 and 34 dp tall; now Studio's 32 dp chip.
- Set picker, Who comes in, Set up, Arrange, Motion, the waiting tab, the strip: measured clean and looked at; nothing else read wrong.
- Tablet `AFTER_sc-1`: taken before the strip and the Scene chip's ON colour had drawn; the phone picture shows them.
- Left as they are (shared parts): the pink title tab of the dialog kit on every sheet's top edge; Joybot over a sheet's lower left.
- The header says "Topps" while a scene is open in Set up / Arrange: a behaviour question, not touched.
