# BAK-1: Back up the folder off the phone, and send work to another device

**Milestone:** launch  ·  **State:** 🔨  ·  **Owner:** jb-tools (Claude Opus 5.5)  ·  **Checked:** 2026-12-18 against `62e4cb495`

## Why it matters (for the user)
Work lives in the Joy Creator folder, which survives an uninstall, but nothing copies it off the phone: a lost or broken
phone loses everything. And nothing hands a drawing or a project to another phone or tablet.

## Done when
- [ ] **Back up now** writes one dated zip of the whole folder to a place the person picks (SD card, USB drive, or a
      cloud folder through Android's picker: Drive, OneDrive, Dropbox). No subscription, no server of ours.
- [ ] **Restore from a backup** brings back what is missing and never replaces a file in the folder: where a file
      differs, the one here stays; a backup copy that is newer comes back beside it under a dated name. The person sees
      the counts and says yes first.
- [ ] **Weekly reminder** (optional, a tick box): when Joy Creator opens and the last backup is a week old, it asks.
- [ ] **Send to another device** from the Library: a drawing goes as its one `.joybrush` file, a Studio project as one
      `<Name>.joy` package (the project bundle zip), through the share sheet (Quick Share, Nearby, a chat app).
- [ ] On the other device the file opens with Joy Creator (Open with / share to it) and is imported as a new item,
      never over existing work.
- [ ] Fail-first harness; emulator check; Note 9 + tablet proof (send from one, open on the other).
- [ ] STATE row, help topic.

## Design (technical call, 12-18)
- Pure Java `studiokit/.../joyfolder/FolderBackup.java` over `JoyFs`: walk the whole folder (skip the folder's own
  Trash, its index, `Writing`, temp files), write `joycreator-backup.json` first (path, size, modified of every file),
  then each file; restore plans per file: ADD (missing), SAME, KEEP_HERE (the folder's copy is newer), BESIDE (the
  backup's copy is newer: written as `Name (backup 2026-12-18 14.03).ext`). Hidden files (Earlier versions, folder
  roles) are only ever added when missing. Zip paths that climb out are refused.
- (c) two-device folder sync is left to the person's own sync apps (Syncthing, Drive).

## Where it stands
Inventory 12-18: settings JSON backup (FadCam), a project bundle zip (`ProjectBundle`, Studio's Export/Import bundle),
share-in that never overwrites (`ShareInActivity`), pack Open-with (`PackOpenActivity`); no whole-folder backup, no
project send, `.joybrush`/`.joy` not opened from Open with.

## Files and traps
- `ShareInRoute` (pure Java, routes by name), `ShareInActivity`, `PackOpenActivity` (VIEW octet-stream already lands
  there), `LibraryActions`/`LibraryItemSheet`, `ProjectBundle`, Settings hub keys (checked by `tools/settingshub-tests`).
