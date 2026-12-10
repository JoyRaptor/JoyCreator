# PACK-1: Joy packs: one file that brings new things into Joy Creator, from us or from anyone

**Milestone:** M1 (format and built-in packs), after launch (selling)  ·  **State:** 🔨  ·  **Owner:** Claude Opus 5.5 "Visual preview thumbnails for looks" (TextLab phone engine session)  ·  **Checked:** 2026-11-12 against `3e282ca13`

## Why it matters (for the user)
New looks, brushes, papers, fonts and more arrive as one file the person taps to open, and Joy Creator knows what to do
with it. The owner can release TextLab looks (and anything else) in waves, keep some for sale, and let other people
make and sell their own packs.

**The owner's words (2026-11-12):** build so looks can be released in packs, in waves; start with them all in; a
`.joypack` is something other people can put together too; it should carry many kinds of things ("a lot of different
sockets"), any or all of them; when opened, the app reads its manifest and knows what to do.

## The design (recommendation; the owner may change any of it)

**A `.joypack` is a zip file with a manifest, `joypack.json`, at its top.** Everything else inside is ordinary Joy
Creator files with their usual readable endings (`.text.json`, `.vis.json`, `.brush.json`, `.paper.json`,
`.palette.json`, `.ttf`, `.cube`, pictures...). Nothing in a pack is program code: only data and shader text, so a
pack cannot read your files or reach the network (a shader can at worst stall the GPU, which is why new shader
pieces are test-run before use, as VisLab's design already says).

```json
{
  "format": "joy.pack/1",
  "id": "joycreator.textlab.film",          // unique: author + name, never reused
  "name": "Film titles",
  "author": "Joy Creator",
  "version": "1.0",
  "needs": "1",                               // the oldest Joy Creator pack level that can use it
  "about": "Chrome, steel, gold and neon, lit like a film poster.",
  "cover": "cover.5x4.sprite.png",           // optional: a moving picture for the shop and the Library
  "contents": [
    { "socket": "text-look", "file": "looks/dark-steel.text.json" },
    { "socket": "font",      "file": "fonts/archivo.ttf" }
  ]
}
```

**Sockets** (what kind of thing an entry is; one list for the whole app). The first ones are the supplies the app
already reads: `text-look`, `vis-look`, `vis-part`, `brush`, `paper`, `palette`, `font`, `grade` (`.cube`),
`caption-style`. More are added as rooms learn to take them (`vis-element` with its shader, `sprite-sheet`,
`sticker`, `sound`, `template`, `joybot-skin`, ...). **A socket this app does not know yet is kept, never dropped**,
and the pack says "needs a newer Joy Creator for 2 of its things", so a pack made for a later version still installs.

**Installing** puts the pack, unzipped, in its own folder: `Supplies/Packs/<Pack name>/` (the Obsidian rule: readable
files, one folder you can see, copy or delete). Every room that reads a socket also reads it from the installed packs.
Removing a pack is removing its folder. Changing a pack's look and saving makes your own copy in the usual folder
(`Supplies/Looks/`): **the user's copy wins**, and a pack update never overwrites your changes.

**Built-in packs** (in the app) use the same manifest, in `assets/packs/`, pointing at files the app already holds.
Each can be marked `"held": true` to keep it out of a release: that is how waves work. Today every built-in pack is in.

**Trust.** A pack may carry a signature. Packs signed by Joy Creator show as ours; anyone else's install with the
author's name shown and their new shader pieces off until the person turns them on (VisLab's rule). Paid packs:
buying on the website and opening the file (no store cut), or Play Billing inside the app later; the rules on linking
out of the app from inside it vary by country and must be checked before launch (owner and business lane).

**Room.** Measured 11-12: all 35 TextLab looks' own files are 61 KB; all TextLab assets about 1 MB (mostly fonts; the
biggest, Archivo, is already in the app). So a look pack is tiny; the real room is each look's moving preview
(about 0.9 MB as PNG, made on the phone, can be remade or shrunk). Room is not a reason to hold looks back; selling is.

