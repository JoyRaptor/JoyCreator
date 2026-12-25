# FILE-1: Joy Creator folder and storage leftovers

**Milestone:** M1  ·  **State:** 🟡  ·  **Owner:** open (the folder lead's session, "App roadmap priorities", is retired)  ·  **Checked:** 2026-10-27 against the spec's §6

## Why it matters
"Uninstalling never loses your work, and everything lives in one folder you own" is a core promise. It is
built and mostly phone-proven; these are the last corners.

## Done when
- [ ] Everything in the spec's §6 is done or parked by the owner, and STATE §7 says so.

## Where it stands
Built 10-13 to 10-15 and mostly agent-proven on the Note 9: required first step, projects mirrored and
restored, Gather, one Trash with Undo, recordings and exports in the folder with readable names, the
Library reads it, share-in, big outside files linked with a warning and a yellow dot, Copy / Move / Leave,
the Space screen. Live spec: [`SPEC_20261013_FILE_MANAGEMENT.md`](../SPEC_20261013_FILE_MANAGEMENT.md) §4 (proof per piece) and §6 (open list).

## What is left
**Next (12-25, parked on the owner's word to slow down):** rebase `claude/happy-pike-length` (awkward shared files, Library order without a freeze, film lengths) on joy-creator; Studio suite, `FilmIndexTest`, then one emulator run of `share_awkward,libmess_many,libmess_behind`; land if green. The look picker (P066) waits on `claude/happy-pike-look` for a yes on `ChatPane`.

- [x] Undo after a Move: 11-15 PASS on the test Fold with a 44 MB file (Joybot Copy / Move / Leave card; Studio Undo then Redo kept the clip and its picture; the original is not put back in Downloads, which is the Move). [Report](../audits/device_checks_20261115.md).
- [x] Space → "Move unused to Trash…" (multi-select): the Note 9 pass is in the next lines (11-10 PASS); this box was stale.
- [x] 11-10 Share-in of a large file (over 25 MB) now asks Copy / Move / Leave (`ShareInActivity`, reusing `BringInDialog.Choice` + `OriginalsRemover`). Leave links only when the sharing app allows a lasting grant, else copies with a note. **Note 9 11-10 PASS** (a throwaway 31 MB file sent by an intent): the card "This is a large file (31 MB)" appears with Copy / Move / Leave / Cancel; Leave saved nothing in the folder and said "linked, not copied"; Move put a copy in the folder and removed the original. The first try exposed a bug (a `file://` share reported no size, so it skipped the choice); fixed by reading the size from the file. Not tried: Leave on a `content://` share whose app refuses a lasting link (falls back to copy; code path only), and Undo after a Move.
- [x] 11-10 Space → "Move unused to Trash…" PASS on the Note 9: the list pre-ticks every unused file (careful on a real phone); with only my throwaway ticked, "1 file moved to Trash", the folder went 643 → 611 MB, the file left the folder, the Trash showed it.
- [ ] In real use only (testing would litter his real folder): recording when the folder is missing, and the
      "make a Recordings folder?" offer after 20 loose recordings.
- [x] The JoyBrush half: [`joybrush/briefs/JOY_FOLDER_FOR_JOYBRUSH.md`](../joybrush/briefs/JOY_FOLDER_FOR_JOYBRUSH.md) §0
      (textured paper in thumbnails 11-13 c070fb5e1, "Open…" adds a new drawing 11-15 58f256930, **thumbnail = last view 12-05 f2c35462b**:
      the view the person left, clipped to the board, whole board when that view is mostly empty paper;
      [receipt](../joybrush/evidence/jb-leftovers-20261205/README.md)). Animation frames in the picture: done 12-09
      (L4a, `ThumbnailAnimationTest`: a clip shows the frame it was left on). Doc name on rename: decided 12-11, the
      library's name is the name and nothing shown reads `doc.name` (brief §0 item 4). "Use this view as the cover":
      built 12-11 (⋯ → Files → "Use this view as the Library picture"; `LibraryCoverTest`, jb-android 831/0); Note 9 look owed.
- [ ] About a dozen storage roots still sit outside the shared space (avatars, fonts, voiceovers, drawing working copies).
- [ ] Later, owner's list: presets and settings into the folder, version history.
- [ ] Test leftovers on the Note 9, safe to delete: `/sdcard/Joy Creator (first test)`, the project
      "Restore video test" (a copy), `Camera 2026-10-13 23.51.mp4`, `z1.png`.

## 12-07 Note 9 (STU-4 fixes session, local build of `421a9d35d`)
- ✅ Big share-in progress line: a 3.1 GB file shared in shows "This is a large file", then "Saving... 213 MB of 3.1 GB" counting up (1.5 GB after 4 s), then "Saved in your Joy Creator folder". Fixed by bc800f476 (the line was written into a hidden view). Test file deleted after.

## 12-05 Note 9 ("Phone sweep" session, cloud build of `c5048bb75`)
Screens in `tasks/screens/phone-sweep-20261205/`.

| Check | Result |
|---|---|
| Large share-in (419 MB throwaway, "Copy into my folder") saves the file | PASS: "Saved in your Joy Creator folder", offers "Add to <open project>" |
| Big-copy progress "name: X of Y" | **FAIL** (`17_`): only "Saving…" for the whole copy (about 5 s) |
| Live pill while an export runs, seen in other rooms (SHELL-20) | PASS (`19_`, `20_`): "Exporting" in the lobby, on the Sprite Lab page and in the Library; gone once the export had finished. Opening the job from the pill and the recording pill were not seen. In the lobby it sits over the Joy Creator logo |
| 11-27 Space batch fixes (a move that fails part way) | not tried: no safe way to make a move fail on the phone |

**Repro of the fail:** share any video over 25 MB into Joy Creator > "Copy into my folder".
**Cause read in the code (not fixed here):** `ShareInActivity.startSaving` calls `show("Saving…", "", null)`;
`show` hides the body line when its text is empty, and `progressFor` only calls `body.setText(...)`, never making
the line visible again. So the progress is written into a hidden line.

## Files and traps
- Read the spec's §5 before building: it lists the existing parts this extends. Do not duplicate them.
- Any "is this file used?" logic must read the folder's `.joyproject` copies as well as the app projects.

## Checked 2026-11-24 (Sonnet lane, no phone; queue row 20)
- **Storage roots outside the shared space:** avatars and fonts are done (work-loss F6, `AvatarFolderCopy`, `FontFolderCopy`); a project's imported pictures, extracted audio and voiceover recordings (kept in the app's own `faditor_audio`) are copied into the folder beside its `.joyproject` by `StudioMirror`, so an uninstall does not lose them; the JoyBrush drawing working copies are app-private on purpose (the folder gets the finished `.joybrush`). Nothing else in this list is a PC job.
- **What is genuinely left:** the two in-real-use checks (recording with the folder missing; the "make a Recordings folder?" offer), the JoyBrush half of the folder (12-05: last view built; animation frames and a cover choice left), the owner's later list (presets and settings into the folder, version history), and the Note 9 test leftovers to delete. None can be proven on a PC.

## 11-24: the pack folder contract (roadmap plan row 7)
Done: see [PACK-1, "The pack folder contract"](PACK-1_joypacks.md). In short: `Supplies/Packs/<Pack name>/` holds each installed pack unzipped and readable; the person's own copies stay in the usual `Supplies/` homes and always win; removal goes to the Trash; the original `.joypack` is not kept. Helpers `PackFolders` with tests (28 pass).

## 11-24/27: large share-ins read in the code and fixed (website lane, no phone)
`ShareInActivity` (a big video or many files shared into Joy Creator). **Already sound:** the copy streams in 256 KB pieces on a background thread (flat memory for any size), writes to a temporary file and renames it only when whole, refuses a short copy (size must match), asks Copy / Move / Leave above 25 MB, deletes an original only after its copy is confirmed byte for byte, and checks free space before starting (primary storage).
**Real risks found and fixed:**
1. **Turning the phone started a second copy.** The screen had no `configChanges`, so a rotation recreated it and `onCreate` re-ran the whole share: two copies of a 2 GB file at once, the second named "... 2". Fixed in the manifest (the screen now handles orientation, size and theme changes in place).
2. **No sign of life on a big copy.** Only "Saving…". `JoyFolder.addFile` now takes a `Progress` callback (about every 1 MB); the card shows "clip.mp4: 1.2 GB of 2.0 GB", at most four updates a second, only for files over the large-file line.
3. **Out-of-space in operating-system words.** A failure part way ("write failed: ENOSPC...") reached the card as it was. `SpaceErrors` (pure Java) recognises it through the cause chain and the card says: the phone ran out of room, nothing half-finished was kept, free some space and share again. The up-front space check's message says the same.
**Proof:** `bash tools/joyfolder-tests/run.sh` 29 pass: a 5 MB stream reports a handful of rising progress steps ending at the full size (the test fails when progress is reported every chunk); a source that fails part way (ENOSPC) throws, leaves no file under the real name and no temporary file, and is read as out of room; the cause chain, another phrasing and an ordinary failure are told apart. Cloud debug build run 45457138879 on `d39d236ef`: green. Not looked at on a phone.
**Still open (needs a phone or a bigger change):** the copy runs while the screen is in front; if the person leaves it, Android may end the app mid-copy (the temporary file is then cleaned on next start, nothing half-saved shows). A foreground service for very large copies would close that; the free-space check only covers primary storage (an SD-card folder is not pre-checked, but the failure now says so plainly); no cancel button on the progress card.

## 11-27: Space's "Move unused to Trash" and the Library's undo, read in the code (website lane, no phone)
**Space, "Move unused to Trash" (fixed, with tests).** Three real faults, all in the batch path (`SpaceActivity.confirmTrashUnused` and `JoyFolder.trash`):
1. **A trash move that THROWS left the file renamed and not in Trash.** `JoyFolder.trash` first renames the file to its Trash stamp, then moves it; only a move that *returned false* put the name back, a move that *threw* (a full disk, a lost grant) skipped that. The new host test caught it (the file was not where it started). Fixed: any failure of the move puts the original name back.
2. **One failure hid and stopped the rest.** A failure on file 3 of 8 threw out of the loop: files 1 and 2 were already in Trash, the index was never saved, and the message said nothing was lost. `TrashBatch.run` carries on past a failure, always saves the index, and remembers which file failed and why.
3. **"Unused" was decided when the screen loaded.** A project could start using a file before the person pressed Move, and it was trashed anyway. Use is now read again at the moment of the move (`TrashBatch.plan`), and a file that has become used is left, and said so.
Plain summary (`TrashBatch.summary`): "2 files moved to Trash... 1 file was left because a project uses it now. Couldn't move X: the phone ran out of room... Nothing was lost."
**Proof:** `bash tools/joyfolder-tests/run.sh` 30 pass: plan keeps only ticked and not-in-use files; a run over four paths (one missing, one whose move throws ENOSPC) moves the other two, names the failing one with a plain reason, leaves it where it was, and a fresh open of the folder lists both trashed items (the index was saved). Cloud debug build run 46007550808 on `f7536319a`: green. Not looked at on a phone. The single-file Move to Trash (`confirmTrash`) uses the same `JoyFolder.trash`, so it gets fault 1's fix too.
**Library, "undo after a Move".** There is no Undo to fix in the Library: it has no "Move" action; its Move to Trash (item sheet and the batch bar) already refuses a file a project uses (`library_trash_in_use`) and trashes a TextLab look with its preview as one item. Getting a trashed file back is Settings → Recently deleted, with a selection to put several back at once (`TrashSelection`), which is one press for the whole selection. The card's "Undo after a Move" box (Studio's Copy / Move / Leave, Undo then Redo keeping the clip and its picture) passed on the test Fold 11-15. If the owner wants an "Undo" toast straight after a Library trash, that is a new control (it would call `JoyFolder.restore` for the items just moved): not built, his call.

