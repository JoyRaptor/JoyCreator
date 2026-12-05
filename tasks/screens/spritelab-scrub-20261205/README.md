# SpriteLab: Grid and slicing first, number scrubbing, wallpaper (owner's Note 20 report, 2026-12-05)

| Picture | What it shows |
|---|---|
| `BEFORE_opens_on_alignment_note9.png` | Old build on the Note 9: SpriteLab opens on Play with ALIGNMENT on top; plain black around the sheet. |
| `BEFORE_slice_tab_note9.png` | Old build, Slice tab: the cols/rows pills he could not drag properly. |
| `BEFORE_opens_on_alignment_emulator.png` | Old build on the cloud emulator, same route as the fixed run: opens on Alignment. |
| `AFTER_opens_on_grid_and_slicing_wallpaper_emulator.png` | Fixed build (cloud emulator): opens straight on GRID & SLICING; the Joy Creator wallpaper around the sheet, the sheet itself on black. |
| `AFTER_after_seven_drags_emulator.png` | Fixed build after the seven real-finger drags of `sprite_scrub`: cols 4 → 21, nothing scrolled or jumped. |
| `AFTER_opens_on_grid_and_slicing_wallpaper_note9.png` | Fixed build on the Note 9 (Starguy): opens on GRID & SLICING, wallpaper around the sheet. |
| `AFTER_after_seven_drags_note9.png` | Fixed build on the Note 9 after the drags: cols 17, panel where it was. Seven undos then put Starguy back to 4 × 4 exactly. |

Drag numbers, real touch events (`input motionevent` DOWN, MOVEs, UP), cols pill:

| Drag | Old build, Note 9 | Fixed build, emulator | Fixed build, Note 9 |
|---|---|---|---|
| Up 160 px | 1 → 1 (nothing) | 4 → 12 | 4 → 12 |
| Down 100 px | 1 → 1 (nothing) | 12 → 7 | 12 → 7 |
| Right 120 px | 1 → 2, then stuck | 7 → 13 | 7 → 13 |
| Left 80 px | 2 → 1 | 13 → 9 | 13 → 9 |
| Right 160 px with a 1.5 s hold halfway | 1 → 2 | 13 → 21 (from 13) | 9 → 17 (from 9) |

Old build on the emulator (x pill, since it cannot open on Slice): opens on Alignment FAIL, up FAIL (the vertical drag counted as a tap and opened the type-a-number box), down FAIL; sideways passed.
Emulator runs: fixed 47556462207 (7/7), old 47556495664 (4/7). Script: `tools/cloud/emulator/scripts/sprite_scrub.sh`.