**What packs cannot add yet:** a brand-new TextLab ability (a new kind of surface or particle) needs the shader
pieces built in, until the engine takes abilities as plug-in pieces (the separate abilities job, with the TextLab lead).
A pack look that needs a piece this app lacks is shown as "needs a newer Joy Creator", never broken.

## Done when
- [x] `joypack.json` read by one class, with every socket listed and unknown ones kept; tests on a plain JVM.
      `studiokit/.../joyfolder/JoyPack.java`; `tools/joyfolder-tests` "packs: manifest, sockets, unknown kept, unsafe
      paths refused" (26 passed, 11-12).
- [x] Built-in TextLab looks in three packs (Film 13, Poster 4, Stuff 18, from their `family`), all in:
      `app/src/main/assets/packs/textlab-*.joypack.json` (+ README). `"held": true` keeps a pack out (code path; not
      yet tried by flipping one on the phone).
- [x] One shelf of text looks for every room: `cc.joycreator.textlab.TextLookShelf` (built-in packs + installed packs
      + `Supplies/Looks/*.text.json`), used by the TextLab screen's chips and Studio's Look row.
- [~] Opening a `.joypack` installs it: `PackOpenActivity` (VIEW / SEND of a zip; shows name, author, version, what it
      holds, size, "N things wait for a newer Joy Creator"; Install) and `PackInstaller` (reads the whole pack first,
      refuses paths out of the pack, 300 MB / 5000 files cap; installs to `Supplies/Packs/<name>/`, same id = update
      in place). **Note 9, 11-12:** a two-look test pack made with `tools/joypack/make_pack.py`, opened from a file,
      installed, its two looks on the TextLab screen's shelf. Not yet tried: opening from the Library or a share,
      removing a pack's folder, a pack with fonts. An installed pack is one Library item (`FolderIndex` treats a
      folder with `joypack.json` like a plugin folder). Making a pack: `python -I tools/joypack/make_pack.py <folder>`.
- [ ] STATE row; help mapping. (STATE row added 11-12; help mapping pending.)

## Every wing reads its sockets (TEXTLAB_ROADMAP T14, 11-13, branch `claude/textlab-cross-wing-2dd79d`)

One reader for every wing: `studiokit/.../joyfolder/PackShelf.installed(fs, socket)` (installed, usable packs in
folder order, entries in manifest order; a missing file, a broken manifest or a later level is left out). JVM test
"packs: installed shelf by socket" in `tools/joyfolder-tests` (27 pass). `TextLookShelf` and the TextLab room's
pack fonts now use it too.