## 11-27 Library sheet, rename, Move to Trash on the cloud emulator (website lane; run 46083022853, script `library_actions.sh`)
| Row | Result | Evidence |
|---|---|---|
| Library item sheet for a drawing (SHELL-12, first half) | ✅ PASS | hold a Library card: sheet with name, "Inside the app", date, Open / Rename / Move to Trash (`tasks/screens/emulator-20261127/library_item_sheet_drawing.jpg`) |
| Rename | ⏳ not confirmed | the rename field opened and took "Renamed_one", but the script never pressed the keyboard's tick, so the name stayed "Drawing 1": script gap, to fix (press Enter) |
| Move to Trash, then put back (FILE-1) | ⏳ not exercised | the sheet was still in rename when the script held the card again, so nothing was trashed (Recently deleted: empty, Library still 1 item): script gap |
| A missing file (SHELL-12, second half) | ⏳ not exercised | a drawing here is an entry in `files/joybrush/library.json` rather than a file of its own name, so the script's delete found nothing; needs the path read from that JSON |
| Photo item sheet | not run | the emulator has no photos in the Library; push one under the app's folder first |
No crash anywhere in the run (0 FATAL in the log). Note: the drawing's Library picture is the brush icon, not a thumbnail (nothing was drawn in it).
- **11-27 second and third emulator passes (runs 46091197325, 46093309796):** the rename dialog takes the typed name but the app's own **Rename button is hidden behind the keyboard**, and Enter / Back do not commit it, so the script has to tap the keyboard's tick key: fix in the script (next run). Because the rename never committed, the sheet stayed open and Move to Trash was not reached either (Recently deleted: empty). **A drawing that has never been saved has no file at all** (`files/joybrush/library.json` lists it, but no `.joybrush` file exists on disk): that is already the "missing file" case, and the Library listed it, opened its item sheet (`tasks/screens/emulator-20261127/library_sheet_unsaved_drawing.jpg`) and did not crash (0 FATAL). So SHELL-12's missing-file half: ✅ PASS (by this natural case). Rename and trash/put-back: still to confirm.
- **11-27 fourth emulator pass (run 46094413212):** ✅ **Rename PASS**: typing a new name and pressing the keyboard's tick renames the drawing; `library.json` holds "Renamed_one" and the Library card reads it (`tasks/screens/emulator-20261127/library_renamed.jpg`). **Move to Trash asks twice, by design**: the first tap turns the row red and says "Tap again to move to Trash" (`library_trash_asks_again.jpg`); the script only tapped once, so the move itself and the put-back from Recently deleted are still to confirm (script fixed to tap twice; next run).
- **11-27 fifth emulator pass (run 46095424100), Move to Trash on the emulator:** after the second tap the sheet closes and the drawing stays in the Library; Recently deleted is empty. **Cause read in `DrawingLibrary.delete`: with no Joy Creator folder chosen it refuses on purpose** ("your Joy Creator folder can't be reached, so it couldn't be put back later") and changes nothing, so nothing is lost. The emulator has no folder (the system picker is switched off so the first-run folder step is skipped), so **Move to Trash and Put back themselves cannot be proven here**: row stays ⏳ for a run with a folder (phone lane, or seed the folder). The refusal itself is ✅ the intended safe behaviour; the script did not catch the toast that says so (a screenshot right after the second tap would).
- **11-28 sixth emulator pass (run 46106900698), Move to Trash with a folder chosen:** ✅ the **folder helper works** (`lib_app.sh choose_folder`: the app accepts a folder one level inside Documents and says "Done. 0 projects are in your folder"). ⏳ The trash itself is **still not exercised**: the Library had 0 items in that run (no drawing was made after the folder step, so there was nothing to trash; Recently deleted and the put-back showed empty). Next step for whoever picks it up: after `choose_folder`, take a shot of the lobby before opening Joybot (the orb or Create-something step missed), then repeat the hold, Move to Trash twice, Recently deleted, Put back sequence from `folder_trash.sh`.
- **11-28 seventh emulator pass (run 46141300896, `folder_trash.sh`: folder chosen through the helper, a Studio project made, Library): ✅ Move to Trash and Put back PASS.** Hold the project card, Move to Trash, tap again: the project leaves the Library; Recently deleted lists "Untitled audio, PROJECT, 30 days left" (`tasks/screens/emulator-20261127/file1_trash_recently_deleted.jpg`); Restore puts it back and the Library lists it again (`file1_trash_put_back_library.jpg`); on disk `Documents/JoyCreatorTest/Untitled audio.joyproject` and the Trash index are present after. (A JoyBrush drawing that was never drawn on has no file, so it cannot show the trash; a drawing with paint on it needs a real stroke, which adb swipes do not make: phone lane.) Rows closed on the emulator: SHELL-12 (sheet, missing file), FILE-1 Rename and Move to Trash + Put back.

