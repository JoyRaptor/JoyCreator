# Avatar Studio: look and feel, pilot vs phone room (job 08, 2026-12)

Pilot = `tools/avatarlab/index.html` css (1 css px = 1 dp on its 411 px phone). Phone = `app/src/main/java/cc/joycreator/avatar/`.
Numbers the fixes use live in `ui/RoomLook.java`; `tools/jvm-harness/run-avatar-look.sh` reads the pilot css and fails if the phone drifts
or stops using them. Status: ✅ fixed in this job (host-proven, NOT yet seen on a screen), ⬜ open, ❓ owner's eye.
Made from reading both sides; no emulator in this job, so no screenshots (owed from `avatar-emu`).

## All screens (shared pieces)
| # | Piece | Pilot | Phone (before) | Fix | Status |
|---|---|---|---|---|---|
| 1 | Section label (`.lab`) | mono 10 px, spacing .1em, margin 14 / 7, hairline after the words | 8 sp (Studio sheet size), spacing .14em, pad 10 / 6, no hairline | 10 sp, .1em | ✅ size/spacing; ⬜ hairline and margins |
| 2 | Chip (`.chip`) | 32 high, side pad 12, 12.5 px, medium | 32 high, pad 13, 12 sp | pad 12, 12.5 sp | ✅ |
| 3 | Slider row (`.sl`) | one line: label column 104, track, value column 44; min height 32; label 12.5 dim; value mono 11 ink, right | label over track, label 13 light, value 12 dim above right | one line with the same columns and type; tablet 320 dp cap kept | ✅ |
| 4 | Note (`.note`) | 12.5 px dim, line 1.4 | 12 sp (Studio's DESC_SP) | 12.5 sp | ✅ |
| 5 | Tick box (`.tg`) | box 22, radius 7, row min 34, words 12.5 | box 24, radius 6, min 40, words 13 | pilot values | ✅ (Perform ticks; other ticks in StickSheet / FaceWalkDrawer still 24 / 6 / 40: ⬜) |
| 6 | Track and thumb | track 4 dp line2 grey, thumb 18 dp ink | system SeekBar tinted cyan | custom drawables | ⬜ ❓ (cyan thumb is the Studio house look; owner to say) |
| 7 | Hint line (`#coach`) | veil pill top-left, radius 12, pad 6 / 10, 12 px, stage name in cyan, blurred | plain 12 sp text drawn at the stage's bottom-left (`StageView` line 581) | move to a top-left pill; stage room maths (`bottom = h - 28 dp`) changes with it | ⬜ |
| 8 | Stage tools (`#tools`) | 34 dp round veil buttons, right top, gap 6 | 36 dp, gap 8 | 34 / 6 | ⬜ (small) |
| 9 | Top bar (`#top`) | 46 high, panel colour, 1 px line under | 44 | 46 | ✅ |
| 10 | Panel (`#panel`) | 47 % of the height, 39 % in Perform | 48 % | 47 %; Perform 39 % | ✅ 47 %; ⬜ Perform 39 % |
| 11 | Stage row (`.rail`) | grey pill rail, 36 high, 12.5 px, chosen = cyan | 13 sp, no rail pill behind | 12.5 sp | ✅ size; ⬜ rail pill |
| 12 | Panel title (`.ptitle h2`) | 19 px display, extra bold, with the one-line help under (12.5 dim) | 14.5 sp | 19 sp (needs room: the phone header is 44 high with the Parts / Layers switch) | ⬜ ❓ |
| 13 | Parts / Layers switch (`.seg`) | pill, 28 high, 12 px | two squares radius 10, 64 x 32 | pill radius | ⬜ |
| 14 | Pad (`.pad`) | 132 square, radius 16, surface colour, 1 px line | head pad: check `HeadPad` | match | ⬜ |
| 15 | Doors (`.door`) | raised card radius 14, pad 11 / 12, 40 dp gradient glyph, name 14 display bold, small 12 dim | text rows, 52 min, name 14, sub 11 faint, no card | card + glyph | ⬜ ❓ (gradient glyph vs "no colour but to guide") |
| 16 | Menu cards (`.sc`) | 96 x 124, radius 14, raised, name 12.5 display bold, caption mono 9 faint; New = purple gradient | see `RoomMenu` / `SceneCards` (sizes not matched yet) | match | ⬜ |
| 17 | Take bar (`.transport`) | record 44 round, timeline 44 high radius 12 on surface with 1 px line, play | record 40, strip 54 high (words above the lane bars, on purpose) | record 44; keep 54 | ⬜ |
| 18 | Motion / transitions | crumb slide 0.22 s, chip hover, tick scale .12 s, panel press scale | press scale .97, 140 ms (SheetKit) | none needed on a touch phone | ➖ |

## By screen
- **Menu:** rows 15, 16 (cards), plus the Create new avatar card (PARITY 39) owed.
- **Set up:** rows 1 to 6 reach every card through `MotionSections` / `RoomChip` / `RoomType`.
- **Arrange:** the same shared pieces; the stance row's pictures are PARITY 25, not a look issue.
- **Motion:** the same shared pieces (sliders are the biggest visible change: one line instead of two).
- **Perform:** rows 5, 10, 17; pads (14).

## Questions for the owner
1. The slider track and thumb: keep the Studio cyan thumb, or copy the pilot's grey track and white thumb (row 6)?
2. The hint line: move it up into the pilot's glass pill at the top of the stage (row 7)? It costs the stage no height but covers the picture's top corner.
3. Panel title at 19 px (row 12): it crowds the Parts / Layers switch on a narrow phone. Drop the switch into the top bar?
4. The pilot's doors carry a purple gradient glyph (row 15). Studio's house look uses colour only to guide: keep the gradient?
