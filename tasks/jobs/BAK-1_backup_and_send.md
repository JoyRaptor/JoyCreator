# BAK-1: Back up the folder off the phone, and send work to another device

**Milestone:** launch  ·  **State:** 🟡  ·  **Owner:** jb-tools (Claude Opus 5.5)  ·  **Checked:** 2026-12-18 on the Note 9 and the emulator

## Why it matters (for the user)
Work lives in the Joy Creator folder, which survives an uninstall, but nothing copies it off the phone: a lost or broken
phone loses everything. And nothing hands a drawing or a project to another phone or tablet.

## Done when
- [x] **Back up now** writes one dated zip of the whole folder to a place the person picks (SD card, USB drive, or a
      cloud folder through Android's picker: Drive, OneDrive, Dropbox). No subscription, no server of ours.
- [x] **Restore from a backup** brings back what is missing and never replaces a file in the folder: where a file
      differs, the one here stays; a backup copy that is newer comes back beside it under a dated name. The person sees
      the counts and says yes first.
- [x] **Weekly reminder** (optional, a tick box): when Joy Creator opens and the last backup is a week old, it asks.
- [x] **Send to another device** from the Library: a drawing goes as its one `.joybrush` file, a Studio project as one
      `<Name>.joy` package (the project bundle zip), through the share sheet (Quick Share, Nearby, a chat app).
- [x] On the other device the file opens with Joy Creator (Open with / share to it) and is imported as a new item,
      never over existing work.
- [x] Fail-first harness; emulator check; Note 9 proof. **Left:** open on a second phone (tablet offline 12-18); the owner backs up to his own cloud folder once.
- [x] STATE row, help topic.

## Design (technical call, 12-18)
- Pure Java `studiokit/.../joyfolder/FolderBackup.java` over `JoyFs`: walk the whole folder (skip the folder's own
  Trash, its index, `Writing`, temp files), write `joycreator-backup.json` first (path, size, modified of every file),
  then each file; restore plans per file: ADD (missing), SAME, KEEP_HERE (the folder's copy is newer), BESIDE (the
  backup's copy is newer: written as `Name (backup 2026-12-18 14.03).ext`). Hidden files (Earlier versions, folder
  roles) are only ever added when missing. Zip paths that climb out are refused.
- (c) two-device folder sync is left to the person's own sync apps (Syncthing, Drive). Since 12-23 the app keeps both sides' work when they do (BAK-2, below).

## Where it stands
Inventory 12-18: settings JSON backup (FadCam), a project bundle zip (`ProjectBundle`, Studio's Export/Import bundle),
share-in that never overwrites (`ShareInActivity`), pack Open-with (`PackOpenActivity`); no whole-folder backup, no
project send, `.joybrush`/`.joy` not opened from Open with.

## Files and traps
- `ShareInRoute` (pure Java, routes by name), `ShareInActivity`, `PackOpenActivity` (VIEW octet-stream already lands
  there), `LibraryActions`/`LibraryItemSheet`, `ProjectBundle`, Settings hub keys (checked by `tools/settingshub-tests`).

## 12-18 built and proven (jb-tools, Claude Opus 5.5)

- **Rules** (`studiokit/.../joyfolder/FolderBackup.java`, `BackupSchedule.java`): `tools/jvm-harness/run-folderbackup.sh`
  28/0; it failed 14 of 22 against the stub first (branch `claude/jb-tools-backup-ff`, `a00ef7bee`). Studio suite 397/0
  in the cloud.
- **Screens:** `BackupActivity` (Settings › Folder and storage › Back up and restore; Library ⋮ › Back up or restore;
  the weekly ask from the lobby only when opened from the launcher icon, so `am start` test runs never see it).
  `ProjectSend` (Library › a project › Share → `<Name>.joy`, Consolidate first after asking). `ShareInActivity` imports
  a `.joy` as a new project (`ProjectBundle.importFromZip`, a new id) and mirrors it into the folder; `PackOpenActivity`
  hands a `.joy` / `.joybrush` opened with Open with to share-in.
- **Emulator** `bak_backup` 14/14 (run 50244431704): backup, zip contents, restore never replacing, Share on the
  project sheet, the .joy, Open with, a new project, Open in Studio.
- **Note 9** (queue, APK `206a7568e`): `jbtools-bak-a-n9b` the owner's real folder, 2,004 files / 6.7 GB backed up in
  380 s, restore plan 1 missing / 2,001 same / 1 changed (kept) / 1 newer (beside), all four TEST checks pass;
  `jbtools-bak-b-send-n9b` the TEST project packed (picture inside); `jbtools-bak-b-recv-n9` opened through Open with
  twice → two new projects, Open in Studio, folder copy; TEST files and projects removed.
- **Limits:** the backup copies while its screen is open (kept awake; Cancel and Back stop it, the half file is
  removed). A drawing travels as its own `.joybrush` (the Library's Share, unchanged); its Open-with hand-off is the same
  code as the `.joy` one but was not run with a drawing. Two-device folder sync is left to the person's own sync apps.
- **Follow-up seen:** `tools/settingshub-tests/run.sh` fails on main before this change (`settingshub_joybot_language`
  lives in `strings_joybot_language.xml`, the test reads only `strings_settings_hub.xml`).
- **12-22, edge hunt:** restore no longer skips a file that was changed after the backup: the backup's copy comes in beside
  it. A restored copy (and "Bring back an earlier copy") gets a new id inside, or the Library never listed it (`NewWork`).
  A damaged backup lists what landed before the damage. `run-folderbackup.sh` 42/42, 10 fail with the old rule. EDGE-b closed the same day: a damaged place loses only the file it is in, reading goes on after it, and the screen names what could not be read (53/53).

## BAK-2: moving house (front door + files, 2026-12-23)

A made-up messy folder (60 files, 82 MB: 10 projects in odd places and scripts, some sharing a name; 6 drawings, a character,
looks, a caption style, a font, notes, films, broken files) goes through each move on the emulator. Every file (contents) and every room's list is
compared before and after: `tools/cloud/emulator/house.py`, scripts `house_backup`, `house_move`, `house_two`.

| Move | Before | Now |
|---|---|---|
| Back up, wipe, reinstall, restore | whole | whole |
| Restore cut off half-way | nothing said so | the next opening offers Carry on; whole after it |
| Restore onto newer work | whole, but files moved since came back twice | newer work stays, the backup's version is beside it |
| New phone with only the folder | whole; files arriving after their project stayed missing | joined up as they arrive |
| Folder moved, then to a memory card | whole | whole |
| Two phones, one synced folder | **one phone's work overwrote the other's, unseen** | the other's work shows up; changed on both = both kept |

- **How:** each phone notes the folder copy it last wrote or read (`SharedCopy`, pure Java). Another copy there was written by
  somebody else: taken (ours kept in Earlier versions), or, if both changed, set aside as "<name> (other device <date>)", a piece of
  work of its own with the same id on both phones. Names sync apps give the losing side are recognised.
- **Weekly backup reminder never appeared:** the splash screen dropped the "opened by its icon" mark. Fixed (`SplashActivity.fromIcon`).
- **Fail first:** `run-folderbackup.sh` SharedCopy 35 (13 failed, and 3,929 of 4,000 random edits lost, with the old rule), FolderBackup 61
  (4 failed), and a restore closed at every step it takes on disk; the walks on the app before this: run 51406558724. `TwoPhonesTest` 6 in the cloud. Final walk: run 51448002514.
- **Limits:** not tried with a real sync app or two real phones (POINTS BAK-c). A sync app that lays one phone's *drawing* over the other's
  with a later date, without a conflict file, puts the other one in Earlier versions, not beside it. A look, character or
  palette file changed on both phones follows the sync app's own rule. A project deleted on one phone while the other still works on it comes back.
