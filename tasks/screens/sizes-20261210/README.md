# Every room at four sizes (TAB-c, 2026-12-10/11)

Cloud emulator, joy-creator at 7e8202cc7 (upright) and 2f644d43f (sideways); runs 48715688167 and 48718975016.
Script: `tools/cloud/emulator/scripts/sizes_sweep.sh` (+ `_phone_side`, `_tab`, `_tab_side`), one room opened fresh
per shot, its activity checked in front (36 of 36 reached). Shots here are half size; contact sheets `sheet_<size>.jpg`.

| Size | Window | dp |
|---|---|---|
| `phone_up` | 1080x2220 @315, upright (the Note 9 as the owner uses it) | 548 x 1027 |
| `phone_side` | the same, turned | 1079 x 524 |
| `tab_up` | 1848x2960 @320, upright (Tab S8 Ultra-like) | 924 x 1480 |
| `tab_side` | the same, turned | 1480 x 844 |

Not covered: split screen and a folded phone (the Fold was checked by hand 11-14/15, see the TAB-1 card), and any
drawer, sheet or dialog inside a room (rooms only, as they open). Emulator pictures, not a device.

## What each room does at each size (by eye)

| Room | phone_up | phone_side | tab_up | tab_side |
|---|---|---|---|---|
| Lobby | ok | ok (hero left, Library right) | two columns, but everything sits in the top ~40%; the lower half is empty | two columns, top half only; lower half empty |
| Library | ok | ok | ok (cards across) | ok |
| Settings | ok | ok (640 dp column) | ok (640 dp column) | ok (640 dp column) |
| Capture | ok | ok (preview left, controls right) | ok | ok (preview left, controls right) |
| Studio editor | ok | ok | ok (big picture, timeline below) | ok |
| JoyBrush | ok | ok | ok | ok |
| VisLab | ok | ok (look full width, strip below) | ok | ok |
| TextLab | ok | **stays upright**: the activity is locked to portrait in the manifest | phone layout stretched: the sliders run the full 924 dp | **stays upright** (locked) |
| Avatar | ok | ok (stage left, panel right; first-run "Make one of your own" card open) | ok (layers column, stage, panel) | ok (three columns) |

## Found
- TextLab is locked upright (`android:screenOrientation="portrait"` on `cc.joycreator.textlab.TextLabActivity`),
  so it never turns on a phone or tablet, and on an upright tablet its knob list is a stretched phone layout.
  The front door + files lane took the stretch fix (12-11).
- The tablet lobby leaves its lower half empty, upright and sideways (already in the 11-13 survey; DR2-e "wide lobby").
