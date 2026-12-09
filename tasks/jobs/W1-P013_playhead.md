# W1-P013: Playhead rework (KineMaster-style)

**Milestone:** Wave 1 (post-ship ideas)  ·  **State:** 🟡 built, phone feel check owed  ·  **Owner:** Playhead rework worker (Claude Opus 5.5, 12-09)  ·  **Checked:** 2026-12-09 against `origin/joy-creator`

## Why it matters (for the user)
Scrubbing the Studio timeline should feel like KineMaster: the time is always readable at the playhead,
and a bookmark you placed grabs the playhead as you scrub past, so you land on it exactly and see it light up.

## Done when
- [x] Every point of the July 10-point checklist is built in its current form (list below).
- [x] Scrubbing past a bookmark catches the playhead on it (lights up, one haptic tick), and lets go as soon as the finger is out of reach.
- [x] The time chip grows while a finger scrubs (it had stopped growing).
- [x] Harness test `run-playheadcatch.sh` (in `run-studio-all.sh`); cloud `studio` suite green; cloud debug build green (run 48411136579).
- [ ] Phone feel check on the Note 9 (catch strength, tick, chip size while scrubbing).
- [x] STATE.md: no new row needed beyond the timeline marks row; noted there (see below).

## The 10-point checklist (from `tasks/PLAYHEAD_KINEMASTER_20260719.md`, device-verify list), against today's code

| # | Point | State 12-09 | Where |
|---|---|---|---|
| 1 | Time chip at the playhead, `mm:ss.mmm`, grows while scrubbing | **Partly → built.** Chip and format were there; the "scrubbing" flag was never set any more, so it never grew. Fixed. | `EditorTimelineView.drawPlayheadChip`, `updatePlayheadFromX`, `onTouchEvent` |
| 2 | `h:mm:ss.mmm` only past an hour | Done | `fmtChipTime` |
| 3 | Playhead and chip take the selected object's colour | Done in a newer form: owner ruling replaced it (playhead wears the capture gradient; the amber dashed slice span shows what is selected) | `resolvePlayheadContextColor`, `drawSliceSpan` |
| 4 | Amber while dragging a trim handle, animates back | Done | `resolvePlayheadContextColor`, `updatePlayheadContextColor` |
| 5 | Dotted top/bottom guides along the selected band | Done, now only while trimming (owner 09-23) and for every kind of object | `drawContextGuides` |
| 6 | Vertical dotted guide at the dragged edge | Done for clip and layer-object trims | `drawContextGuides` |
| 7 | Drop / remove / seek bookmarks on the ruler | Done in a newer form: STU-3 marks (tap the time chip drops one, tap a mark seeks, hold opens Marks) | `handleMarkerTouch`, `markers/` |
| 8 | Dragging on the ruler still scrubs | Done | `handleMarkerTouch` (move = scrub) |
| 9 | Pinch zoom, clip drag, object pickup unaffected | No code item; phone check owed | - |
| 10 | Bookmarks survive close and reopen | Done (marks store, project, undo) | `MarkerWorkspaceStore`, `BookmarkStore`, `FaditorEditorActivity.applyBookmarks` |

Extra from the P013 line, "bookmarks light it up, smoother scrubbing": the light-up existed (playhead and chip
take the mark's gradient when parked on one) but only within half a frame, which a thumb cannot hit while
scrubbing. **Built:** a bookmark catch (`timeline/PlayheadCatch`): within 6 dp of a mark (scaled by the shared
snap-reach setting; reach 0 turns it off) the playhead parks on the mark exactly, with one haptic tick. The
finger's own position is kept, so it walks off the mark as soon as the finger is out of reach. Applies to the
timeline scrub, the row-band scrub and the pan after a pinch; flings and the minimap are not caught.

## What is left
- [ ] Note 9 feel check: catch strength (6 dp), the tick, chip growing while scrubbing, item 9.

## Specs, handoffs and evidence
- `tasks/PLAYHEAD_KINEMASTER_20260719.md` (July lane, its checklist), `tasks/FUTURE_PLANS.md` 1.2 S20,
  `tasks/audits/launch_triage_20261114.md` STU-F4, `tasks/POSTSHIP_IDEAS.json` P013.
- Harness: `tools/jvm-harness/run-playheadcatch.sh`.

## Files and traps
- `app/.../timeline/EditorTimelineView.java` (scrub paths only: `scrubPlayheadBy`, `updatePlayheadFromX`),
  new `app/.../timeline/PlayheadCatch.java`.
- Trap: scrub callers must go through `scrubPlayheadBy`, never `centerX + scrollOffsetPx + distanceX`
  straight into `updatePlayheadFromX`, or a caught playhead would never let go of a slow finger.
