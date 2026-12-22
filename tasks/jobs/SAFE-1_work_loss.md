# SAFE-1: no way to lose work (the work-loss hunt)

**Milestone:** M1  ·  **State:** 🟡  ·  **Owner:** open (started by Claude Fable 5.2, 2026-11-10)  ·  **Checked:** 2026-11-10 against `origin/joy-creator` `d8617809d`

## Why it matters (for the user)
"Nothing breaks" and "uninstalling never loses work" are the app's first promises. This job hunts every way
a save, a delete, a move or a restart can lose something a person made, in every wing, and closes it.

## Done when
- [ ] Every finding in the [report](../audits/work_loss_20261110.md) is fixed, or parked with the owner's yes.
- [ ] Each fix has a test that fails on the old code, and the ones a person would see are tried on a phone.
- [ ] STATE.md §7 rows say what is proven.

## Where it stands
First pass 2026-11-10: three read-only agents listed every place each wing writes, deletes, moves or loads
user work; the lead (Fable) read the save paths end to end and confirmed each finding in the current code.
22 findings; 17 fixed and tested off the phone, see the report for each one's state and proof.

The tests that carry the proof (all run 2026-11-10):

| Test | What it proves | Result |
|---|---|---|
| `bash tools/jvm-harness/run-workloss.sh` | The real `ProjectStorage`: two holders of one project, racing saves, audio-only projects, a cut-off project file | 27 pass. The same checks on the code from before: 4 fail (audio-only one save behind; 35 of 150 racing saves wrong; 38 loads found no readable project) |
| `bash tools/jvm-harness/run-diskstamp.sh` | Noticing a file someone else wrote; keeping what a save replaces | 20 pass |
| `bash tools/jvm-harness/run-sidecars.sh` | Timeline marks ride in the folder copy and come back | 16 pass |
| `bash tools/joyfolder-tests/run.sh` | Folder core: streamed atomic write, repair in subfolders, Trash log rebuilt | 25 pass (21 old, 4 new) |
| `:joybrush-android:testDebugUnitTest` | `DrawingListRepairTest` (8), `WorkingSaveRestoreBindingTest` (6, 3 new), and the whole existing suite | all pass |

## What is left
- [ ] Phone checks (Note 9), one sitting: see "Owed on a phone" in the report (every pass adds to it).
- [x] The findings marked NOT STARTED in the report (F5, S11, S10, F6, F7): done by 11-23.
- [x] A way for a person to bring back a kept copy without an agent: Library item sheet, "Bring back an earlier
      copy" (built 11-23, `KeptCopiesSheet`; checked again 11-28).
- [x] Second pass: VisLab, SpriteLab, TextLab and export (11-23); third pass 11-28 (below).
- [x] J6, JoyBrush engine saves (wet paint owed at save time): fixed 12-17 (below). The 10-31 lost-tile cause stays unreproduced (ATLAS-SOLID; `repairLostTiles` mends one to blank).

## 12-05 Note 9 sitting ("Phone sweep" session, cloud build of `c5048bb75`)
Screens in `tasks/screens/phone-sweep-20261205/`. All on throwaway projects the session made.

| Check | Result |
|---|---|
| Edits survive Close & Save and reopen | PASS |
| S17 Library > hold a project > "Bring back an earlier copy" > pick by date > "Bring it back" | PASS (`07_` to `11_`): toast "Brought back the earlier copy.", the version in hand is kept too and listed as "Kept before an earlier restore", bringing that one back works as well. The first kept copy was planted by the session (`run-as`) in its own project |
| S17 with an empty / cut-off copy | PASS: "Could not bring that copy back. The project was not changed." |
| S15 export again under the same name | PASS (`12_`, `13_`): "Untitled audio 7 2.m4a" beside the untouched first file |
| Start a project from a video, Home, `am kill`, return from Recents | PASS (`14_` to `16_`): the same project comes back; the project count stays the same |
| SpriteLab (SP1, SP2, SP4), damaged drawing choice, folder copy of marks and drawings | not tried this sitting |
| TextLab / VisLab saves with the folder out of reach; a full phone | not tried: would need the folder grant revoked or the phone filled |

