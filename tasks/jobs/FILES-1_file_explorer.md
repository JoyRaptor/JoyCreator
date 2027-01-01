# FILES-1: the engine behind the file explorer, phone and PC

**Milestone:** Joy Portal (not merged into `joy-creator`)  ·  **State:** 🔨 PC: engine and the designer's page run together since 12-30. Phone: the same engine answers in the phone's page since 12-31, without a screen yet and not proven on a real phone. The phone's chooser for films, overlays, pictures and sounds in Studio is in `joy-creator`  ·  **Owner:** file explorer engine session, branch `claude/files-rulings-1231` (cut from `claude/portal-folders`)  ·  **Checked:** 2026-12-31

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
Shapes follow the designer's needs file of 12-29 (`WANTS.md` beside the drawing, outside this repository; the
drawing is a first version the owner has not answered). Through the bridge the pages already use:
`portal.cmd(name, args)` and `portal.on(name, data)`. A slow call answers `{ask}` at once and finishes with the
event `files_answer {ask, ok, data|error}`, as the folder pages do.

**Colour is which device has it**, never which room made it. An **item** is
`{id, name, path, dir, size, at, kind, ratio?, length_ms?, away?, on: [device ids], state?}`: `at` in milliseconds since
1970; `kind` is one of the designer's ids; `ratio` is width by height (after turning) and `length_ms` a film's or
song's length, both only where the file's head gives them cheaply; `away: true` where the contents lie only in the cloud; `on` is this
device, plus the others only where the sync engine knows the file is the same there (never guessed by name);
`state` comes later from sync. `device` is left out or `"here"` for this device.

