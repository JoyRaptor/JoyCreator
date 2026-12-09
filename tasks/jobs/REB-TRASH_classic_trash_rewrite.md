# REB-TRASH: Rewrite the classic Trash behind Recently deleted

**Milestone:** M3  ·  **State:** ⬜  ·  **Owner:** open  ·  **Checked:** 2026-12-09 against `777579f8f`

## Why it matters (for the user)
Deleted recordings sit in FadCam's Trash (`utils/TrashManager.java`, about 3,500 lines with its screen). Recently
deleted already shows and restores them, but the store underneath is FadCam's, and a mistake there loses work people
meant to keep.

## Done when
- [ ] A parity check: everything the classic Trash screen does (list, restore, restore to Downloads, delete for good,
      auto-empty after N days) is in Recently deleted, phone-proven.
- [ ] The hidden doors (long-press on the Lobby logo, the Classic row) open Recently deleted only.
- [ ] `TrashManager` rewritten small with the same files on disk: a JVM test proves old trash folders and their
      index still restore after the rewrite, and that nothing is deleted early.
- [ ] Owner answer FR1-h for the classic Trash screen; then it is removed.
- [ ] STATE.md Recently deleted row updated.

## Where it stands
- FREE-1 verdict ([FREE-1](FREE-1_fadcam_inventory.md)): "parity check of Recently deleted, then re-point the hidden
  doors; its rewrite needs its own careful job". Files: `utils/TrashManager.java`, `ui/TrashFragment.java` (1,774
  lines), `ui/trash/*`, `joyfolder/studio/JoyTrashBridge.java`, `ui/library/TrashUndo.java`.

## What is left
- [ ] Parity list, then gaps built.
- [ ] Rewrite with the restore-old-trash test first (break test must fail first).

## Files and traps
- Work-loss risk: never change the on-disk layout without a migration test (SAFE-1).