| Socket | Who reads it now | How |
|---|---|---|
| `text-look` | TextLab room, Studio's Look row (11-12) | `TextLookShelf` |
| `vis-look` | VisLab room, Joybot's VisLab actions | `vislab/room/PackLooks` + `VisLabSession`: offered after the built-ins like one of them, never copied out; the person's copy is written once they change it and wins from then on; "Revert to default" puts the pack's version back (the copy goes to Trash); delete is refused in plain words ("Removing the pack takes them away"). A pack installed while the app runs joins at once (`VisLabSession.packsChanged`). An id that clashes with a built-in gets the pack's name in front |
| `vis-part` | VisLab's parts shelf, one row per pack under the pack's name | `PackLooks.Part`, `KnobPanel.packParts` |
| `font` | Studio's text and caption font pickers, VisLab words, Joybot's font lists (and TextLab, 11-12) | `joyfolder/studio/PackSupplies` copies each into the app (`files/packs/<pack id>/`; Studio draws and exports from file paths, its export in a process of its own); `FontLibrary.fromPacks()` / `choosable()`, labelled "Name · Pack" |
| `grade` (`.cube`) | Studio's LUT list (filter sheet, LUT panel), preview and export | `PackSupplies` + `LutManager.presets(ctx)` / `nameOf`; a project stores `grade:<pack id>/<file>` so it finds the grade on any phone with the pack |
| `caption-style` (`.caption.json`, a saved style's JSON) | Studio's caption style ticker and Joybot's caption actions, preview and export | `PackSupplies` + `CaptionStyleStore` (listed after your own styles; not deletable, like the built-ins) |
| `brush` | JoyBrush's Imported shelf (BRUSH-IMPORT) | `SuppliesBrushes.fromPacks`: after the person's own brushes, never copied out |
| `paper` (`.paper.json`, P036 12-10) | JoyBrush's Paper sheet, after the shipped papers; export and the engine too | `SuppliesPapers` reads `Supplies/Papers/` then packs; `PaperFiles.adopt` stamps ids and picture names with the file's place and holds every number to the shipped catalogue's rules; `PaperExtras` adds them to `PaperResources.catalogue`, and `GrainTextures` reads their pictures through the folder. A file is a `look` and/or a `surface` (the `catalogue.json` fields), pictures as plain names beside it. No shipped paper moved |
| `palette` (`.palette.json`, P036 12-10) | the shared colour picker (Studio, JoyBrush's "More colours", every room using it) | `PaletteFile.load`: `Supplies/Palettes/` then packs; `PaletteRow` shows one palette at a time, tap its name for the next; hidden when there are none. Format `{"name", "colours": ["#RRGGBB" or "#AARRGGBB"]}` |

`PackSupplies.sync` runs once a run after the app opens (`MainActivity.onResume`) and right after an install
(`PackOpenActivity`); it writes `files/packs/shelf.json`. A removed pack's copies stay, marked gone: work that uses
its font, grade or caption style keeps its look, but the pickers stop offering them. Nothing is ever written into
the person's folder by this.

**Spec for the JoyBrush lead: brushes, papers and palettes from packs.** When JoyBrush gets a shelf of supplies
(its own `Supplies/Brushes`, `Papers`, `Palettes`), read packs the same way and nothing more:
1. On the folder thread, `PackShelf.installed(jf.fs, "brush")` (and `"paper"`, `"palette"`): each `Found` has the
   pack's name (`pack.name`, show it as the shelf row's heading), the file (`rel`) and a label.
2. Offer them after the built-ins and before the person's own, under the pack's name. Never copy them out.
3. Changing one and saving writes the person's copy into their own `Supplies/<kind>/` under the same name; that copy
   wins (the pack's stays as "back to the original", one step away), as VisLab's `PackLooks` does.
4. A drawing that uses a pack brush or paper must keep drawing after the pack is removed: store the brush/paper
   settings in the drawing (as a title carries its whole look), not just a reference to the pack file.
5. Papers that are pictures: read them through `JoyFs.open`, never by a file path (the folder is a SAF tree).
No engine change is needed for any of this; it is shelf code only.
**12-09 (jb-tools, W1-P036):** brushes from packs were already on the Imported shelf (`SuppliesBrushes.fromPacks`).
Palettes now: `library/SuppliesPalettes` reads `Supplies/Palettes/*.palette.json` (`{"name":..., "colours":["#RRGGBB",...]}`)
then packs' socket `palette`, shown as chip rows under JoyBrush's colour wheel (`chrome/PaletteRows`), tests in
`SuppliesPalettesTest`. Papers from packs are NOT built: they need the paint engine's paper loader to read a
`.paper.json` + picture through `JoyFs` (the JB paint engine session holds papers).

**Owner decisions, not built:** signing (who counts as "ours"), the shop and paywall, which waves ship first.

**Note 9, 11-13** (test pack "Cross wing test": two VisLab looks, one part, a font, a grade, a caption style, made
with `make_pack.py`): installed from a file; the app's copies and `shelf.json` written; VisLab offered "Pack Aurora"
and "Coral from a pack" (its id clashed with the built-in Coral, so it became `cross-wing-test-coral`) and the part
under "CROSS WING TEST"; changing Pack Aurora wrote `Supplies/Looks/Pack Aurora.vis.json`, Revert moved it to Trash,
one undo brought it back; Joybot's delete refused in words; Studio's text font list offered "Pack Bebas · Cross wing
test" and the text drew in it. Pack folder removed: the untouched pack look left VisLab, the changed one stayed as the
person's own, Studio's three items were marked gone. **Not seen:** a pack installed while VisLab is open.

**Note 9, 11-13 later** (same test pack put back, app reopened: `shelf.json` offered the three items again): Studio's
filter sheet › Look (LUT) listed "Pack Teal · Cross wing test" after the built-ins; choosing it named it on the row, the
whole grading was one undo step, and reopening the project still named it (stored as `grade:<pack id>/<file>`). Studio's
preview never shows a LUT, built-in or pack (`ColorGradeGlSource`: no 3D texture), so it was proven by single-frame
exports at 1.6 s of the test project: the pack grade's frame and the built-in "Teal Orange" frame (the same `.cube`)
were byte-identical, and both differ from the no-grade frame (mean 16 of 255, warmer). The caption style strip (tap a
caption in the preview) showed "Pack Pop" after the built-ins; tapping it drew the pack's style (cyan word, dark pill,
four words a line). The test project was put back as it was and the test frames deleted. **Found, not ours:** on a
video clip, picking a caption style chip is not an undo step (`FaditorEditorActivity` style-chip tap, clip branch;
the audio branch records one).

## What is left
- [x] Studio's LUT list and caption ticker with a pack's grade and style, seen on the phone (11-13, above).
- [ ] JoyBrush's shelf (spec above) when its lead takes it.
- [x] `vis-element` (new shader pieces) with VisLab: landed 12-09 (W1-P038, `vislab/packs/`), emulator-proved; a Note 9
      run of the turn-on test on a real GPU is owed (POINTS VL-k).
- [ ] Signing, the shop (owner).

## 12-05 Note 9 ("Phone sweep" session, cloud build of `c5048bb75`): 🔴 opening any `.joypack` CRASHES the app
Screens in `tasks/screens/phone-sweep-20261205/`.

| Check | Result |
|---|---|
| Open a `.joypack` file | **FAIL, crash every time** (twice, `23_FAIL_open_joypack_crash.txt`): nothing installs |
| Library > options > Joy packs lists the installed pack (author, version, what it holds, "waits for a newer Joy Creator") | PASS (`21_`, `22_`) |
| Remove, then "Put back" | PASS (`24_`, `25_`): the pack folder is back with its files |
| Pack brushes on JoyBrush's Imported shelf; pack looks from a new file; Update / Install again / older | **blocked by the crash** |

**Repro:** open any `.joypack` (from a file manager, or `am start -n com.fadcam.beta/cc.joycreator.textlab.PackOpenActivity
-a android.intent.action.VIEW -d file:///sdcard/Download/<file>.joypack -t application/octet-stream`).
**Cause from the stack trace:** `PackOpenActivity.ask` (line 111) > `StudioDialog.builder` > `JoyDialogBuilder`, a
`MaterialAlertDialogBuilder`, which throws "requires your app theme to be Theme.MaterialComponents"; the activity's
manifest theme is `@android:style/Theme.Translucent.NoTitleBar`. `StudioDialog` began drawing through `JoyDialogBuilder`
on 12-04 (`2f3bce4f9`, UI-DIALOGS kit), so every build since then should do this. Its error messages (`say`) likely go
the same way (not tried). It was the only activity with a plain Android theme found using these dialogs. Not fixed here.

## 12-05 later: the crash is fixed
`PackOpenActivity` now has a Material see-through theme (`Theme.JoyCreator.SeeThrough`); a test reads the manifest and
fails if any screen with pop-ups has a plain Android theme. Note 9: a test pack opened from a file: Install, Update
(1.0 to 1.1), Install again and Install older all show and install without a crash. Not re-run: opening from the Library
or a share, a pack with fonts, pack brushes on JoyBrush's shelf (no longer blocked by this).

## Specs, handoffs and evidence
- VisLab's earlier element-pack design: `tasks/VISLAB_TODO.md` section F. Roadmap "After launch": pack manager.
- TextLab: `tasks/jobs/TEXT-1_textlab.md` (Studio step, previews).

## Files and traps
- `studiokit/.../joyfolder/FileKind.java` (endings and Supplies folders), `FolderIndex` (a folder with `plugin.json`
  is one item: a pack folder with `joypack.json` should be treated the same way).
- The TextLab lead owns `app/src/main/assets/textlab/**`: built-in pack manifests live in `assets/packs/`, outside it.

## The pack folder contract (11-24, written and implemented by the website lane; roadmap plan row 7)
Where a `.joypack` and what is inside it live in the person's Joy Creator folder. Code: `studiokit/.../joyfolder/PackFolders` (pure Java, tested by `tools/joyfolder-tests/run.sh`: 28 pass, and the pack-folder test fails when the safe-path rule or the hidden-folder rule is deliberately broken).

1. **One flat folder, one folder per pack.** An installed pack is its unzipped self in `Supplies/Packs/<Pack name>/`: `joypack.json` at its top, its files beside or below it with their usual readable endings (`.text.json`, `.brush.json`, `.ttf`, `.cube`...). Nothing else lives in `Supplies/Packs/`.
2. **Readable names.** The folder is named after the pack as a person would write it ("Film titles"), never its id or a number; a second pack with a taken name becomes "Film titles 2" (`JoyFolder.freeName`). A name that cannot be used (empty, only dots, illegal characters) becomes "Pack". `PackFolders.folderName`.
3. **Hand-editable.** Plain JSON and ordinary files: open and change them in any editor. An **update of the same pack id replaces the pack's folder as one step** (`PackPublish`), so a change made *inside* a pack folder is lost on update. The app's Save never writes into a pack: it saves **the person's own copy** in the usual home for that kind (`PackFolders.homeFor(socket)`: looks, grades, caption styles, VisLab looks and parts in `Supplies/Looks/`; brushes `Supplies/Brushes/`; papers `Supplies/Papers/`; palettes `Supplies/Palettes/`; fonts `Supplies/Fonts/`). **The person's copy always wins** and is never touched by a pack update or removal. A socket this app does not know yet has no home: its files stay in the pack, listed as "needs a newer Joy Creator".
4. **Nothing lost on uninstall.** The folder is outside the app: removing the app removes nothing. Removing a pack moves its folder to the Trash (the usual one, with Undo). The original `.joypack` file is **not kept** (the folder is the pack); sharing a pack again zips the folder, named `PackFolders.shareFileName`, "Film titles 1.0.joypack".
5. **Hidden work stays hidden.** Folder names that start with a dot (`.Film titles.installing`, `.Film titles.replaced`, the staging `PackPublish` uses) and names ending `.installing` or `.replaced` are never packs (`PackFolders.isPackFolderName`; `PackShelf` and `PackInstaller` use it).
6. **Safe paths.** Every file a pack names stays inside its own folder: no absolute path, no drive, no `..` (`PackFolders.entryPath`, the same rule `JoyPack` and `PackInstaller` apply). A pack with one unsafe path is refused whole.
7. **Size limits** (already in `PackInstaller`): 300 MB and 5,000 files per pack; a pack is read whole before anything is written.

Not decided here (owner or later job): the pack manager screen (list, remove, update; after launch), pack signing and the shop, JoyBrush's brush shelf reading `Supplies/Packs/`.

## 12-09 P092 pack manager: Update (branch `worktree-agent-abe17837873b80140`; not landed, no phone check yet)
- `PackManager.update(jf, files, now)` replaces an installed pack (same id) as one step: the old folder goes to Recently
  Deleted, the new one is published whole (`PackPublish`), a failure puts the old one back; `undoUpdate` is one step back.
  Person's own copies are never touched. JVM test `packUpdate` in `tools/joyfolder-tests`.
- `PackInstaller.install` routes any same-id install (update, same, older) through it, so opening a newer `.joypack`
  also keeps the old folder in Recently Deleted (before, it was deleted outright).
- The sheet: a quiet **Update** pill beside Remove per row; it opens a file picker (`PackOpenActivity.ACTION_PICK_UPDATE`),
  refuses a file of a different pack, and shows the usual Update card.
- Phone check owed: Library > Joy packs > Update on a row; pick a newer file; old version appears in Recently Deleted.

## 12-08 phone-check sweep (cloud emulator; the Note 9 was not reachable, so nothing here is a phone pass)

- ✅ emulator: a `.joypack` with one brush opens, Install, its files land in `Supplies/Packs/`, it is listed in Joy packs, Remove shows **Put back** (run 48100619871, [shots](../screens/phone-sweep-20261208/pack.jpg)).
- Fixed on `claude/eloquent-visvesvaraya-098a94` (not landed): the install card said "1 brushes"; it now says "Brushes: 1". Note 9 still owed.

## 12-09 W1-P092 pack manager grows, PACK-c help (branch `claude/packs-ring-20261209`, cloud emulator run 48385039485)

- Joy packs sheet (Library > Sort, view and more > Joy packs) now shows, per pack: version and author, what it holds in words ("1 title look, 2 fonts", same plural words as the install card), its size, and its own cover picture (the manifest's `cover`, a small rounded thumbnail; the generic icon when it has none). A "1 installed, 61 kB" total line sits above the list.
- New row **Update from a file**: opens the system picker, then the same install question as opening a `.joypack` from a file manager (new / Update / Install again / Install older, `PackOpenActivity`). The list refreshes when you come back. Hover label on every button (Update from a file, Remove, Put back, the cover).
- Empty state now says what a pack is and how to get one (tap Update from a file and pick it).
- Brain: `PackManager.Row.holds()` (counts per kind in one fixed order) and `coverPath()` (a cover that climbs out of the pack is ignored); host tests in `tools/joyfolder-tests` (32 of 32; the new assertions fail when `holds()` is broken on purpose).
- PACK-c: the Joybot `pack_manage` topic in `HelpBook.java` now names Update from a file, the contents line, size, cover and the empty state, using the on-screen words. The "Brushes: 1" wording (8077ecf3f) is on this branch.
- Proof: emulator shots (empty, list with cover, Update from a file picker, update question "Replaces version 1.0 with 1.1") in `build/cloud/emulator-48385039485/`. Not tried on the Note 9; the remove / put back path was not re-run this time, and a pack with no cover or an unreadable cover is only host-tested.

## 12-10 P036 papers (and palettes in the shared picker), front door + files lane
- Papers from packs and `Supplies/Papers/` are built, which the 12-09 note left for the paint session. The spec's "no engine change" was not quite true: the paper list (`PaperResources.catalogue`) and the picture loader (`GrainTextures`) read only the packaged catalogue. They now consult `androidkit/io/PaperExtras` (one immutable snapshot; with nothing set, every answer is the shipped one). The screen side is `library/SuppliesPapers` and the pure rules are `core/paper/PaperFiles` (lenient read, then held to `PaperCatalogues.problems`; ids and picture names stamped `x<8 hex>_` from the file's place, so two packs' "kraft" never meet each other or a shipped id).
- Own papers come before packs' (as brushes do), not after as point 2 of the spec says.
- Limits: point 4 (a drawing keeps a removed pack's paper) is not met. It opens on its flat colour, with the existing paper warning. Papers are read when JoyBrush opens.
- Palettes: `joyfolder/PaletteFile` + `ui/faditor/tools/PaletteRow` put the same files in the shared full colour picker. It accepts everything jb-tools' `SuppliesPalettes` does. Two readers of one format: fold `SuppliesPalettes` onto `PaletteFile` when jb-tools next touches it.
- Proof: suites run 48483887555 (jb-core 3186, androidkit 1501, android 792, studio 318, all green); break run on `claude/p036-break-20261210` failed the 2 paper tests; emulator run 48486889466 (`pack_paper_palette.sh`). Owed: a real phone.
- 12-10 later: real devices. Fold (queue 224): "papers: 2 added: TEST Sand, TEST Stripes", palette row "TEST Embers" in the full picker, test pack removed after. Note 9 (queue 223): the Joy packs sheet over the Library. The Paper sheet itself was not reached by the script on the Fold (its button was not found); seen on the emulator only.