Seen on the way: on the Start New Project sheet the rows move up when "Scanning recordings..." ends (it can take
over 8 s here), so a tap on "Browse Device" can land on "Blank audio project".

## Specs, handoffs and evidence
- **Handoff (read this first to continue): [`tasks/HANDOFF_20261111_work_loss_and_review.md`](../HANDOFF_20261111_work_loss_and_review.md)**
- Code review of export, the timeline clock and the editor: [`tasks/audits/code_review_20261111.md`](../audits/code_review_20261111.md)
- Report and findings table: [`tasks/audits/work_loss_20261110.md`](../audits/work_loss_20261110.md)
- Related: [FILE-1](FILE-1_folder_leftovers.md) (storage roots outside the folder), JoyBrush `JB-LIVE-SAVE`
  (`tasks/joybrush/reviews/LIVE_SAVE_HANDOFF_20261104.md`).

## Files and traps
- `ProjectStorage` now has one lock per project and remembers what `project.json` looked like when it last
  read or wrote it. Load through the storage you will save with, or `changedOutside` cannot help you.
- An editor off screen that finds the file changed does **not** save; it reloads when it comes back. A writer
  that must change a project behind an editor goes through `JoybotStorage` (or signals `AIChatState`).
- `tools/jvm-harness/stubs-clipwarp/.../StudioMirror.java` is a stand-in: a new static method that
  `ProjectStorage` calls must be added there too, or four harness suites stop compiling.
- A test that uses `ProjectStorage.saveAsync` must end with `System.exit`: the writer thread keeps the JVM open.
- `DrawingLibrary` puts any `.joybrush` file in its folder back on the list. Never leave a stray one there.

