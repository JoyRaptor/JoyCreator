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
