# Job 99 result (2026-12-03, sixth pass)

## Landed on this branch (job 20 runs; one per feature)
- `-47168416594` name an item in its drawer (one Undo step). `run-itemlabel.sh` pass.
- `-47168737379` luma key (key out dark or bright). `run-key.sh` pass.
- `-47169392401` sprite editor "Name from clips" / "Copy names to". `run-cell-namer.sh` pass.
- `-47170127978` Joybot finds Library pictures by content. `run-libindex.sh` pass.
- `-47170396862` Joybot help answers for ten features. `run-ideas.sh` pass.
- `-47172324545` transitions keep the clip's volume curve. `run-transvol.sh` pass.
- `-47171295620` sprite preview zoom. `run-preview-zoom.sh` pass.
- `-47172985015` Studio "Chapters between my marks". `run-chapters.sh` pass.
- `-47173537550` About: old FadCam email/claims removed. `run-aboutleftovers.sh` pass.
- `-47167429458` nine "coming soon" gadget rows stay hidden. `run-launchdoors.sh` pass.

Conflicts were only in shared notes (STATE, audit, result note); I kept ours and saved each run's note as `results/20-next-from-audit-<run>.md`. STATE rows written by me.

Two fixes of mine after the merges:
- english-lint: the cell-naming merge added hard-coded English; moved to `values/strings_cell_naming.xml` (English only, not translated).
- undo-lint: the rename helper `refreshAfterRename` tripped the ratchet (it only redraws; the undo step is recorded by its caller). Added a comment saying so.

## Skipped
- Duplicates of features already landed or landed now: cell naming `-47169355981`, `-47169698066`; sprite keys `-47167417950`, `-47172576149`'s label (its source is a volume-plan variant), `-47172985015`'s label aside; transition volume `-47170807217`, `-47172576149`; preview zoom `-47171019440`; scrubber/routing/before-after/symmetry repeats; `-47164152153`.
- `-47165900921` sprite keys (SpriteKeys.java already exists here, different version).
- Older `19-rotation-fixes` and other `99-integrate-*` branches (other integrators / root cause unproven).
- Not checked by me one by one: the "failed first" output for each branch was taken from its own note, not re-run.

## Checks
- `:app:compileDefaultDebugJavaWithJavac` clean after the fixes.
- Each landed suite above passes; `run-studio-all`: 118 pass, 1 fail (`frame-parity`: runner has no numpy, environment, same as before). english-lint and undo-lint pass.
- Per the run instructions I did NOT push `joy-creator`; the workflow pushes this branch only. Someone must land it.

## Known limits
- "Copy names to other sheets" is not part of this sheet's Undo (the message says so); one-Undo-per-action is not fully met there.

## Phone checks owed (Note 9)
Drawer rename then Undo; luma Dark/Bright chips in the Chroma key tab; sprite "Name from clips" / "Copy names to"; Joybot "find my beach shots"; Joybot help answers; hear a transition under a faded clip; sprite preview zoom buttons; Chapters between marks then one Undo; About screen has no old email and Contact hidden; Settings/Capture side menu show no "coming soon" gadgets.
