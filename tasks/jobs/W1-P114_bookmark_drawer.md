# W1-P114: the bookmarks menu as a Studio drawer, and bookmark dots on the mini-map

**Milestone:** wave 1  ·  **State:** 🟡  ·  **Owner:** open (only the owner's try is left)  ·  **Checked:** 2026-12-23 against `ac1513fb6`

## Why it matters (for the user)
Owner: the dropping-bookmarks menu was clumsy next to the newer drawers; dropping a bookmark should put a dot
of its colour on the top of the mini-map.

## Done when
- [x] Nothing the old menu did is lost; it looks and behaves like Studio's other drawers.
- [x] Drop in one tap with the last colour, without stopping playback; delete and move in one tap; one Undo each.
- [x] A dot per bookmark along the top of the mini-map; a tap near one goes to it.
- [x] An empty list goes straight to dropping the first one.
- [x] STATE.md row updated; Joybot's help says where things are (English).
- [ ] Owner tries it on a phone.

## Where it stands
`markers/MarksDrawer` (the popup `TimelineMarksPopup` is removed; git has it), `markers/MiniDots`,
`markers/MarkColour`, the mini-map in `timeline/EditorTimelineView`. Old projects' marks files are read and
written as before.

Touches, old menu -> new drawer: recolour 3 -> 2, move to the playhead (type the time) -> 1, delete 2 -> 1,
drop 1 -> 1 (now in any colour). Set In/Out, Loop, Export and Chapters are on the Regions tab; a row's pencil
keeps the full edit sheet (name, exact time, region end, colour, delete).

Proof: emulator walk `marks_drawer` (run 51306541909): drop while playing, one-tap delete, one Undo, dot tap,
empty list, upright and sideways; sound-only project drawn with its dots; `run-marks.sh`, `run-helppick.sh`.
Before pictures: run 51284896817. **Note 9 12-23 (queue 1366-bkmk-drawer-note9): all PASS** (drop while playing,
one-tap delete, one Undo, dot tap; the time pill read 00:14.988 for a bookmark at 15.000, under one frame).

## What is left
- [ ] Owner: open the Marks drawer (hold the time on the playhead), drop a few while it plays, tap a dot.

## Files and traps
- The drawer is at the top like Studio's others, so the quickest drop by thumb is still a tap on the playhead
  time (it uses the last colour).
- `uiautomator dump` waits for the screen to be still, so a walk must not dump while the film plays.