## 12-06 resume note: share-in progress line
Branch `claude/studio-fixes-20261206` (pushed, NOT landed; thread "Fix the open Studio bugs", 12-06, wrapped up early to save credits).
- ✅ built, not phone-checked: the big share-in's progress ("clip.mp4: X of Y") now shows: `ShareInActivity.showBody` makes the hidden line visible. Test `run-shareinprogress.sh` (failed before). Owed: Note 9 re-run of the 12-05 repro, then land.

## 12-08 phone-check sweep (cloud emulator; the Note 9 was not reachable, so nothing here is a phone pass)

- ✅ emulator: 22 loose recordings among 30 other files get the offer, **Make Recordings folder** moves all 22 and nothing else.
- ✅ emulator: with the Joy Creator folder moved away, a recording is kept inside the app and the notice says so (run 48103306806, [shots](../screens/phone-sweep-20261208/file1.jpg)).

## 12-09 Library: project tags (W1-P082), a supplies and presets row (W1-P085), FILE-d second half
Branch `claude/library-tags-20261209` (not landed; front door + files lane, agent worktree). No phone.

**Project tags, where they live and why.** One readable `Tags.json` at the top of the Joy Creator folder,
written only by the Library (`ProjectTags`, `ProjectTagsFile`). Not a field in each `.joyproject`: that file is
rewritten by StudioMirror from the app's working copy a few seconds after every Studio save, and the Studio's
model does not carry a field it does not know, so a tag set from the Library while the project is open in the
Studio would be wiped by its next save. A file only the Library writes cannot race the Studio.
- Shape: `{"about": "...", "projects": [{"name": "Beach day", "tags": ["holiday"], "id": "..."}]}`. A project is
  found by **id** (a rename in the Studio or a file manager keeps its tags); a line typed by hand with no id is
  found by **name** (case and accents ignored) and gets the id the first time the app writes it. Also accepted by
  hand: `"projects": {"Beach day": ["holiday"]}`, a single tag as a string, a bare number, trailing commas,
  comments. Junk entries are skipped.
