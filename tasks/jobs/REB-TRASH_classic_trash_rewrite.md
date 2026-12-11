# REB-TRASH: Rewrite the classic Trash behind Recently deleted

**Milestone:** M3  ·  **State:** 🟡 rewrite landed 12-10 (emulator 14/14, Note 9 owed)  ·  **Owner:** open  ·  **Checked:** 2026-12-09 against `777579f8f`

## Why it matters (for the user)
Deleted recordings sit in FadCam's Trash (`utils/TrashManager.java`, about 3,500 lines with its screen). Recently
deleted already shows and restores them, but the store underneath is FadCam's, and a mistake there loses work people
meant to keep.

## Done when
- [ ] A parity check: everything the classic Trash screen does (list, restore, restore to Downloads, delete for good,
      auto-empty after N days) is in Recently deleted, phone-proven.
- [ ] The hidden doors open Recently deleted only. 12-10: the Lobby hold does (emulator `trash_screen.sh` run 48651804483).
      The "Classic trash" row in Options was removed, then **restored the same day** (owner rule: the old tool stays selectable
      beside the reworked one); it goes only after the Note 9 pass is on record and the owner has seen it.
- [x] `TrashManager` rewritten small with the same files on disk (12-10, see below): a JVM test proves old trash folders and their
      index still restore after the rewrite, and that nothing is deleted early.
- [ ] Owner answer FR1-h for the classic Trash screen; then it is removed.
- [x] STATE.md Recently deleted row updated (12-10).

## Where it stands
- FREE-1 verdict ([FREE-1](FREE-1_fadcam_inventory.md)): "parity check of Recently deleted, then re-point the hidden
  doors; its rewrite needs its own careful job". Files: `utils/TrashManager.java`, `ui/TrashFragment.java` (1,774
  lines), `ui/trash/*`, `joyfolder/studio/JoyTrashBridge.java`, `ui/library/TrashUndo.java`.

