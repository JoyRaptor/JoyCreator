Picked: Undo after a Library "Move to Trash" (Library, audit Table 1 row 31; FILE-1 card note 11-27)

**Why this one.** Slot 9. Ranked items 1-12 are landed or have result notes, and the open `cloud-job/20-*` branches cover the
time scrubber, model routing, before/after, symmetry undo, SpriteLab shortcuts/zoom/names, luma key, B-roll index, help rows,
STU-E3, layer names and the "coming soon" rows. Two Joybot rows (the tricks action, "Show me around") turned out to be built already
(`do_trick`, `TrickWords`, the lobby tour in STATE): the audit is stale there. The FILE-1 card says an Undo toast after a Library trash
"is a new control, not built, his call"; it follows the standing one-undo-step rule, so I built it.

**What was wrong.** Moving something to Trash from the Library (long-press sheet or "Choose several" bar) only showed a toast;
the way back was Settings > Recently deleted.

**What changed.**
- `ui/library/TrashUndo.java` (new, pure): finds exactly the Trash entries a move added (Trash read before and after), and splits them
  into folder items / chosen-folder recordings / app recordings. Older deleted things are never touched.
- `LibraryActions`: `trash` and `trashAll` now report what they added (`TrashDone`); new `undoTrash` restores them the way the Trash
  screen's Restore does (`JoyTrashBridge.restore`, `TrashManager.restoreItemsFromTrash`, files-restored broadcast).
- `LibraryFragment`, `LibraryItemSheet`: after a successful move a bar with **Undo** shows for 8 s (one tap undoes the whole move, so
  one batch is one undo step); failures still show the plain toast. English and German `library_undo_trash`.
- `tools/jvm-harness/TrashUndoTest.java`, `run-trashundo.sh`, a tiny `stubs-trashundo/Constants.java`.
- STATE row (Library multi-select) and audit row 31 updated.

**Tests.** Failing first: `results/20-trashundo-fail-first.txt` (the class did not exist, so the harness would not build). Passing:
`results/20-trashundo-pass.txt` (8 checks: nothing added, one added beside older items, same name trashed twice, null cases, the
three-way split). `:app:compileDefaultDebugJavaWithJavac` passes; copy-lint, deadstate-lint and english-lint pass.

**Needs the Note 9.** Trash a drawing, a project, a sprite sheet/folder file and a recording (app folder and chosen-folder) from
the sheet and from a batch; tap Undo within 8 s; check each is back and the Library list refreshes. Check the bar doesn't sit
under the Library dock.

**Not done.** The Before/after snapshot assumes the Trash lists both places (app Trash and Joy folder Trash); a drawing trashed
through `DrawingLibrary.delete` was assumed to land in the folder Trash as the code comment says, not run. Other languages fall back to
English for the one new string. No Move action in the Library (audit row 31's other half) and no "recording when the folder is
missing" check: both still need an owner real-use look.