- **A broken hand edit is never destroyed:** if Tags.json is not JSON, the next tag change first puts the broken
  file in the Trash byte for byte (Recently deleted brings it back), then writes the new one.
- **Rename:** a Library rename updates the project's line so the file stays readable (the id keeps the tags
  attached even when renamed elsewhere). **Trash:** the line is kept on purpose; it matches nothing while the
  project is in the Trash, and Put back brings the tags back with it. A Trash that is emptied leaves an inert
  line (harmless; pruning it is a later nicety).
- Space never offers Tags.json in "Move unused to Trash"; the Library never lists it as a document.
- **In the app:** hold a project, **Add tags** (or "Tags: holiday, kids"): every tag in use as one chip row, ON
  (solid cyan, icon cut out) where this project has it; one tap puts a tag on or takes it off and is saved at
  once (a second tap is the undo; the Library has no undo stack to join). A field adds a new tag. Under the
  Projects chip a **tag row** (All, then each tag with its count) filters the list; search also finds tags. Every
  chip and button has a hover label. No folder chosen: it says tags are kept in the folder and changes nothing.

**Supplies and presets row.** Already shown before this: the person's own supplies in the folder (brushes,
papers, palettes with real previews; TextLab looks with their moving sheet; fonts), and each installed pack as
one card with no size. Filled now: the chip reads **Supplies and presets**; a shelf row under it (Brushes, Papers,
Palettes, Looks, Grades, Caption styles, Fonts, Packs; only shelves that hold anything); **every preset inside an
installed pack is a card of its own**, "in Film titles", with the pack's own moving previews linked and never
remade (nothing writes inside a pack); pack presets open but cannot be renamed or trashed one by one (the pack
folder contract); a supply with no picture shows its shelf's icon instead of the font glyph (`SupplyGroup`).

**FILE-d second half.** A pack's card shows its real size (every file inside it, hidden work left out;
`PackContents`, bounded at 2,000 files and 6 levels). A project's sheet says how many voiceovers it has and what
they take up ("2 voiceovers · 3.1 MB"; `ProjectVoiceovers`: the Studio's "Voiceover" label or its
`voiceover_<time>.wav` file).

**Proof.** `bash tools/jvm-harness/run-librarytags.sh`: **69 pass** (tags model, hand-edited files, Tags.json on a
real folder on disk including the broken-file-to-Trash path, tag filter and counts, shelves, pack contents and
size, voiceover rule). Each of six deliberate breaks made it fail first: name fallback ignoring ids (1 fail), no
Trash copy of a broken file (2), search not reading tags (1), hidden pack files counted (2), no trailing-comma
forgiveness (3+), a no-op change writing anyway (1). Existing `tools/library-tests/run.sh` and
`run-libraryclassifier.sh` still pass. Cloud debug build of 114e1a85d: green (run 48393132375; the first build,
92c2f4cab, failed on an uncaught IOException in FolderReader, fixed). Emulator phone runs 48398312771 and
48401662614 (`library_tags.sh`, no crashes): hold a project, Add tags, type holiday and kids, take kids off and
put it back, Done; the sheet then reads "Tags: holiday, kids", the Library shows the tag row (All 1, holiday 1,
kids 1) and filters by holiday, and Tags.json is written at the folder top through the real SAF folder with the
name, tags and id. The All count of 6 matches the project plus the five seeded supplies (palette, paper, pack,
two pack presets).
**Not proven:** anything on the Note 9; the look against the house style by the owner; the Supplies and presets
chip, its shelf row, the pack preset sheet and the pack size on screen (the script never reached the chip: it
sits past the end of the kind row's scroll and the swipe did not bring it into view); TextLab/VisLab saving a
pack preset opened from the Library (the rooms already list pack looks and save the person's own copy, not
re-checked here); the voiceover line on a project that has voiceovers (host tests only).

## 12-09 FILE-b: the storage roots outside the folder (inventory, no phone)
Branch `claude/fileb-roots-20261209`. Read from the code at `21fabf84b` (grep of `getFilesDir`, `getExternalFilesDir`,
`Environment.DIRECTORY_*`, "FadCam" paths and the named SharedPreferences). The 11-24 line "avatars, fonts and voiceovers
are done" stands (F6 `AvatarFolderCopy`/`FontFolderCopy`; `StudioMirror` copies a project's pictures, extracted audio
and voiceovers beside its `.joyproject`). Real work lost on uninstall is only the rows marked **work**.