## What is left
- [x] Parity list (12-09, below).
- [ ] Gaps built: auto-empty now also runs at app start, at most every 6 h, through the same two calls the screens make (`ui/trash/TrashSweep.java`, 12-09, compiled; phone check owed). Card meta shows each file's size again (TrashText.meta, 12-09). 12-10 (`claude/trash-screen-wire`): the header shows the total size beside
      the count ("2 items · 22 B"; while choosing, the chosen ones' size), and Home listens for `ACTION_FILES_RESTORED` and refreshes its stats
      as Records does (`HomeFragment.registerFilesRestoredReceiver`). Proof: cloud compile 48645273079; emulator `trash_screen.sh` run
      48651804483 **11/11** (logo hold lands on Recently deleted, header "2 ITEMS · 22 B" then "1 SELECTED · 13 B" then "1 ITEM · 9 B",
      no Classic trash row, restore to Downloads byte-for-byte, Home logged its stats refresh, no crash). First run 48645624699 had the same
      app result; the script's own header read was wrong (capitals). Still owner calls: Evidence chip, DELETE-typed confirm.
- [x] Rewrite with the restore-old-trash test first (12-10, below).

## 12-10 rewrite landed (room-sweep worker)
- `utils/TrashStore.java` (pure Java, no Android): the list file, its `.tmp`/`.bak` siblings, the expiry rule, moves.
  `utils/TrashManager.java` is now ~300 lines over it, with **every public call and its behaviour unchanged** (the player's
  Undo restores right after a move: kept, asked by free1-screens). Same folders, same six saved names, same rule
  (`now - dateTrashed > minutes`; 0 = at once, -1 = never, default 30 days).
- Crash-safe moves: a copy goes to a temp name and is renamed only when whole; the original is removed after the list is
  saved, so a kill at any point leaves the original or the whole copy, never a half file and never nothing.
- **Old code kept selectable** until the Note 9 pass: Recently deleted › Options › "Use the old Trash code"
  (`TrashManagerClassic.java`, the 12-09 code verbatim; pref `trash_engine`).
- Proof: `TrashStoreTest` 48/48 (fail-first against the planted faults: old trash restores intact, nothing deleted early, a
  crash mid-move loses nothing, old items show after upgrade; in `run-studio-all.sh` as `trashstore`); cloud Studio 336/0.
  Emulator `trash_store.sh` (seeds an old-format list + files, opens Library › Recently deleted): old code run 48636350133
  and the rewrite run 48640456599 both **14/14**: 1-2 day items listed, the 40-day item expired (row and file gone),
  younger rows and files kept, restore puts `old_rec.mp4` in Downloads/Joy Creator byte-for-byte, its row and Trash file
  go, the other item stays, the list keeps its `.bak`.
- Owed after the rush: a Note 9 pass (a real recording deleted, restored, and an old Trash after installing over it);
  then drop `TrashManagerClassic` and the option.

## Files and traps
- Work-loss risk: never change the on-disk layout without a migration test (SAFE-1).

## Parity list (code read 12-09)

Short version: Recently deleted is a new face on the SAME store. It reads the same two lists and calls the same
`TrashManager` and `JoyTrashBridge` helpers as the classic screen (`ui/trash/TrashSource.java:73-77`,
`ui/trash/TrashActions.java:61-138`). So nothing is lost by the new screen; the gaps are screen-level. Paths below are
under `app/src/main/java/com/fadcam/` unless shown otherwise. C = classic, RD = Recently deleted.

| Ability | Classic (C) | Recently deleted (RD) | Gap? |
|---|---|---|---|
| List, newest first | `ui/TrashFragment.java:391-402` | `ui/trash/TrashFilter.java:18-28`, `TrashSource.java:76-77` | no |
| Sort choices | none (newest only) | none (newest only) | no |
| Filter | All / Records / Evidence chips `TrashFragment.java:404-420` | All + Projects / Drawings / Recordings / Photos / Other `trash/TrashKind.java:14-22` | Evidence chip gone: snapshot pictures land under Photos (`TrashClassifier.java:34`) |
| Thumbnails, video + photo | Glide of the trashed file `ui/TrashAdapter.java:346-359` | `TrashSource.java:119-121` | no |
| Thumbnails, Joy folder files | icon, or `previewUri` for image/video `TrashAdapter.java:326-345` | `TrashCovers` via `JoyTrashBridge.previewUri` (`TrashSource.java:122-123`); typed by Library classifier | no (RD better: projects, drawings, other) |
| Size on each card | `TrashAdapter.java:266-283` | none found in `ui/trash/*` (no `formatShortFileSize`) | yes |
| Header totals (videos, evidence, total size) | `TrashFragment.java:435-464` | count line only (`RecentlyDeletedFragment.java:210-217`) | yes (size) |
| Time left on card | `TrashAdapter.java:285-324` | `TrashExpiry.java:40-42`, `TrashText.java:23-28` | no |
| Tap to play / view | `TrashFragment.java:732-770` | `RecentlyDeletedFragment.java:246-259` (app-store video/photo only; folder items do nothing, as in C) | no |
| Restore, Joy folder items (back where they were) | `TrashFragment.java:1426-1445` | `TrashActions.java:69`, `TrashFlows.java:27-30` | no |
| Restore recordings: Downloads / app folder / original SAF | picker `TrashFragment.java:1369-1420`, then a confirm dialog `:1472-1493` | `TrashSheets.java:97-139` (same list from `getAvailableRestoreDestinations`), no second confirm | no (confirm dropped on purpose: `TrashFlows.java:14-17`) |
| After restore, other screens refresh | direct Records + Home refresh `TrashFragment.java:1499-1590`, broadcast as fallback | broadcast `ACTION_FILES_RESTORED` only (`TrashActions.java:74`) | check: Home stats refresh not proven (Records listens at `RecordsFragment.java:1399`) |
| Delete forever, one or many | typed "DELETE" sheet `TrashFragment.java:1684-1726` | Keep / red button sheet `TrashSheets.java:62-90`, `TrashFlows.java:37-43` | softer confirm; owner call |
| Empty all | typed "DELETE" `TrashFragment.java:1731-1772` | confirm sheet naming the count, `TrashFlows.java:46-51`; folder first then app (`TrashActions.java:114-115`) | softer confirm; owner call |
| Select many / select all | long-press + header tick `TrashFragment.java:197-245` | hold or tap, Options > Select all (`RecentlyDeletedFragment.java:285,294-300`) | no (select all only selects the chip being shown) |
| Auto-empty setting | `SharedPreferencesManager.java:91-94,1541`; picker `TrashFragment.java:898-980` | same pref, same ten choices `TrashPolicy.java:20-33`, picker `TrashOptionsSheet.java:68-89` | no |
| Auto-empty sweep | on screen open only `TrashFragment.java:150-158`; on rule change `:955` | on first open per screen `RecentlyDeletedFragment.java:126-128`; on rule change `TrashActions.java:131` | same weakness in both, see gaps |
| Empty state | `TrashFragment.java:650-660` | `trash/TrashEmpty.java`, `RecentlyDeletedFragment.java:204-206` | no |
| App lock | per screen instance, asks every open `TrashFragment.java:1261-1305` | `TrashLock.java:20-36`, session unlock shared with Library | different, probably better |
| Back while choosing | `TrashFragment.java:1190-1199` | `RecentlyDeletedFragment.java:139-146` | no |
| Undo after Library "Move to Trash" | none | Library only: `ui/library/TrashUndo.java:23-39`, `LibraryActions.java:296-319` | RD side only |

### One store or several?
Two stores, one list (the joining is `JoyTrashBridge.items`, `joyfolder/studio/JoyTrashBridge.java:62-77`):
- **App store** (`TrashManager`): Records deletes (`ui/RecordsFragment.java:4661`, `service/RecordsDeletionService.java:450`),
  Library recordings and snapshots (`ui/library/LibraryActions.java:355-362`), Forensics gallery evidence
  (`forensics/ui/ForensicsGalleryFragment.java:949`, sub-folder `ForensicsEvidence`), the watch app
  (`ui/WatchRecordsFragment.java:352`; `WatchTrashFragment` is its own screen over the same store).
- **Joy folder store** (`JoyFolder.trash`, `studiokit/.../joyfolder/JoyFolder.java:296-334`): Studio projects
  (`joyfolder/studio/StudioMirror.java:206,1351`), Library folder files and projects (`LibraryActions.java:328-354`),
  avatar (`cc/joycreator/avatar/file/CharacterStore.java:114`, `avatar/ui/SceneStore.java:101`), TextLab
  (`textlab/TlLookFiles.java:187`), VisLab (`vislab/room/LookFiles.java:307`), Joybot recipes
  (`ui/faditor/ai/joybot/RecipeStore.java:161`). Drawings go via `DrawingLibrary.delete` (`LibraryActions.java:325`);
  I did not open that class, so where a drawing lands is unverified.
Folder items live in the user's own folder, so they survive an uninstall; app-store items do not.

### Doors that open the classic TrashFragment
Only ONE is left: Recently deleted > Options > "Classic trash" (`ui/trash/RecentlyDeletedFragment.java:288-290`,
row built at `TrashOptionsSheet.java:58-62`). The Lobby logo hold (`ui/lobby/LobbyFragment.java:1587-1598`), Library
(`ui/library/LibraryFragment.java:500`), Home logo hold (`ui/HomeFragment.java:9652`), Storage settings
(`ui/StorageSettingsFragment.java:99`), Settings hub (`ui/settingshub/SettingsDestinations.java:65`), the
`open_overlay=trash` intent (`MainActivity.java:1102-1104`) and Joybot's "trash" navigate (`ui/faditor/ai/ChatPane.java:2924`)
all open Recently deleted already. The card's "hidden doors" line is out of date. Dead leftovers: unused
`import com.fadcam.ui.TrashFragment` at `LibraryFragment.java:28`, `LobbyFragment.java:45`, `SettingsDestinations.java:28`;
`HelpBook.java:261` still says "hold the logo to open the Trash" (still true). No `TAB_TRASH` exists.

## Gaps to build
1. **Sweep only runs when someone opens a Trash screen.** Nothing else calls `autoDeleteExpiredItems` or
   `JoyTrashBridge.autoDelete` (grep of the whole app); `JoyFolder.emptyOld` (30-day fallback, `JoyFolder.java:445`) has no
   caller. A person who never opens Recently deleted never has anything expire. Same in C, so not a regression; the
   rewrite should give it one runner (app start or a daily job), run the same way. Never earlier than the rule says.
2. **Size on cards and a total** (C shows both). Small: `TrashEntry.look` already carries size (`TrashSource.java:109-116`).
3. **Evidence chip** (snapshot gallery pictures) is folded into Photos; decide if Photos is enough (owner, FR1-h).
4. **Home stats refresh after restore**: C pokes HomeFragment directly (`TrashFragment.java:1558-1590`); RD only
   broadcasts. Phone-check Home's counts after a restore from RD.
5. **Confirm strength**: C makes you type DELETE for delete-forever and empty; RD uses Keep / red button. Owner decides
   which to keep; the card says "nothing deleted early".
6. **Drawings**: confirm where `DrawingLibrary.delete` puts a drawing and that RD restores it (restore goes through
   `JoyFolder.restore`, so only works if it is in the folder store).
7. **Phone proof**: nothing in `app/src/test` touches `TrashManager` or `trash_metadata`; `tools/trash-tests/TrashTests.java`
   covers only the pure `ui/trash` classes. The parity row is not "phone-proven" yet.
8. Last, once the owner answers FR1-h: remove classic `TrashFragment` (1,774 lines), `ui/TrashAdapter.java`,
   `fragment_trash.xml`, and the "Classic trash" row.

## On-disk layout (app store, `TrashManager`)
- **Files folder**: `context.getExternalFilesDir(null)/Trash/` (`TrashManager.java:71-91`; `Constants.java:562`). Files sit
  in a sub-folder by kind: `VideoRecordings/` (default, `Constants.java:564`), `ForensicsEvidence/`, `MiniApps/`
  (`:565-566`). Old items may also sit at the root with no sub-folder (the code falls back to root, `:466-468`).
- **Index**: `context.getFilesDir()/trash_metadata.json` (NOT inside the Trash folder; `Constants.java:563`, read at
  `:100-118`). Siblings: `trash_metadata.json.tmp` (write in progress) and `trash_metadata.json.bak` (the previous
  good list). A save writes `.tmp`, fsyncs, renames the old file to `.bak` (only if it still reads), renames `.tmp` into
  place (`:159-204`). Load: main file; if missing, 0 bytes or unparseable, then `.bak`; else empty list (`:100-150`).
- **Format**: a plain Gson JSON array of `TrashItem` (`model/TrashItem.java:7-13`), field names exactly:
  `originalUriString` (string; `Uri.toString()` of where it came from, e.g. `file:///.../FadCam/x.mp4` or
  `content://...`), `originalDisplayName` (string; the name to restore under), `trashFileName` (string; path RELATIVE
  to the Trash folder with `/`, e.g. `VideoRecordings/x.mp4`), `dateTrashed` (long, epoch ms), `isFromSaf` (boolean),
  `sizeBytes` (long, may be 0 in old entries). Example:
  `[{"originalUriString":"file:///sdcard/Android/data/x/files/FadCam/a.mp4","originalDisplayName":"a.mp4","trashFileName":"VideoRecordings/a.mp4","dateTrashed":1760000000000,"isFromSaf":false,"sizeBytes":1234}]`
- **Identity**: two items are equal when `trashFileName` and `dateTrashed` match (`TrashItem.java:90-99`).
  `TrashClassifier.keyOf` is `trashFileName + "|" + dateTrashed` (`ui/trash/TrashClassifier.java:25`).
- **Name clashes in Trash**: `name.ext`, then `name (1).ext` ... up to 1000, then a UUID (`TrashManager.java:460-502`).
- **How "original place" is remembered**: only loosely. Restore never uses `originalUriString` as a path. It puts the
  file under `originalDisplayName` in a destination the user picks: `Downloads/Joy Creator/` (`Constants.PUBLIC_FOLDER_NAME`,
  `:1028-1031`, media-scanned), the app's `files/FadCam/` (`Constants.RECORDING_DIRECTORY`, `:1033-1040`), or, if
  `isFromSaf`, the user's chosen custom SAF folder from prefs (`:807-927`). A taken name becomes `name (1).ext`
  (`:1058-1087`). A restore of a file missing from Trash drops its index row (`:714-720`).
- **Delete / expire**: delete removes the file then the row, even if the file would not delete (`:512-567`); Empty all
  deletes everything under `Trash/` recursively, then saves `[]` (`:576-617`); expiry is `now - dateTrashed > minutes`
  (`:1130-1134`); rule 0 means delete at once, and `moveToTrash` then skips the index entirely (`:372-380`); `-1`
  (`TRASH_AUTO_DELETE_NEVER`) keeps forever. Default is 30 days (`SharedPreferencesManager.java:93`).
- **JVM test recipe**: `TrashManager` needs a `Context` (`getExternalFilesDir`, `getFilesDir`) and
  `SharedPreferencesManager`, so a plain JVM test must fake both or the rewrite must take the two folders and the
  minutes as plain arguments. Test: build `<ext>/Trash/VideoRecordings/a.mp4` plus `<files>/trash_metadata.json` as above;
  load, restore to a temp dir, assert the file is there under `originalDisplayName` and the row is gone; also truncate the
  main file to 0 bytes with a `.bak` present and assert the list still loads; and assert nothing is deleted when
  `dateTrashed` is younger than the rule or the rule is -1.
- **Joy folder store (not TrashManager, for completeness)**: `<chosen folder>/.joycreator/Trash/<stamped name>` with the
  log `<chosen folder>/.joycreator/trash.json` = `{"items":[{"name":"<name in Trash>","from":"<relative path it had>","at":<epoch ms>}]}`
  (`JoyFolder.java:31-35,326-331,402-409`). `from` IS the original place, so Put back goes home (or beside it if the name
  is taken, `:357-374`). `JoyTrashBridge` shows these with `trashFileName = "joyfolder/" + name` (`JoyTrashBridge.java:31,71`).
  Pure Java in `studiokit`, so it already tests on a JVM.

## 12-09 format guard (before any rewrite)
`tools/trash-tests/run-format.ps1` (`TrashFormatTest`): a Trash list written by today's app (three entries, one from before sizes existed) reads back with every value; a list written now uses exactly the six saved names (`originalUriString, originalDisplayName, trashFileName, dateTrashed, isFromSaf, sizeBytes`); the list file and the Trash folder names are unchanged. 20/20 pass. Fails first: renaming `dateTrashed` in TrashItem gives 4 failures. Gson saves fields under their Java names, so a rename would silently hide every recording already in the Trash. Run it before and after any TrashManager rewrite.
- Home stats after a restore: the new screen already sends `ACTION_FILES_RESTORED` like the classic one (TrashActions:74); only a phone sighting is owed.
- Evidence chip: left out on purpose (TrashKind keeps five buckets; snapshots sit under Photos and the card tag says what they are). Not a gap.

## 12-11 Library Move to Trash and the item sheet (LIB-trash, LIB-sheet: closed)
- Move to Trash from the Library item sheet left the take in place for 2-3 minutes on the Note 9 (queue 349d: the trash
  job itself ran 150-173 s). Cause: `StudioMirror.usedByAnyProject` rescanned the index and stat'ed every file of every
  project copy through SAF. Now it reuses an index scanned in the last 60 s and skips the per-file stat (2b9db3d65);
  the Lobby's start-up folder jobs run chained, not as one long job (4255bf130). A "Moving to Trash…" toast shows at
  once and a refusal says why instead of the sheet just closing (005335366). Note 9 queue 349f: the take moved 12 s
  after the tap; LibraryActions logs `trash timing:` per step. Tab S8 349c PASS.
- The sheet opens fully expanded and scrolls (4077a1d6e), so Move to Trash is reachable on the Fold's short inner panel
  (fail-first: Fold 349 on the old code; proof: Fold 349e).
- Branch `claude/lib-trash`; emulator script `tools/cloud/emulator/scripts/library_sheet_short.sh` (sideways + large
  font; the old sheet also fits there, so it guards the scroll only).