| Call | Args | Data |
|---|---|---|
| `files_home` | `{device}` | `{folders: [{id, name, path, count, newest: [3 items]}], recent: [items], more, as_of?, can: ["move", "copy", "bin", "rename", "new_folder"]}`. `can` says what works for that device; what is missing is not shown. The folders are the Joy folder, the folders kept the same and the ones he picked. `recent` is newest first out of all of them, without caches, thumbnails, hidden and system files |
| `files_folder_add` / `files_folder_forget` | `{}` (the system's picker opens) / `{id}` | the folder / `{}` |
| `files_list` | `{device, path, after, count ≤ 500, kinds?, text?}` | `{items, folders, folders_total, folders_more, total, more, after}`, newest first. More folders than 500: ask again with `folders_after` = the last one's name. **Without a path: the files of all folders of the device in one list**, which is what the film chooser shows. `after` is an opaque mark of the last item, not a number, because the folder changes while he scrolls |
| `files_search` | `{text, kinds, after}` | `{ask}`; events `files_found {ask, device, items}`, and for every device one last `{ask, device, end: "done|failed|cannot"}`; `files_search_stop {ask}` |
| `files_kinds` | | `{kind: count}` for the row of icons |
| `files_preview` | `{device, path, side: 16..2048, moving?}` | Kept already: `{form, file?, …}` at once (`file` is the picture's short name, `<32 letters>.<ending>`, never a path: the shell serves it from the store). Not kept: `{form: "none", wait: true}` now and the event `files_preview_ready {path, side, moving, form, file?, …}` when made. `{form: "none"}` alone: there is none; with `why`: it could not be made; with `away: true`: only in the cloud. `side` is rounded up to 64, 240, 320, 480, 720, 1600 or 2048. `files_preview_drop {path}` when it scrolled away |
| `files_new_folder` | `{path, name}` | `{item, undo}` |
| `files_rename` | `{path, name}` | `{item, undo}` |
| `files_put` | `{from: [{device, path}], to: {device, path}, copy, ask?}` | `{job}`, then with the finished job `{undo, done, kept_both: [names], failed: [{path, why}]}`. One call for moving and copying, from one or several folders; **one undo for the whole call**. `ask: true` changes nothing and says `{reaches: [device ids], files, bytes}`. Into itself, or to where it already is: `failed` with a reason, nothing changed |
| `files_folders` | `{device, path?}` | `{folders: [{path, name, inside, on}], levels: [{name, path}], hidden}`: only the folders right under one, for the tree. `inside`: it has folders of its own. `on`: the devices it is kept the same on. `levels`: the path cut into its tappable parts, so the page never cuts a path itself. Without `path`: the drives, or the phone's storage and card, by the name to show |
| `files_pins` / `files_pin` | `{device}` / `{device, path, on}` | the pinned folders, kept by the engine for each device |
| `files_recent_folders` | `{device}` | the folders he last opened or put something into, newest first |
| `files_send` | `{items, to: device}` | `{job}`: the lead's `send_files`, with the same job events |
| `files_bin_ask` | `{items}` | `{reaches: [device ids], files, bytes}`. Changes nothing |
| `files_bin` | `{items}` | `{undo, reaches}`: into Recently deleted (phone) or the Recycle Bin (PC). No delete for good in the first version |
| `files_undo` | `{undo}` | `{}`: one press, one step, also for a whole batch |
| `files_cancel` | `{job}` | `{}`: what is already copied whole stays, half files go |
| `files_jobs` | | the jobs running or waiting, also after a restart |
| `files_open` | `{device, path}` | `{ok}` or `{why}` |
| `files_opens_in` | `{path}` | `{room}` for the button's words, or `{}` |
| `files_show` | `{path}` | PC only: shows it in Windows Explorer |
| `files_watch` | `{path}` / `{}` to stop | `{}`: only the folder on the screen is watched |
| `files_pick` | `{kinds, many, start?, title}` | `{picked: [items]}` in the order he chose, empty when closed. What the asking room cannot open carries `can: false` and `why`, and is shown dimmed, never left out. The explorer as a chooser; nothing is copied or changed |

| Event | Data |
|---|---|
| `files_changed` | `{device, path}`: read that folder again. At most one a second for each folder |
| `files_job` | `{job, what: "copy|move|bin|send", from, to, name, done, total, state: "waiting|moving|done|failed|stopped", undo?, kept_both?, failed?, error?}` |
| `files_recent` | `{added: [items], gone: [ids]}`: when the first page's newest list corrects itself, only what changed, so nothing jumps under his finger |
| `files_found`, `files_answer`, `files_preview_ready` | as above |

**A name that is taken:** both are kept by itself (`Name (2)`), no question; the job says so at its end. No
"replace" and no "skip" in the first version, so nothing is ever overwritten.

**Forms of `files_preview`:** `picture` (jpeg or webp, `cut: true` with alpha) · `strip` (one webp with all frames:
`{cols, rows, n, w, h, ms}`; 12 frames, 24 for a turn, sprites at most 32) · `steps` (5 pictures) · `mask` (grey
with alpha, the page colours it) · `font` (the font's bytes cut down to the letters needed, and `letters`) ·
`sound` (64 loudness numbers, `ms`) · `words` (the first 600 letters) · `rows` (6 rows of 4 cells) · `colors` (up to
12) · `look` (before and after) · `notes` (MIDI) · `project` (picture or strip, and up to 4 lanes) · `none`.
Stills come first for everything; a strip is made only when asked with `moving: true`. A film's still is taken at
about 40% of its length (the first frame is often black), side 480 on the phone and 720 on the PC; its strip is
12 frames spread over the whole film, side 320, kept in the cache. Two previews at a time.
Never a loose file in his folders: the cache is the program's own, keyed by path, time and size, under a limit.

**Kinds:** one table for page and engine. It is `portal/ui/kinds.json` (45 kinds since `torrent`, the longest
ending wins, three endings looked into), kept by the designer with its own page test. The engine builds that very
file in and has no list of its own.

**What the rooms call on the phone:** `cc.joycreator.files.FilePick.intent(context, kinds, many)`, started for a
result. It answers exactly like Android's picker does today (the chosen files as `content:` addresses the room may
read, in the result's data and clip data), so a room changes one line: which intent it starts. `FilePick.system(...)`
gives Android's own picker for the "other picker" button and for a build where ours cannot open.

**The tree, the path and putting down (owner, through the designer, 12-29).** `files_folders`, pins and recent
folders first for this device; `files_put` first on one device. Between devices a move is: copy, check the
fingerprint, and only then into the trash at the source, never a delete; copying from another device to here
rides on the lead's `fetch`, the other directions need the lead. The trash step happens only on the device where
he is; a source on a far device stays there. Never before the far side has confirmed size and content, not
merely that the sending ended. Moving something out of a kept folder takes it from his other devices: the same
warning as for deleting. The tree begins at the drives on the PC. On the
phone it begins at the phone's storage only where the build may see it (the owner's Play Store choice below);
otherwise at the Joy folder and what he picked.

**Other devices.** This device's own files are this job. Another device's `files_home`, `files_list`,
`files_preview` and the search over all devices need that device to answer over the wire, where browsing today is
read only, 128 names a page, sorted by name, small pictures as JPEG only. Read-only looking can ride on those
messages at first (slower, stills only); newest-first lists, search and the other forms need new messages, which
are the lead's to add to the contract. Renaming, moving or deleting on another device is not in the first
version: the contract forbids it on purpose.

Agreed with the lead (12-29): the three new messages (home, newest first, search) come after sync has landed and
after my list and search pieces are in; the lead writes the contract part and the far side answers by calling
this crate. So list, home and search are each a pure function: allowed roots in, one page out, with an opaque
mark of at most 64 bytes to go on from. They are read only; the allowed folders are checked again at every page;
a search answers in pages with a limit on time and size and can be stopped; nothing outside the allowed folders
shows, not even as a count or a name. An older device that does not know the messages is shown by name, stills
only. Previews from afar: JPEG stills and a few frames as separate stills first; font bytes through the ordinary
read of a file.

**Kept folders.** The lead gives `kept(path) -> Option<{id, name, with: [device ids]}>`, true also deep inside a
kept folder and for a folder that contains one. Until sync has landed it is a callback that answers "unknown",
and unknown is never read as "no": `files_bin_ask` then says it cannot tell.

**A rename he typed himself** that meets a taken name also keeps both, and the answer carries the name it got so
the page can tell him.

**Dear or slow, told to the designer:** `recent` over all folders needs a saved index that is kept current (first
answer from the index with `as_of`, then corrected), not a walk each time; a film strip on the PC needs a film
decoder Windows' thumbnail does not give (still first, strip later); a turn of a 3D model needs a small renderer
of our own (mask or none first); cutting a font down needs a library, whole fonts under 2 MB meanwhile; whether
JoyBrush paintings keep steps is unchecked.

Rules for every call: a path never leads out of its place (`..`, links, junctions, short names, a folder swapped
while reading); a folder named `.joy-portal` or `.joycreator` is never shown or touched; reading never writes,
not even a time stamp or a thumbnail file beside the original; an existing file is never overwritten.

## Order of building, and how each piece is proven
Each piece is pushed on its own with its tests and handed to the lead. Rust tests run with `cargo test -p
joyportal-explore`; phone logic with the plain Java test scripts (`tools/joyfolder-tests`, `tools/jvm-harness`);
on-device proof only under the phone lock, on folders the test made.

- [x] **1. Home, list, kinds.** (PC and plain paths; see Where it stands) 100,000 files listed in pages without holding them all; order and paging equal
      to `folder_*`; odd names; path-safety tests copied from `browse.rs` and extended.
- [ ] **2. Choosing media to import (the owner's gripe).** `files_pick` and `FilePick` with pictures of films,
      pictures and sound first (the phone's existing video frame and waveform makers). Proven by a test room that
      starts it and reads what comes back, then Studio's "add media" as the first real caller, with Android's
      picker still reachable. The page for it is the designer's.
- [ ] **3. Search and filter.** Results arrive as found; cancel stops the walk; a deep search of a large tree does
      not block listing.
- [ ] **4. Put (copy and move in one call), rename, new folder; the tree, pins and recent folders.** Temporary file then rename, size and fingerprint checked, the
      original of a move removed only after that. A diary on disk so a job cut by a crash, a pulled card or a
      restart is finished or cleanly taken back at the next start. Tests: cut at every step, full disk, locked
      file, taken names kept both, cancel, one Undo for a batch.
- [x] **5. Bin and bring back.** (PC, 12-30; the phone not) PC: Recycle Bin, and Undo puts it back. Phone: the one Trash. Tests on made-up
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
3. **Where it lives:** the designer proposed to him that the Library grows into it on the phone and that it is
   the Files page on the PC. Not answered yet; the engine is the same either way.

## The owner's answers (12-31)
1. **Where it lives:** with the Library on the phone, not a room of its own. Portal cannot do without it, and any
   room that asks for a file should be able to use it.
2. **Joy Portal with folder sync may become a product of its own** as well as part of Joy Creator. So the explorer
   must stand without Joy Creator: flexible and secure.
3. **Google Play:** "shoot for the moon": Joy Creator itself asks Google for full access first. Only if they refuse,
   ask again for less. A Joy Portal app of its own is the backup. The build from the website has everything together.
   He was told Joy Creator will likely be refused, and wants to ask all the same.
4. **Deleting outside the Joy folder:** YES. "It's a file explorer. Of course it should be able to work." It deletes
   wherever it can see. Ours to build around it: into Recently deleted with one Undo, and one warning when the thing
   lies in a folder kept the same on his devices.

What Google's page says (support.google.com, answer 10467955, read 12-31), for whoever writes the request: file
managers, search on the device, backup, document management and phone transfer are named as permitted uses, only
where that is the app's main purpose and its store text says so. Named as NOT permitted: reaching media files, and
any screen where a person selects single files. So the request, also Joy Creator's, must rest on managing files; the
choosers must never be the reason given. A refusal does not count against the account and an app already out stays
out, but refusals repeated without a change can lead to a suspension, which does (answer 9899234, read 12-31): ask
once, well; appeal; then take the permission out before sending again. Changed or undeclared use can cost the app or the developer account. The present Play build
removes the permission (`app/src/play/AndroidManifest.xml`).

## Where it stands (12-29)
**Piece 1 is built for the PC side and for any place with a plain path: `portal/crates/explore`.** It only reads.
`files_home`, `files_list` (one folder, or all folders at once with no path) and `files_kinds` answer through
`Explore::command`; the kinds come from `portal/ui/kinds.json`. Not yet connected to the engine or to any page:
that one line is the lead's. In `joy-portal` since 163c43cd53; the lead wires it in with the index piece.

Proven by 44 automatic tests (`cargo test -p joyportal-explore`, clippy and fmt clean), on a made-up disk and on
real made-up folders on this PC:
- 100,000 files in one folder come once each, newest first, 500 a page, every mark under 64 bytes.
- A folder that changes between pages loses and doubles nothing that stayed.
- Names in many scripts, emoji, 250 letters, trailing dots and spaces, names Windows forbids: back letter for
  letter, also through the bridge's JSON.
- Hidden and system files, links, junctions (also one that leads in a circle), `.joy-portal`, `.joycreator`,
  dot-folders, `desktop.ini`, `Thumbs.db`: never shown, never counted, refused when asked for by name.
- A path never leads out (`..`, relative paths, a neighbour whose name begins the same); what is outside is
  refused in the same words whether it exists or not.
- Kinds and words filter; the three endings that need a look inside are looked into.
- The newest out of all places in pages; a place inside another counts once; a place that is not there is left
  out; a walk stops at 200,000 things and says so.
- Reading changes nothing: sizes, times and contents of 3,000 real files are the same after every call.
- After the lead's review: a folder inside another (a kept folder inside a picked one) is walked once and counts
  for both, never shown as empty; more than 500 folders in a folder come in pages with their number; a file
  that lies only in the cloud is never opened (that would fetch it), is told by its name alone and carries
  `away: true`. The cloud test is on the made-up disk only: no real cloud folder was tried. A folder he chose
  counts even when it lies inside a hidden or dot folder of another place, and what is hidden around it counts
  for nobody.

Known limits of piece 1: each page reads its folder again (not timed on its own yet; the 200 pages of the 100,000-file test take well under
a second each in the unoptimised test build), and the pure functions the far side will use still walk every place each time; this device's own answers
come from the saved index. A file being written can show a slightly old size or time, because Windows' folder listing lags.
A folder Windows marks hidden is left out of lists but could still be listed by someone who types its path.
`ratio`, `length_ms` and `state` are not given yet. Short names (`PROGRA~1`) were not tried, since this PC may
have them switched off.

**Piece 2, first part: the saved index** (`index.rs`). The newest-of-all list, the first page and the kind counts
answer from what was remembered, at once, with `as_of`; a walk behind the answer makes it anew and the event
`files_recent {added, gone, as_of}` tells only what changed (`{again: true}` when more than 500 things changed).
The index is one file of the program's own, where the host says (`Explore::remember(file)`), written beside
itself and put in place, never in his folders; `listen(tell)` takes the events, `behind(fresh_ms)` turns on
answering first and correcting after. Without those three an `Explore` answers from the disk as before.
Proven: it answers page for page exactly as the walk does, with every filter; 100,000 files page through their
films with no disk behind it; it is the same after writing and reading; a cut-off, foreign or other-format file
is not used; what changed between two walks is told as added and gone, and what did not change is not looked
into again; a restart answers from what was remembered and then corrects itself; places that changed drop it.
**Piece 2, second part: shape and length** (`shape.rs`). Items of pictures carry `ratio`, films `ratio` and
`length_ms`, songs `length_ms`, read from the file's own head: PNG, JPEG (turned as the camera's note says), GIF,
BMP, WebP; films and songs of the MP4 family (mp4, mov, m4v, 3gp, m4a), turned as the film says, with the list of
contents found at the front or at the end and never the film itself read. Remembered while a file stays as it is;
a cloud-only file is not opened. Proven on made-up bytes, also cut off at every length and with every byte spoiled
in turn: an answer or none, never a crash. Not read: HEIC, AVIF, TIFF, raw camera files, MKV, WebM, AVI, MP3,
WAV: those come without a shape and the page lays them out by its own guess. No real camera file was tried.
**Piece 2, third part: the store of previews** (`preview.rs`). `files_preview` and `files_preview_drop` work as in
the table. The pictures themselves are made by the host behind the small trait `Maker` (Windows on the PC, Android
on the phone): **no real maker exists yet**, so no page shows a real still or strip so far. What is made is kept
in a folder of the program's own (`Explore::previews(dir, cap, maker)`), named by the file's path, size and time,
never more than `cap` bytes: what was used longest ago goes first. A store named inside a folder of his is refused
and there are no previews then; the same check now guards the index file. Two are made at a time, the one asked
last first; what scrolled away before its turn is not made; what could not be made says why once and is not tried
again while the file stays as it is; a maker that breaks takes nothing with it; a cloud-only file is never handed
to a maker. Proven with a pretend maker, and on a real disk that 20 previews change not a file, byte or time
where the pictures lie.
A folder he takes away leaves nothing behind: `set_places` removes the saved index and every preview at once,
drops what waits, and what was in the making is not kept (asked by the Portal lead, tested).

**Piece 2, fourth part: choosing for a room.** Every list takes `opens: [kinds]` and `opener: "Studio"`: what
the asking room cannot open stays in the list with `can: false` and `why` ("Studio cannot open this"), for the
page to dim; folders are never dimmed; `kinds` still filters, the two are separate. `files_picked {paths}` checks
what he chose once more before the room gets it and answers `{picked: [items], gone: [paths]}` in his order,
nothing twice; what was removed meanwhile, lies outside, is a folder or a link comes back under `gone`.
The chooser as a screen (`files_pick` opening the explorer for a room, and the page itself) is the shell's and the
designer's; the engine's part of it is these two.
**Piece 2, fifth part: the phone's chooser, begun.** Only its plain rules exist
(`app/src/main/java/cc/joycreator/files/FilePickRules.java`, 33 checks, `bash tools/files-tests/run.sh`): the
explorer's kinds to Android's types, what is shown (asked kinds, nothing hidden or empty, once each, newest
first), taps in his order, the answer a room gets, lengths as a person reads them. **No screen, no `FilePick`
class and no room uses it yet: on the phone, adding a film still goes through Android's picker.**

What the map of the app showed (read 2026-12-29, nothing run), for whoever builds the rest:
- First caller to switch is Video Studio's "add video": two launch lines in `FaditorEditorActivity`,
  `showInternalAssetPicker(false)` (no folder pinned: straight to Android's picker) and the "Browse files"
  button of the pinned-folder grid. Both launch `videoPickerLauncher` with `openDocumentIntent("video/*")` and
  "allow several"; it is a `StartActivityForResult` launcher, so `FilePick.intent(...)` drops in unchanged.
- The answer must be `content://` addresses, in `getData()` as well as in the clip list (single-pick handlers
  read only `getData()`). Films over 10 MB (one) or 25 MB (several) are not copied: the address is stored in the
  project and must still be readable after a restart. Rooms on the `OpenDocument` contracts (SpriteLab, VisLab,
  Lobby, Portal) need moving to `StartActivityForResult` first. JoyBrush is its own module and may not see `:app`.
- To build on, not copy: `faditor/assetbrowser/AssetBrowserAdapter` (grid with numbered choosing in order),
  `VideoThumbnailCache` (stills, 50 MB / 500 files), `VideoSourceBottomSheet` (recordings with "Browse device"),
  the Library's `VideoLengths`. There is no "recent films of the device" query in the app yet; it would be new.
- The Play build declares only the right to read films (not pictures or sound) outside the Joy folder, so a
  chooser for pictures or sound there needs Android's picker or the owner's choice about reach (below).
- The Portal page host on the phone is a whole room, not a reusable host; the native engine is built only in
  cloud builds, so a chooser on the phone must work without it.

Not built yet of piece 2: the real makers (the lead brings the Windows still; a film's still at 40% and strips of
12 need a decoder). The phone's chooser screen is built and in `joy-creator` since 12-30 (STATE row
`studio.add-a-film`): Studio's Add, Video clip opens it; emulators Android 13 and 10, 22 of 22; no real phone yet.

**Piece 4, first part: put, rename, new folder, taking back, the tree** (`put.rs`, `hands.rs`, 12-30; PC and any
place with a plain path; not connected to a page). As built, where it differs from the table above:
- `files_put {from: [paths], ticket?, to, how?: "copy"|"move"|"link"}` answers `{job, how}` at once. Without
  `how` it does what Windows does with nothing held down: within a drive it moves, to another it copies. The page
  sends `how` for Ctrl, Shift and Alt. The job's last `files_job` carries `{state: "done"|"stopped"|"failed",
  count, kept_both: [names], failed: [{path, why}], undo}`; `done` and `total` in it are bytes.
- `files_undo {undo}` answers `{back, stayed: [names]}`, once. A moved thing goes back; a copy or shortcut we
  made goes into the system's bin; a new folder goes while it is empty. What he changed since, and what cannot go
  back because its old name is taken, stays and is named. Never removed for good.
- `files_new_folder`, `files_rename` answer `{item, undo, name, kept_both}`; one name rule for every system.
- `files_folders {path?, after?, count?}` answers a screenful (200, at most 500) with `total`, `more`, `after`.
  Without a path: his places (the drives are the host's to add).
- `files_cancel {job}`, `files_jobs`; `files_home` now says `can`.
- A page can name nothing outside his folders. For a drop from Windows the window gives the paths to
  `Explore::ticket(paths)` and the page gets a ticket, good for one `files_put` within two minutes.
- The host turns it on with `Explore::writes(own_folder, hands, shell)`. `Hands` is the real disk; `Shell` is the
  system's bin and shortcuts and is the lead's to bring (Windows' own file service, so that Explorer's Ctrl+Z can
  see it too). Without a shell there are no shortcuts, and taking a copy back leaves it rather than deleting it.
How it keeps its promises: a copy is written under a name of our own, read back and compared, then given its name
by first taking that name with an empty file, which only succeeds where nothing is; the original of a move goes
only after that, and only while it is as it was; every step is in a diary in the program's own folder, and the
next start tidies a cut job. Proof, 18 tests in `tests/putting.rs` on made-up files on the real disk: a disk full
or locked at every single step, and the power going at every single step (both within a drive and between
drives), lose nothing, overwrite nothing and leave nothing of ours behind; stopping leaves no half file; one
press takes a batch back; names; nothing outside his folders; the first 200 of 10,000 folders in 74 ms. Each of
six deliberate breaks of the code fails these tests. Crate: 62 tests, fmt and clippy clean, Windows only so far.
After the lead's reading (12-30): the original of a folder moved between drives is removed file by file, only
the very files that were copied, each looked at again right before and only while unchanged; folders only when
empty by then. A file saved into the original meanwhile, or saved again at the same length, stays there, and the
job says so (test). Between the last look at a file and its removal a moment remains that only the system's own
file service could close. A folder that has one of the program's own folders in it, at any depth, is kept the
same on his devices or holds such a folder: it is not moved or renamed until the folder service can tell a moved
folder from an unplugged one (test); what lies in it moves as ever. A folder never goes into itself under any
spelling: both paths are the real ones by then (test). What a copy between drives carries: the bytes, the time
of last change, and on Windows the mark that a file came from the internet (test). What it does not carry:
read-only and hidden, who may open it, the time it was made, and any other second stream. A move within a drive
is a renaming and keeps everything.

**Piece 5: into the bin and back** (12-30, on the lead's Windows bin; PC). `files_bin_ask {items}` changes
nothing and answers `{files, bytes, reaches: [this device], in_kept, others: "cannot tell"}`: whether it lies in
a folder kept the same on his devices is known, which devices it would leave is the folder service's to say
later. `files_bin {items}` answers at once `{count, failed: [{path, why}], by_hand, in_kept, undo?}`. `undo` is
only there when the bin gave a token for at least one thing, so taking back is never offered where it cannot be
done; `by_hand` counts what only he can bring back from the bin. `files_undo` takes each thing out by its token,
to where it lay, never over something that is there now; what cannot come back stays in the bin and is named.
One thing among several that is not his: nothing at all is done. A kept folder, or one that holds one, is
refused as for moving; what lies in one may go. Nothing is removed for good anywhere. Proof: 5 tests in
`tests/binning.rs` with a made-up bin (a folder), each of three deliberate breaks fails them; crate 67 tests.
The real Recycle Bin is the lead's `win_host::files` (its own tests). Not built: delete for good (on purpose),
the bin on the phone, a job with progress for a very large folder (the call answers when the bin is done). A link or
junction asked for by its own path is refused for bin, move, copy, rename and a drop from outside (lead's
reading, 12-30): resolving follows it, and the folder it points at would have been changed instead (test with a
real junction; it fails on the code before). Crate 68 tests.

**Piece 6: open, and drag out** (12-30, engine part; the Windows side is the lead's). `files_open {path}` asks
the shell to open one file of his as a double click would; "open" is in `can` only where the shell says it
opens. Never a folder, never a link, and never something that runs: the engine's own list of endings
(`put::runs`, dots and spaces at the end do not hide one) and the shell's `runs(path)` (Windows' own answer)
are both asked, either is enough to refuse, with one plain sentence. `files_drag {items}` changes nothing and
answers `{paths, effect: "copy"}`: every path inside his folders, real, not a link, not a whole place, not a
folder that is kept or holds a kept one (its inner workings would be copied along); one that may not go and
nothing is handed over. The window must offer copy only and ignore whatever effect the other program answers.
Shell trait gained `opens()`, `open(path)`, `runs(path)`, all with refusing defaults. Proof: 5 tests in
`tests/opening.rs` with a shell that only writes down what it was asked (no window, no pointer); four
deliberate breaks each fail them; crate 73 tests. Not proven: anything with real Windows.
Not built of piece 4: pins and recent folders; jobs wait for nothing (each runs at once); a job cut by a restart
is tidied, not finished; between devices; the warning for kept folders; the real Recycle Bin and `.lnk` (lead).
Not proven: nothing from a page, nothing by hand, no drive that is really another one (the tests tell the engine
two folders are on different drives), no network share, no memory card, no file over 4 MB, Linux and Mac not run.

**Piece 7: whole drives, live lists, the phone's own files** (12-31, after the owner's answers).
- *Drives* (`places.rs` `Around`, `win-host/src/drives.rs`): `files_folders {}` lists every drive that answers, marked
  `drive: true`. They are looked through and worked in, but not searched for the newest files. Shut, so neither shown
  nor reachable by path: Windows, Program Files, ProgramData, AppData, the engine's own folder; on the phone
  `Android/data` and `Android/obb`. A folder he chose himself inside a shut one stays his. Never moved, renamed or
  binned: Documents and its like, DCIM and its like, and any folder around a chosen one.
- *Live lists* (`watch.rs`): the last four folders listed are looked at every 1.5 s, slower where the disk is slow, for
  ten minutes after the last list. `files_changed` is told once for each change, whoever made it. The newest files are
  walked again at most once a minute. `files_watch {paths: []}` or `background {on}` stops it.
- *The phone* (`crates/android/src/files.rs`, `PortalOwnFiles.java`): storage and cards as folders while "All files
  access" is on, nothing at all while it is off; pictures, films and covers from Android; opening in another app; the
  gallery hears of each change. `app_files_access {ask}` asks him. `/preview/` serves the small pictures.
- *A bin of our own* (`bin.rs`), because Android has none: a hidden folder at the top of each storage, by renaming
  only. `files_deleted`, `files_restore {items: [id]}`, and `files_undo` as before. **Nothing empties it: the owner decides.**
- *Before deleting*: `files_bin_ask` names the devices it would leave as well (`others`, `reaches`). `in_kept` is false
  where a deletion reaches nobody (a folder that only receives, or a safe copy of another's).
- *Proven on made-up files:* a real file of 4 GB and a bit copied whole (by hand, `--ignored`); ten guards broken on
  purpose, each caught.
- *Open:* a thing deleted in the Joy Creator folder from the explorer goes into this bin, not into Joy Creator's own
  Trash. It comes back from here, but there are two places to look.

## Piece 8 (12-31): another of his own devices
Branch `claude/files-far`, contract 1.25 (0x0A00 to 0x0A02). Asked for by the owner in the designer's chat: carry a file with
one thumb from a folder, through the tree, into a folder of another computer.
- `device: "<id>"` on `files_home`, `files_list`, `files_folders`, `files_kinds`, `files_preview`, `files_preview_drop`. `can` of
  another device is `["copy"]` or empty. Everything else there is refused.
- `files_put {from, to: {device, path}, how: copy|move}` answers `{job, how}`; `files_job` carries `to: {device, path}`.
- The device that gets the files fetches them itself (`crates/explore/src/far.rs`, `crates/engine/src/filesfar.rs`) through the
  same copying as at home: numbers, reading back, diary, undo. Nothing is pushed into it.
- A move: the original is read again, compared with the SHA-256 of what was read back over there, and then goes into the bin here.
- One `files_undo`: first the originals come back, only then what is over there goes into the bin there. If an original cannot
  come back, or the other device is away, nothing over there is touched.
- A cut is waited out for ten minutes and goes on where it was. When either program is started anew the job ends: no half file,
  every original in its place, and it has to be put again.
Proof: `crates/explore/tests/far.rs` (8), `crates/engine/tests/files_far.rs` (5, two real engines on loopback, 90 MB with two cuts,
a right taken back in the middle, a restart in the middle), six guards broken on purpose: five caught, the sixth (`..`) is
refused a second time by the disk layer.
On real devices (the lead, 12-31, PC and Note 9 over home Wi-Fi): copy, move and undo of 60 MB, same checksum, 12 s (the old
way takes as long: it is the Wi-Fi or the phone); the phone app stopped in the middle left the original whole and nothing half;
300 small files as a move and back, 15 s.
Since then, branch `claude/files-far-2`: small files (up to 256 KiB) are fetched up to 64 at a time, `many`. 300 files of 20 KB
between two engines without a network: 2.9 s before, 2.4 s after; the gain is in the waiting, which needs a real Wi-Fi to show.
A copy or move cut by closing the program is told: `files_home` carries `unfinished: [{id, what, first, count, to, undo?}]` until
`files_unfinished {seen: [id]}`. The page has to show it.
Owner, 12-31: his devices may fetch files from anywhere on each other, moved or copied, always clear which (a toggle he can flip
while carrying; the look is the designer's). Branch `claude/files-fetch`: `files_put {from: [{device, path}], to: {device: "here",
path}, how}`. The other device does its ordinary checked put towards this one (`give`), so a move's original goes into its own bin
only after the copy was compared; one undo brings it back first. Between two engines; not yet on real devices.
Owner, 12-31: Recently deleted empties itself after 30 days, or when room is short, and tells him; he can empty all or part now.
Same branch: `files_deleted {sort: "size"}`, `files_empty`, `files_home.emptied`, `files_emptied_seen`. Short is under 2 GB (or a
twentieth of a small card); the oldest go first, only until there is twice that, never what was deleted within the last day.
Looked at every ten minutes while Portal runs. Only where the bin is the engine's own (the phone); the PC keeps Windows' bin.
Branch `claude/files-again`: `files_again {id}` carries on a copy or move that was cut, on one device or between two: tested by
ending the program at every step of a local copy and move, and by closing either app in the middle, both ways. What had arrived
is read again here and not sent again; one undo covers both tries. The pages' calls and events are in `CONTRACT.md`, section 9.
A half-filled folder that an ending of the program left can now be taken back as well.
This replaces "nothing is ever deleted for good" for that bin. A phone clock set far ahead would empty it early.
Not tried: Wi-Fi going away in the middle on real devices, a third device that asks for another's offer (one line checks it, no test).
Not built: fetching from another device into a folder here with `files_put`; the older "fetch" still does that.

## What is not proven
On a real phone: nothing of the phone's own files (permission, small pictures, opening, the bin, memory cards). On a PC: sticks,
shares of other computers and files that lie only in the cloud were not tried by hand. Not built: moving previews, sound waves,
fonts as ABC, opening our own files in their room, searching across devices, the chooser in the other rooms,
and the smaller version for the store should Google refuse full access.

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
