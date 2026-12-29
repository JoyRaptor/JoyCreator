# FILES-1: the engine behind the file explorer, phone and PC

**Milestone:** Joy Portal (not merged into `joy-creator`)  ·  **State:** 🔨 plan agreed with the Portal lead, nothing built  ·  **Owner:** file explorer engine session, branch `claude/file-explorer-engine-fe597c` (cut from `joy-portal` at `a8203491b2`)  ·  **Checked:** 2026-12-29 against `a8203491b2`

The look, layout, icons and pages belong to the Portal designer. This card is only what is behind them.

## Why it matters (for the user)
One explorer that looks like Joy Creator through and through, on the phone and on the PC: every file shows what it
is, as many kinds as possible show a real preview (moving sprites, title animations, avatars, fonts as ABC in the
font), and copying, moving and deleting are safe: nothing is lost when something is interrupted, and a delete can
be taken back.

**The gripe that started it (owner, 12-27):** picking a video to import goes through Android's own file picker,
"the worst possible", which does not even show the videos. He asked for our own premium file browser as the
default, which the Library and Portal gain from too. So the first real use is fixed: **choosing a film, or any
media, to bring into Studio and the other rooms through our own browser, with real previews of films.** Android's
picker stays one tap away.

## Done when
- [ ] Every call below answers the same way on phone and PC, with automatic tests on made-up files.
- [ ] Tests cover: a folder of 100,000 files, odd names (all scripts, emoji, very long, trailing dots and spaces,
      names Windows forbids), locked files, a full disk, and a copy and a move cut at every step with nothing lost
      and nothing doubled.
- [ ] Opening or previewing a file never changes it (a test compares size, time and fingerprint before and after).
- [ ] The designer's pages run on the calls.
- [ ] The Play build's limits are stated to the owner and work as stated.
- [ ] STATE.md row, and this card says honestly what is proven where.

## What exists today (inventory, 12-29) and what is reused