| Root (under the app's own storage) | Holds | Work or cache | Wing | Fix / state |
|---|---|---|---|---|
| `files/faditor/projects/<id>/` | Studio project files | work | Studio | already mirrored by `StudioMirror` (4 s after each save) |
| `files/faditor_audio/`, `files/images/` | voiceovers, extracted audio, solid colours, imported pictures | work | Studio | already copied beside the project by `StudioMirror`; no unattached voiceover is left (12-25, read from the code): a take goes on its project the moment it stops, and one cut off by a kill comes back when that project opens (`VoiceTake.leftBehind`, `run-voicetake.sh` 22/0) |
| `files/avatar_library/`, `files/fonts/` | the person's characters, imported fonts | work | Studio / Avatar | already in `Supplies/` (F6) |
| `files/textlab/` (looks), `Supplies/Looks` | TextLab looks | work | TextLab | already in the folder (`TlLookFiles`); `draft.json` here is only the unsaved room, transient |
| VisLab looks/parts (`LookFiles`), Joybot recipes (`RecipeStore`) | VisLab looks, recipes | work | VisLab / Joybot | already in the folder, with an app-own fallback and `bringHome` for VisLab |
| `getExternalFilesDir/TextLab exports` | a finished TextLab export made while the folder was out of reach | **work** | TextLab | **MOVED, root 1** (`StrandedCopy`, copy forward) |
| `SharedPreferences "caption_styles"` | the caption styles the person saved in Studio (`custom_*`) | **work** | Studio | **MOVED, root 2** (`CaptionStyleFolderCopy`, `Supplies/Looks/<name>.caption.json`) |
| `getExternalFilesDir/FadCam/**` (Camera, Screen, Faditor exports, Dual, Stream...) | recordings and Studio exports made before a folder was chosen, or while it was unreachable | **work** (large) | Library / Recorder | **not auto-moved:** needs the person's consent (`copyMediaAllowed`; files of GB size). Space and the Library already offer Bring in, default Move. A "bring forward at next start" prompt is owed (owner call) |
| `getExternalFilesDir/joybrush/` (`current.joybrush`, library, working copies) | JoyBrush drawings | work (the folder holds the finished `.joybrush`; the working copy is app-private on purpose) | JoyBrush | **12-17 done:** the working copy stays app-private (fast, written every save); its folder copy, written at most once a minute while painting, is caught up at the next sync whenever it is behind (`folderCopyOf`, `DrawingListRepairTest`) |
| `files/avatar_room/`, `files/avatar_scene_drops/` | the room's generated stage art and scene drops | scene drops may be work | Avatar | **owed, Avatar room is mid-edit:** not touched; whoever owns it should decide whether a drop is rebuildable |
| `SharedPreferences "faditor_export"`, `"faditor_ui"`, `"faditor_prefs"`, `"joy_bridge"`, ShortcutsPreferences (`files/shortcut_icons`) | export defaults, UI memory, bridge pairing, shortcut icons | settings | Studio / app | the owner's "presets and settings into the folder" later list; not a safe single move |
| `files/library_tags.json` (`LibraryTagStore`) | the AI tag index for the Library | cache (costs AI credits to rebuild) | Library | leave; the person's own tags are in `Tags.json` in the folder (W1-P082) |
| `files/hero/`, `files/joybot/job.json`, `files/joybot-reports/`, `files/exitlogs/`, `faditor_export_errors/`, `slide_frames/`, `Download/` log copies | hero pointers, Joybot job state, reports, diagnostics, slide frames | disposable | various | leave |
| `files/whisper/`, `files/vosk/`, `files/faditor/{chunks,pretrim,remuxed}`, `files/<DurableCache dirs>`, `files/packs/` | speech models (download), export chunks, caches, pack copies (the folder holds the packs) | cache | Studio | leave (Space already clears the rebuildable ones) |
| `getCacheDir()/faditor_export` | an export in flight | cache | Studio | leave (a failed copy is moved to the app's exports by `keepOutOfCache`; those then sit under `FadCam/Faditor`, row above) |
| Trash metadata (`TrashManager`, `files/trash*.json`) | the old FadCam trash list | disposable | Library | leave; the one Trash is the folder's |

**Moved this session (each one commit, copy forward only, the old copy is never deleted):**
1. **TextLab exports** (`StrandedCopy`, hooked into `SuppliesFolderCopy.sync`): each finished file under `TextLab exports`
   that the folder does not already hold (by contents, anywhere in it) is added to the folder's exports under its own name.
   Test `bash tools/jvm-harness/run-stranded.sh`, 13 checks: copies two finished files and skips a `.part` and an empty one,
   never again on a second run or a fresh open, finds a copy the person moved inside the folder, a different file with a taken
   name gets a free name, the app's files stay. It does not compile without the class, which is how it "fails before".
2. **Saved caption styles** (`CaptionStyleFolderCopy`, `CaptionStyleStore.put/delete` and `sync`): each named style gets
   a readable `Supplies/Looks/<name>.caption.json` holding its own id; a change writes through; a sync never overwrites a
   file (a hand edit survives); after a reinstall the folder's styles not in the app come back; a delete moves the file to the
   one Trash so it is not brought back. Test `bash tools/jvm-harness/run-captionstylecopy.sh`, 20 checks.
   `sync` runs after choosing the folder and when the Library opens (the same hook as characters and fonts).

**Not proven:** anything on a phone or emulator (the effects are in the folder after the Library opens; a TextLab export
made with the folder away, then the folder back, was not driven), a caption style saved on a phone and seen as a file (slider
edits write only the per-clip `customdraft_` copy, which is not mirrored, so the folder write happens on Save only), and the Android glue (`syncCaptionStyles`, the store hooks) beyond the
cloud compile.

## 12-22 FILE-b: Avatar scene drops and the settings files (front door + files)
- [x] **Scene drops are work.** Send to Studio from a scene keeps the scene text in `files/avatar_scene_drops/<hash>.scene.json`
  and the project's characters point at it (`scenefile:<path>#<cast id>`, `CharacterLoader.sceneRef`). `StudioMirror` copies
  only refs that look like files (`file://`, `/...`, `project://`, `content://`), so this one stayed app-private and an
  uninstall lost the cast. `SceneDropCopy` (landed 118ad9ddc) keeps each drop in `.joycreator/scene-drops/` (hash-named, so a
  name match is the same text), on `StudioScene.stash` and at each `SuppliesFolderCopy.sync`; `CharacterLoader` restores it at
  the path the project names when the app's copy is gone, so no project needs rewriting. Test `bash tools/jvm-harness/run-scenedrops.sh`
  16/16; it does not compile without the class and fails with `restore` or the catch-up broken.
- [x] **Settings files stay in the app (decided):** `faditor_export` holds the last-export record and the pending loudness
  pick; `faditor_ui` / `faditor_prefs` only toast counters; `shortcuts_prefs` + `files/shortcut_icons` matter only while the
  launcher shortcuts exist, which an uninstall removes; `joy_bridge` holds the computer pairing code, a secret that must not
  sit in a shared folder. None is work.
- [ ] Owner call: bring old FadCam recordings forward (GB-size, needs consent; Space and the Library already offer Bring in).
- [ ] Device look: a scene sent to Studio, the app's drop deleted, the project reopened with its cast (and the 12-09 roots).

## Edge hunt, 2026-12-22

Closed (fail-first; **E** = shown in the app on the emulator, `edges_worksafe`, old build fails and new build passes; **H** = host
test; **C** = read in the code only):

- **E** Share "Move into my folder" of a video that was already in the folder deleted the only copy (`MoveRule`).
- **E** The folder renamed and picked again, or another folder chosen: projects kept pointing into the old one (`StudioMirror.followFolder`).
- **E** A document's words typed while the folder was away, or during a save, were lost on Back (kept in the app, saved at the next open).
- **E** Undo after leaving the Library closed the app.
- **E** A rename that changed only capitals failed and left "Name (1)".
- **H** Restore skipped changed files, and restored copies were never listed (BAK-1).
- **H** A drawing wrote over another drawing of the same name after a change of folder.
- **C** Deleting a project trusted a folder copy that was gone.
- **C** Undo of a trashed in-app recording put it in Downloads, and one a project used could be trashed without a word.
- **C** The player stayed dead after an error, and after the video being watched was renamed.
- **C** The Move list and Earlier versions arriving after their screen closed; a double tap opening two screens.

EDGE-b closed (BAK-1). EDGE-c closed on the Note 9 (queue 1332). Left: EDGE-a (built, to be seen on a phone).

Looks, same day (emulator `edges_looks` 51109065099, pictures looked at): on Android 10 the Library's and Settings' bottom bars
floated a navigation bar too high with the list showing under them (`KeyboardLift`); the Backup sheet's Close could not be
reached on a small screen; "Choose several" was pushed off a small Library (`TitleFit`); the lobby's new-work labels lost
their ends at large text; the free-space line shrank to a sliver; a long name in Space ran into its size; the player's
message covered the file name; the intro's words ran under its arrows and lost the top of the app's name on a small screen.
Seen in code only: the player's message, and Joybot stepping off the intro's name (added after that run).

A full phone, first run and the SD card, same day (emulator 51125625231 failing, 51141630343 passing):
- Words typed in a note on a full phone went with the screen: neither the folder nor the app's own copy had room. A little room
  is now set aside for them (`DocDrafts`, `run-docdrafts.sh` 12/12); if even that is too small, Back asks first (not seen running).
- Studio closed the app on a full phone: the web view for animated slides was made with the screen. It is made for the first slide.
- The app closed when a page change arrived just after it went to the background; it now waits for the return.
- A write refused for lack of room left its half-written `.joytmp` in the folder; it is removed.
- Backup and restore said "write failed"; they now say there is no room left (added after the passing run).
- SD card out with a note open, and back in: nothing lost, no crash (5/5).

EDGE-a closed on the emulator (`edges_export` 51157111274): refused during the export with the reason, works afterwards. Nothing of the edge hunt is left in POINTS.

## A real person's mess in the Library, 2026-12-23

Walks `libmess_{many,behind,full,denied,card}` (`tools/cloud/emulator/libmess.py`): 1,996 files, 4-hour films, half-copied and
empty files, Arabic and emoji names, one name twice, files deleted by another app while the Library is open, a phone with no
room, the folder's access taken away, the SD card pulled. Old app: 51323398849, 51323399649, 51329403107. Fixed app: 51341530922 (many 35/35), 51345945190 (behind 17/17, card 12/12), 51350457902 (denied 9/9), 51354530724 (full 9/9).

Speed was fine and is unchanged: first cards 0.7 s after the tap, all 1,996 in about 2 s.

Fixed, each with a check that failed first:
- Half-copied projects, drawings and characters were left out of the Library without a word. They show as "Can't be read", say why
  when tapped, and can be shared or moved to Trash. A second copy of a project or drawing shows as "Another copy".
- A half-copied look or character opened its room on another one with no message. It says so and stays shut.
- A file another app had deleted kept its card after open, rename, move, Trash and share. It says so and the card goes.
- A folder deleted while the Library was reading made the whole Joy Creator folder "can't be reached" (2 times in 6). It is skipped.
- Folder access gone or the card out: the Library said "Nothing here yet" and the lobby "0 items". Both say the folder can't be
  reached and nothing in it has been deleted; the Library has a button to the folder's settings.
- A full phone: a file had gone to Trash but was called a failure, and it could come back without its folder. A little room
  (128 KB, `.joycreator/room`) is set aside for the note of where it came from.
- The first thing ever trashed on a full phone was refused: the Trash folder could not be made then. It is made ahead now.
- A cut-short copy could replace the original when a move had to copy, or leave a half file behind.
- A broken sound was called a video.

Limits: emulator only. The room set aside is proven by host tests (`JoyFolderTests`); with a disk filled as root, past what apps
can fill, Trash still works but the place is lost if the app is closed before there is room (the file comes back at the top).

Seen and left: "Another copy" can't be opened as a project of its own; a half-copied photo opens with what it has and no word.

## 12-24 FILE-b closed: the moved roots seen on a device (front door + files)
- [x] Walk `fileb_roots` (cloud emulator 51562766010, 14 of 14). A finished TextLab export, a saved caption style and an Avatar scene are put where the
  app used to keep them. Opening the Library brings each into the folder (`<folder>/`, `Supplies/Looks/<name>.caption.json`, `.joycreator/scene-drops/`).
  The app is then wiped, as an uninstall does: each is still in the folder, once, and the caption style is back in the app.
- Still the owner's to say: whether old FadCam recordings made before a folder was chosen come forward by themselves at the next start.

## 12-24 FILE-c: what our tests left on the Note 9 (front door + files)
Read from the phone with nothing changed (`1454-filec-list4`). Every file and name is in the orchestrator notes, `note9-test-leftovers-20261224.md`.

| What | Size | What happens, and why |
|---|---|---|
| 494 project names that our own tests and scripts give (530 projects) | in the app | To the app's Trash, back for 30 days. 15 gone; the rest queued (`1990-filec-clean-a` to `-h`). Projects are matched by exact name, and 429 others are watched to stay |
| 141 other projects called TEST | in the app | Stay: no script of ours gives those names (126 names), or a check still queued uses them (3) |
| 273 "Bench brush" files | | Stay, by the orchestrator's word |
| Joy Creator (first test) | 103 MB | Left on purpose: a copy of the folder from 13 October with test names in it |
| Project Restore video test | 115 MB | Left on purpose: made by hand, and it holds photos |
| Camera 2026-10-13 23.51.mp4, twice | 33 MB | Left on purpose: a camera take, nothing says a script made it |
| 793 loose files at the top of the storage (z1.png is one) | 1.7 GB | Left on purpose: screenshots, screen dumps and short films, most surely ours, but no script names most of them |
| JoyCreatorPlayTest, Movies/sync | 108 MB | Left on purpose: test films by their names |
| Test clips in Download | 52 MB | Stay: Download is the owner's |

- [x] Listed. - [x] The queued passes ran (12-24, 23:36): all 494 names are in the app's Trash, 955 projects are now 465, and all 429 watched projects are still there. The passes moved more projects than names because some names were used several times. Passes f, g and h say FAIL only because nothing was left to move. - [x] The rest is left on purpose (orchestrator, 12-24): the phone is not short of room.

## After the restart, 2026-12-24 11:11 (front door + files)
- **Done and landed on joy-creator:** FIRST10-a, FILE-b, HYG3-a, HYG5-b, DR2-d; disk-care stores long logs compressed (live in `C:\Temp\phone-queue\disk-care.ps1`, today's old one beside it as `disk-care.before-20261224.ps1`).
- **Half done:** FILE-c. 15 of the 494 named test projects are in the app's Trash. No pass was running at the stop; each pass goes on from `assets-filec\done.txt`.
- **Next step:** the queue runs `1990-filec-clean-a` to `-h` on the Note 9 (`STOP-note9` is set and the runner is off; the orchestrator restarts it). When 494 are done, close the row (POINTS, this card). Start the disk check again: tell everyone under 40 GB.
- **Branch and commit:** worktree `happy-pike-f2b933`, `claude/happy-pike-edges`, nothing unlanded, no work in progress. No cloud run is going.
- **Just before the restart (11:10):** C: 62.9 GB free (64,365 MB); memory file 34.6 GB, 5.3 GB of it in use (it was 41.8 GB at 09:46).

## 12-24 LIB-HUNT: the Library under hard use (front door + files)
Seven cases walked on the cloud emulator (Android 10) with the old app (51655073651, 51646699259) and the new one. No change to the lobby's look.

| Case | The old app | Now | Walk, new app |
|---|---|---|---|
| 2,000 things to Trash | 551 still to go after ten minutes | 69 s; Undo 61 s, every name back | `libhunt_bulk` 6/6 (51675351217) |
| Ten files shared in, one gone from its app | three came in, nothing said about the rest | nine come in, the tenth is named with the reason | `libhunt_ten` 7/7 (51659301403) |
| A long share, stopped or touched beside the card | the card closed and the files went on unseen | the card stays, "Stop here" stops it, "21 of 200 saved" | `libhunt_stop` 8/8 (51666635746) |
| Put back, the folder is gone | not proven on screen (leftovers in the Trash muddled that walk); the old folder code fails the host tests for it | the folder is made again; at the top, and said, if it can't be | `libhunt_back` 10/10 (51666635746) |
| Two things with one name | the new name was not said; Undo changed a double space | the name it got is said; Undo gives the old name exactly | `libhunt_names` 6/6 (51659301403) |
| Folder gone or access withdrawn | already right (LIB-MESS) | the same | `libmess_behind` 17/17 (51659301403), `libmess_denied` 9/9, `libmess_card` 12/12 (51659327906) |
| A full phone | already right (LIB-MESS) | the same | `libmess_full` 9/9 (51659301403) |

- [x] Also fixed: a file named only with signs keeps its kind ("Untitled.mp4", was "mp4"); Restore blames the folder only for the folder's own things.
- [x] Older walks on the new app: `trash_gone`, `share_in_files`, `sharein_too_much`, `folder_trash` (51666635746), and the rename and Undo parts of `lib_keep_rename`.
- [x] LIB-HUNT-a: the walk was at fault, it slid too few times. `lib_keep_rename` is 11 of 11 (51690010282) and saves the frame under the right name. No app change.
- Not seen on a real phone.

## 12-24 LIB-KILL: the app closed in the middle (front door + files)
150 saved looks use one picture; the app is killed the moment the picture's name or place changes. Old app: 51691576189, 51698435101.

| Case | The old app | Now | Walk, new app |
|---|---|---|---|
| Rename | 150 of 150 looks still ask for the old name at the next start | all 150 find it | `libkill_rename` 8/8 (51707744192) |
| Move | the same | all 150 find it | `libkill_move` 8/8 (51698431386) |
| Share of 30 files | the next start says nothing | "6 of 30" is said once, no half file, sharing again gives all 30 once | `libkill_share` 8/8 (51698431386) |

- How: the rename is written down before it starts (`HalfRename`, in the folder) and finished at the next start; a share writes down where it puts files (`HalfDone`), and only its own older half copies are cleared.
- Seen once and not explained: a first run (51694852438) counted 31 files instead of 30 after a second share. It did not come back; the walk prints the names if it does.

## 12-24 LIB-SMALL: tiny screen, sideways, biggest text (front door + files)
Walks: `libsmall_tiny` 31/31, `libsmall_tinyside` 31/31, `libsmall_side` 31/31 (51719398652; the tiny sideways one 51727175243, same app, after the walk was one swipe short). 1080x1920 at text 2.0, the same on its side, and a normal phone on its side.
- [x] Could not be reached or was cut before, fixed: Restore in the Trash, "Start a project" and "Done" on a share, the Library's search, the Trash's last row behind its own bar, and the lobby's Library on a tiny phone on its side (the whole lobby scrolls there now, `LobbyTight`).
- [x] Scrolling up or down on the lobby's picture counted as a tap and opened "Start new project". Look unchanged.
- [x] The first page broke the name as "Joy C / reator"; each word stays whole now.
- [x] Rename: the name box sat behind the keyboard in the pictures of three old-app runs (51691576189, 51691579675, 51694852438). `KitSheet` now opens the sheet only once it is laid out at its new height. **No test shows the fault on demand:** `libkill_field` passes on the old app too (51703623969, 51707216716), and on the new one 2/2 (51707744192). If the owner sees a hidden name box, it is this.
- The first run was rebuilt by another session the same day (`cc/joycreator/intro`); it keeps clear of the phone's own buttons by itself.
- Not seen on a real phone.

## 12-25 Files shared in and out by apps that behave badly (front door + files)
The steps for one shared file moved from `ShareInActivity` to `ShareInCopy` (studiokit, plain Java). Six new cases in `tools/joyfolder-tests` failed on the old steps and pass now (56/0).

| The other app sends | What the person sees | What is kept |
|---|---|---|
| Several at once, some bad | "5 of 9 saved in ..."; each bad file by name with its own reason (before: all of them got the first one's reason) | every good one |
| No name | "From <app> <date>.mp4" (before: a number out of the link, "msf 1000") | the file |
| No type, the wrong type, or just "a file" | known by its first bytes: named .mp4, .jpg, .png and so on. Before, a film with no ending sent as "a file" was turned away, and one called a picture could not be opened | the file |
| Nothing Joy Creator knows, no type | saved, and it says it can't tell what it is; not offered to a project | the file |
| 0 bytes | "it is empty: the app it came from sent a file with nothing in it" (before: "Saved") | nothing |
| Fewer bytes than it said | "only part of it came through. Share it again" | nothing half |
| The same file twice, with no size given | the second one says it is already in the folder (before: two copies). Compared byte for byte | one |
| 3 GB, size given | Copy, Move or Leave; "there isn't room" before anything is copied. One that is in the folder already is no longer refused for want of room | whole or nothing |
| Very large, no size given | "Big film.mp4: 48 MB so far" (before: a bare "Saving...") | whole or nothing |
| Permission taken back before or during the copy | "the app it came from didn't let Joy Creator read it" or "stopped part way", never the system's words | the files before and after it |

Limit: an app that gives no size and simply stops sending, with no error, can't be told from one that finished; what came is kept.

Shared out: an empty file is not offered to other apps and it says why; a file with no ending goes out under the type its provider knows; Joybot's share now
runs the Library's own steps (it could not hand over an old recording kept by its path, and offered files that had gone); the watch screen's Share named a
provider that does not exist, so it did nothing. The Library's selection bar has no Share for several files at once: that is a new button, so the owner's to choose.

Emulator walk: `share_awkward` (debug-only `AwkwardFilesProvider` is the badly behaved app).

## 12-25 A very full folder (front door + files)
| Case | What was found | Now |
|---|---|---|
| 2,000 and 5,000 things: changing the order | the list compared cards 7 million (2,000) or 46 million times (5,000) on the screen's own thread: 0.8 s and 3.2 s on a PC, longer on a phone, screen frozen | `RowsDiff`: the same answer in about 5 ms (`RowsDiffTest`, 4,000 random lists against the slow certain way) |
| 5,000 things: typing, name order, tags | 36 ms a letter on a PC | 2 to 5 ms (`LibraryFullTest`, landed 83abcea4ec) |
| Very long names, emoji, right-to-left | already right (LIB-MESS, LIB-HUNT); 150 letters are kept, the card cuts them | the same |
| Two things with one name | both show, each opens itself (cards go by path, not name); Joybot asks which one | the same |
| A file that vanishes while the list is open | already right: opening, sharing, renaming, moving or trashing it says it has gone and its card leaves | the same |

FILE-b and LIB-HUNT-a were closed on 12-24 and stay at 0: Joybot's row does not jump back, the walk had slid too few times.

## 12-25 A film's length on its card (LIB-LEN, front door + files)
Seen by the Surface (emulator 51788837623): a film still being filmed was measured 8.9 s after its last write. The 30 quiet seconds
were counted from the date in the list, and the list is not renewed while filming.
- The film's own size and date decide now, looked at before and after measuring (`VideoLengthRule.measure`).
- A length is kept with the size and date it was measured of. One of an earlier state is not shown and is measured again. Before, it
  could stay for good: when the film ended while it was being measured, or lay in a picked folder nobody looked through again.
- Lengths saved until now carry no such note: they stay on their cards and each film is measured once more, after those with none.
**Proof:** `LibraryTests` (failed first with the old rule: 12,000 ms for a film still growing), `FilmIndexTest`.
**Limits:** a wrong length was never seen on a card. The emulator cannot run FFprobe, so a real take is for the Note 9.