## Second pass 2026-11-23 (job 13 of the build queue)
Every row of the report re-checked against today's code (the card's "NOT STARTED" list was already done: F5, S11, S10, F6, F7). Seven new findings fixed with host tests, the kept-copy restore function built, four more suites now run in the cloud. The full table, what was found and not fixed, and the owed Note 9 list are in the report's "Second pass, 2026-11-23" section. Nothing here has been seen on a phone.
- Open and not mine: J6 (JoyBrush engine lane); Parked with reasons in the report: VL3 (where a VisLab look's pictures live: owner/design), SP5 (SpriteLab does not reload after a Joybot job: needs a conflict rule and a phone), X1 (no path found), J6 (engine lane). Built 11-23: the kept-copy screen (Library item sheet), Save as in a TextLab title edit, a deleted VisLab look is set aside instead of destroyed. Nothing left that a PC can prove.

## 11-27 index write race (website lane; from STU-7's 11-23 note on the BOARD)
- **STU-7 saw** "Could not move .joycreator/index.json.joytmp into place" after an export (Finalized MP4s were fine). **Cause found by a test that fails on the old code:** `JoyFolder.writeAtomic` was `synchronized` per handle, but the folder is opened once per screen and service; two handles writing the same file (the index) took each other's temp and old copies ("Could not set aside" or "could not move ... into place"). **Fix:** one process-wide lock (`WRITE_LOCK`). Test `twoWritersOneFile` (two handles, 400 writes each): failed first with "Could not set aside .joycreator/index.json", now passes; `run.sh` 31 pass, LegacyFolderMove 35 pass. A lost index is rebuilt from the folder by `open`, so no work was at risk; the export itself had finished. Not seen on a phone (the race needs the export and a screen writing together: owed: one export while the Library is open).

## Third pass 2026-11-28 (Claude Opus 5.5)
Every open row checked against today's code (after JBX-36 streaming saves, the split load, the live-save close): the
report's host suites all pass; J1 holds on the new load path; J5 was closed 11-15 (`WorkingFileOwners`); the kept-copy
screen (S17) was already built 11-23. One new fix: a VisLab look deleted while the folder was away now reaches the
folder's Trash when it is back (`JoyFolder.trashCopy`, `run-vislab-home.sh` 31, failed first). Details and the owed
phone check: the report's "Third pass" section. Left: the phone sitting, J6 (engine lane), and VL3, SP5 and X1
(still parked).

## 12-08 phone-check sweep (cloud emulator; the Note 9 was not reachable, so nothing here is a phone pass)

- ✅ emulator, owed item (0): Library, **Bring back an earlier copy**, pick, confirm: the project returns to the copy, opens in Studio, and the version it replaced is kept (run 48113801288, [shots](../screens/phone-sweep-20261208/safe1_bringback.jpg)). The kept copy was placed by the test.
- ⬜ item (5), TextLab save with the folder away: not possible on the emulator (each look preview takes 60 to 100 s and touches stall). Items (1) to (4) and (6) not run. Note 9 owed.

## 12-17 J6 wet paint at save time, the folder copy, the owed phone checks (jb-tools, Claude Opus 5.5)

Branch `claude/jb-tools-safe`, landed on `joy-creator` (see POINTS log 12-17).

**J6, found by reading the save path, both gaps in `JbCanvasView.snapshotOf` (every save, the pause picture too):**
- **A wet wash left out of the save made on leaving.** A watercolour line's fade at the lift (1 s) counts as an open
  stroke; `WetSheet.settle` refuses while one is open, and the not-kept-wet read (leaving, Open another drawing) then read
  the layer without the wash. On Open another drawing the sheet was then thrown away for good.
- **The old engine's last dabs missing from the paint state.** A stroke ending with brush input the water had not taken in
  yet (`MediaAtlas.storesOwed`) was saved without it in its stores; undo paid it first (`settleOwed`), a save never did.
  The file showed the dabs, then lost them when the water ran again after the reopen.
- **Fix:** `settleWetForSave` before every save read: pay owed stores, finish the line fade, set the wash when not kept
  wet, and read through `withSheetStamped` so a wash the sheet still holds is in the file either way. A water room too
  tight to take the input in never fails the save (it goes ahead as before); `payOwedStores` clears its mark only once
  the stores are written.
- **Proof:** bench case `wetSaveProbe` (`joybrush-android/.../bench/WetSaveBench.kt`; `--es jb_bench wetSaveProbe --es
  jb_bench_brushes joybrush.watercolour`). Note 9, code before (`1a869b012`, queue `jbtools-safe-wetsave-ff-n9`): the
  leaving save held **0 px** of the wet wash in 2 of 2 runs, and 1 of 3 saves read owed paint. With the fix
  (`8e05de5ea`, `jbtools-safe-wetsave-fix-n9`): **2 of 2 PASS**, the wash 183k px in the save, 0 owed reads, no canvas
  errors. Tablet before: 1 and 2 of 3 owed reads (A held the wash there); after: the saves go through, but the tablet's
  62-area old-engine water room refuses frames during three quick washes, so input stays owed (row MED-r, paint lane). **12-22: fixed (9bd2eda1b) and proven on the tablet**, 2 of 2 runs with no refusal and no owed read; the build before it failed 2 of 2.

**FILE-b, the JoyBrush half:** autosaves copy into the folder at most once a minute, and a copy can fail or the app close
first; nothing caught the folder copy up but the drawing's next save (an uninstall then lost the difference). The list
now notes which save each folder copy is of (`folderCopyOf`), and the sync caught up any copy behind its working copy.
`DrawingListRepairTest.aFolderCopyLeftBehindItsWorkingCopyIsCaughtUpAtTheNextSync` failed on the old code (run of
`faba0b26a`, 1 of 894), passes now; a copy in step is not written again.

**SAFE-a (debug doors `folder-away on|off`, `joybrush_drawing_file`):**

| Check | Note 9 | Tablet |
|---|---|---|
| Damaged drawing: Try again / New drawing / Close, the file not written over by a swipe and Close | PASS (`jbtools-safe-a-n9b`) | PASS (`jbtools-safe-a-tab6`) |
| TextLab Save as with the folder away: waits in the app's own folder | PASS | PASS |
| ... the folder back, the shelf opened: in `Supplies/Looks`, gone from the app's folder | PASS (home a little after the run's 20 s look; found there by `jbtools-safe-looks-n9`) | PASS |

**12-22, SpriteLab (1) to (4): PASS on the Note 9** (`SpriteLabSafeTest`, queue `1251-safea-note9`, `1252-webfile-note9`). Stand-ins:
a read-only project folder for the full phone, a picker answered by the test, and the file read back from disk for the kill.

Not done: VisLab (6). Test files removed (the damaged drawing went to Trash through the Library sheet).