| Need | Already there | Use |
|---|---|---|
| Kind of a file | `portal/ui/colour.js` `kindOf` (17 shapes, by ending); phone `FileKind`, `LibraryClassifier` | One table. The engine owns it and the page reads the kind from each entry; `kindOf` stays for names without an entry. New kinds only as the designer names them (3D to print / 3D for games / ZBrush) |
| Looking into ANOTHER device | `browse`, `just_now`, `fetch`; `win-host/src/browse.rs` | Untouched. Read only stays read only. The path-safety checks there are the model for mine |
| Folders kept the same | `folder_*` (lead, not committed until the sync engine is frozen) | Untouched. Same entry shape and paging, see below |
| Small pictures on the PC | `win-host` `Browser::preview` (Windows' own thumbnail) and `image.rs` | Called, not copied |
| The phone's Joy folder | `JoyFolder` / `JoyFs` (`SafJoyFs`, `FileJoyFs`): list, safe write, rename, move, one Trash with put back, repair of half-done writes | All writing inside the Joy folder on the phone goes through this. No second copy |
| Links that follow a rename | `FileRenamed.follow`, `RenameLinks`, `HalfDone` | Called after every rename or move inside the Joy folder |
| Undo of a delete | `LibraryActions.trashAll` + `TrashUndo`; "Recently deleted" screen through `JoyTrashBridge` | The one Trash. The explorer adds no second one |
| Previews on the phone | `LibraryThumbs.bind` and what it draws on: Glide (pictures, video frames), `SheetDrawable` (sprite grids), `TextLabPreviews`, `LookStripPictures`, `SceneThumbs`, `FontLibrary.typefaceForFile`, `SupplySwatch`, `DocText.preview`, waveforms | Reused through one small door that gives a picture for a path. `LibraryPreviewPlan.cacheKey` / `evict` for the cache |
| Opening in the right room | `LibraryOpen.open` (takes a Library item, not a path) | Extended with a way in by path; fonts and plugins have no room yet and say so |
| Copied files to Omniclip, send to a device | `copied {files, private}`, `send_files {to, paths}` | Called |

Gaps found: no watcher on the Joy folder; no PDF preview; no picture for a drawing that lives only in the folder
or for `.character.json`; several preview caches have no cap; `folder_files` is named in my brief but exists nowhere.

## How it is built (agreed with the Portal lead, 12-29)
- **One engine, in Rust:** a new crate `portal/crates/explore`. Everything that decides (order, search, kinds,
  the steps of a copy or move, clashes, what an Undo does, what the cache drops) is in it once and runs on both
  sides. The disk sits behind a small trait, so tests can make it full, slow, locked or cut at any step.
- **PC:** the trait is Windows' own files. The thin Windows part: drives and shares, the Recycle Bin, watching,
  thumbnails through `win-host`.
- **Phone:** the same crate in the same library. Java does only what Android alone can do: previews of our own
  kinds and of videos, opening a room, telling the media library, the memory card, and being the disk for places
  that are reached through Android's picker (the Joy folder always is). Inside the Joy folder every write is
  handed to the existing `JoyFolder`, so there is still one Trash and links still follow a rename.
- **Hooks:** one entry `explore::command(cmd, args) -> Option<Result<Value, String>>` and one callback for events.
  The lead adds the one dispatch line in `engine/src/commands.rs` and in the phone room's bridge when a piece
  comes in. The explorer must open without starting Portal's networking, so the phone needs its own native entry
  in the same library (asked of the lead).
- I edit: `portal/crates/explore/**`, `app/src/main/java/cc/joycreator/files/**`, its tests, this card. One line
  each in the root `Cargo.toml` and `LICENCES.md` for a new library. Nothing in `contract`, `link`, `pretend`,
  `engine`, `win-host`, `syncthing`, `net`, `portal/ui`, `portal/windows`, or the lead's `Portal*.java`.
- No new message on the wire: `CONTRACT.md` is unchanged.

## The calls (same names and shapes on phone and PC)
Through the bridge the pages already use: `portal.cmd(name, args)` and `portal.on(name, data)`. Times ending in
`_ms` are milliseconds since 1970. A slow call answers `{ask}` at once and finishes with the event
`files_answer {ask, ok, data|error}`, as the folder pages do.

An **entry** is `{name, folder, size, time_ms, kind, from, state?}`: the first four as in `folder_*`; `kind` is the
icon's shape; `from` is where it is from, for the colour (a room of ours, another program, a device); `state` comes
later from sync (the same / waiting / two versions).

| Call | Args | Data |
|---|---|---|
| `files_places` | | `[{id, name, kind: "joy|device|drive|card|share|kept|picked", path, free, total, can_write}]` |
| `files_place_add` / `files_place_forget` | `{}` (the system's picker opens) / `{id}` | the place / `{}` |
| `files_list` | `{place, path, sort: "name|time|size|kind", up, only: [kinds], hidden, after, count ≤ 500}` | `{entries, more, total?}`. Folders first, then by name without regard to capitals, as `folder_*`. `after` is the last entry of the page before |
| `files_about` | `{place, paths[]}` | per path `{entry, where, made_ms, picture: {w,h}?, length_ms?, inside: {files, folders, bytes}?}`; a folder's size is slow and comes through `files_answer` |
| `files_search` | `{place, path, text, only, deep}` | `{ask}`; then events `files_found {ask, entries}` and at the end `files_answer` |
| `files_picture` | `{place, path, side: 16..2048}` | `{jpeg}` in base64, or `{frames: [jpeg], fps}` for what moves, or `{none: true}` |
| `files_text` | `{place, path}` | `{text, cut}`: the first part of a text, read only |
| `files_font` | `{place, path}` | `{path}` to a read-only copy the page may load to draw "ABC" itself (or a picture, as the designer chooses) |
| `files_new_folder` | `{place, path, name}` | `{entry, undo}` |
| `files_rename` | `{place, path, name}` | `{entry, undo}` |
| `files_copy` / `files_move` | `{from: [{place, path}], to: {place, path}}` | `{job}` |
| `files_bin` | `{place, paths[]}` | `{undo}`: into Recently deleted (phone) or the Recycle Bin (PC). Never a delete that cannot be taken back unless the page says `for_good` after its own warning |
| `files_undo` | `{undo}` | `{}`: one press, one step, also for a whole batch |
| `files_job_answer` | `{job, clash, do: "both|replace|skip", all}` | `{}` |
| `files_cancel` | `{job}` or `{ask}` | `{}`: what is already copied whole stays, half files go |
| `files_jobs` | | the jobs running or waiting, also after a restart |
| `files_open` | `{place, path, with?}` | `{opened: "room name"|"other program"}` or `{none: true}` |
| `files_show` | `{place, path}` | PC: shows it in Windows Explorer |
| `files_pick` | `{only: [kinds], many, start?: {place, path}, title}` | `{picked: [{place, path, entry}]}` or `{picked: []}` when closed. The page shows the explorer as a chooser; nothing is copied or changed |
| `files_watch` | `{place, path}` / `{}` to stop | `{}`: only the folder on the screen is watched |

| Event | Data |
|---|---|
| `files_changed` | `{place, path}`: read that folder again. Many changes at once are one event |
| `files_places` | the list of places changed (a drive or card came or went) |
| `files_job` | `{job, what: "copy|move|bin", name, done, total, files_done, files, state: "waiting|moving|asking|done|failed|stopped", clash?: {name, here: entry, coming: entry}, error?}` |
| `files_found`, `files_answer` | as above |

**What the rooms call on the phone:** `cc.joycreator.files.FilePick.intent(context, kinds, many)`, started for a
result. It answers exactly like Android's picker does today (the chosen files as `content:` addresses the room may
read, in the result's data and clip data), so a room changes one line: which intent it starts. `FilePick.system(...)`
gives Android's own picker for the "other picker" button and for a build where ours cannot open.

Rules for every call: a path never leads out of its place (`..`, links, junctions, short names, a folder swapped
while reading); a folder named `.joy-portal` or `.joycreator` is never shown or touched; reading never writes,
not even a time stamp or a thumbnail file beside the original; an existing file is never overwritten unless the
person chose Replace, and then the old one goes to the bin first.

## Order of building, and how each piece is proven
Each piece is pushed on its own with its tests and handed to the lead. Rust tests run with `cargo test -p
joyportal-explore`; phone logic with the plain Java test scripts (`tools/joyfolder-tests`, `tools/jvm-harness`);
on-device proof only under the phone lock, on folders the test made.

- [ ] **1. Places, list, kinds.** 100,000 files listed in pages without holding them all; order and paging equal
      to `folder_*`; odd names; path-safety tests copied from `browse.rs` and extended.
- [ ] **2. Choosing media to import (the owner's gripe).** `files_pick` and `FilePick` with pictures of films,
      pictures and sound first (the phone's existing video frame and waveform makers). Proven by a test room that
      starts it and reads what comes back, then Studio's "add media" as the first real caller, with Android's
      picker still reachable. The page for it is the designer's.
- [ ] **3. Search and filter.** Results arrive as found; cancel stops the walk; a deep search of a large tree does
      not block listing.
- [ ] **4. Copy, move, rename, new folder.** Temporary file then rename, size and fingerprint checked, the
      original of a move removed only after that. A diary on disk so a job cut by a crash, a pulled card or a
      restart is finished or cleanly taken back at the next start. Tests: cut at every step, full disk, locked
      file, clash answers, cancel, one Undo for a batch.
- [ ] **5. Bin and bring back.** PC: Recycle Bin, and Undo puts it back. Phone: the one Trash. Tests on made-up
      folders only.
- [ ] **6. Pictures for everything else, with a capped cache.** PC: Windows' thumbnail, then our own readers for kinds Windows does
      not know (sprite grids as frames, our JSON kinds, fonts). Phone: the Library's producers behind one door.
      One cache per device with a cap in bytes and files; a broken file does no harm.
- [ ] **7. Watching.** Only the folder on the screen; a burst is one event; a watcher that fails falls back to
      looking again when the page comes to the front.
- [ ] **8. Open in the right room.** Phone: by path into the Library's opener. PC: Windows' own "open", and
      "open with".
- [ ] **9. The rest of the phone door.** The crate in the phone library with its own entry; Java as the disk for picked
      places; the Play build's route (below).
- [ ] **10. Hooks.** `state` per entry from sync when it has landed; deletes and moves inside a kept folder go
      through the sync hub; "copy to Omniclip" and "send to a device" call what exists.

## For the owner to choose (not asked yet)
1. **The Play Store build cannot roam the whole phone.** Google removes the all-files permission there. Proposed:
   in that build the explorer shows the Joy folder fully, plus any folder or memory card the person picks once
   with Android's own picker; it remembers them as places. The build installed from the website keeps full reach.
   The other way is to ask Google for the permission as a file manager, which they grant rarely and may refuse.
2. **Deleting outside the Joy folder on the phone.** The folder spec allows only one Trash. Proposed: such files
   go to a hidden bin on the same storage and appear in the same Recently deleted screen, so there is still one
   place to bring things back from. Without that, a delete outside the Joy folder could not be taken back.
3. **Places view of the Library, or its own room:** the designer's question; the engine is the same either way.

## What is not proven
Everything. Nothing is built. The inventory above was read from the code and not run.

## Specs, handoffs and evidence
- `portal/SPEC.md` (bridge, working rules), `portal/PLAN.md` (how pieces are tested), `portal/CONTRACT.md`
  (Browsing, read only: unchanged by this job).
- `tasks/SPEC_20261013_FILE_MANAGEMENT.md` (one folder, one Trash, nothing breaks when things move),
  `tasks/jobs/FILE-1_folder_leftovers.md` (large copies, half-done work, the Trash on a full disk).
- Roadmap, BOARD and POINTS rows live on `joy-creator`; Portal has none there. The orchestrator is asked to add
  them when Portal is entered there.

## Files and traps
- Disk: C: is nearly full. Own build folder `C:/Temp/explore-target`, debug information off, one build at a time,
  removed when done. No phone builds under 40 GB free.
- Anything that deletes or moves is tried only in folders the test made, on the PC too.
- On the phone the engine command of the Portal room starts networking: the explorer must not go through it.
- The Joy folder on the phone is reached through Android's picker, never by a plain path: the Rust side must not
  assume paths there.
- `cc/joycreator/library/` is the online library for cards, not the Library room (`com/fadcam/ui/library`).
  Most of `LibraryActions` and `FolderReader` is package-private: opening by path needs a small public door there,
  agreed with whoever holds the Library.
- "Is this file used?" must read the folder's `.joyproject` copies as well as the app's projects (FILE-1).
