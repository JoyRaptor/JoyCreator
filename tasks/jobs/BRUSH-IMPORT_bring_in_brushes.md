# BRUSH-IMPORT (JBX-18): bring Photoshop, Procreate, Krita and MyPaint brushes into JoyBrush

**Milestone:** M2  ·  **State:** 🟡  ·  **Owner:** JoyBrush screens lane (Claude Opus 5.5, `claude/joybrush-screens-20261113-1a6f0b`)  ·  **Checked:** 2026-11-13 against `e79a2e216`

## Why it matters (for the user)
An artist arrives with brushes they already love. Today JoyBrush can convert four kinds of brush file, but there is no
button for it, so those converters are useless. The owner asked about it on 11-13.

## Done when
- [ ] Brush drawer → last row **"Import brushes…"** opens the phone's file picker (any file; the type is worked out).
- [ ] The file converts off the screen thread. One plain sentence says how many brushes came in and names the few that
      could not come across, never a technical reason ("Added 12 brushes from \"Kyle's Inks\". 2 could not come across: …").
- [ ] Each brush is written to the person's own folder as **`Supplies/Brushes/<Name>.brush.json`**. That is the place the
      folder design names (`FileKind.BRUSH`), and packs will read the same place (PACK-1 spec, JBX-48). One file per
      brush, tip pictures inside it, so a brush can be copied, shared or hand-edited as one file and survives an uninstall.
- [ ] The drawer shows them on the **Imported** shelf (existing `BrushShelf.Kind.IMPORTED`); they paint, hold opens
      their settings, and a drawing that used one keeps drawing if the file is deleted (the drawing already freezes its
      brushes, `FrozenBrushRegistry`).
- [ ] Unit tests: format detection, conversion sentence, file round trip (recipe + pictures), shelf reading. Real
      sample files of each kind kept under `tasks/joybrush/evidence/brush-import/` with what came across, and a Note 9 run.
- [ ] STATE row (benefit, entry point, proof, help mapping) and the JoyBrush roadmap row.

## Where it stands
- Converters exist and are tested: `core/brush/imports/*` (AbrImport, ProcreateImport, KritaImport, MypaintImport) and
  `androidkit/MaterializedBrushImports` (tip pictures as real PNGs). Four ABR real-file tests are skipped: no files here.
- 11-13: `core/brush/imports/BrushFileKind` (which converter a picked file goes to, by name, then by its first bytes)
  and `androidkit/BrushFileImport` (runs the converter, makes the sentence) are written. **Not built yet**, not landed.
- No reader or writer for `Supplies/Brushes` in JoyBrush yet (PACK-1 line 99).
- 11-13 evening, branch `claude/joybrush-screens-brush-import-20261113` (not landed): steps 1-3 built. JoyBrush
  suites green (core 2950, androidkit 1340, Android 583). Note 9 run (13:59-14:10, build before the restart fix):
  "Import brushes…" → picker → a CC0 MyPaint `charcoal.myb` (the fixture the MyPaint tests already hold) →
  `Joy Creator/Supplies/Brushes/Charcoal (MyPaint CC0).brush.json` (6 KB) → Imported shelf → painted with its grain.
  Found there: after an app restart the tool fell back to Ink (the folder loads later); fixed (the saved tools are
  kept until the folder's brushes are in, then restored), unit-tested, not yet re-run on a device.

## Format (decided 11-13)
One shape for shipped, Unibrush, pack and imported brushes: the ordinary brush recipe (`BrushJson`, the same fields
every `brush.json` in `joybrush/brushes/` and a pack's `.brush.json` carry), readable and first in the file. Tip
pictures, when a brush has any, come last as one `"assets"` object (path → base64 PNG, the paths the recipe already
names). A recipe-only file is exactly an ordinary brush file. **Size:** the MyPaint charcoal is 6 KB (no pictures).
Photoshop tips can be large; sizes of the owner's set go here once it imports. If a brush file passes about 1 MB
the choice between embedding and a side picture file goes back to the lead, not silently either way.

## Real files (11-13)
- **Owner's Photoshop set** (`Battle_demo_brushes.abr`, 35 MB, format version 9; copied read-only from his asset
  folder to a scratch folder outside the repo; never committed). First run on the PC: the whole file was refused
  because its pattern section (33.9 MB of textures) was over the 32 MB per-section cap, although nothing reads that
  section. Fixed in `AbrReader` (the cap now guards only the parsed tip and brush sections; patterns are still skipped
  and not imported). After the fix, on the PC: **17 of 19 brushes convert**; the 2 left out are "Flat Point 22" and "Flat Point 11", Photoshop bristle brushes (a hair simulation JoyBrush has no equivalent for). Dropped for every brush: the pattern textures. **Test tablet 11-13 19:47** (the build with every fix below): "Import…" → picker → the set → "Added 17 brushes
  from "Battle_demo_brushes". 2 could not come across: Flat Point 22, Flat Point 11." → 17 files in the tablet's
  `Joy Creator/Supplies/Brushes/` (4 KB to 277 KB each, so embedding stays well under 1 MB) → the Imported shelf
  shows all 17 with their own tip pictures → "CLOD 1" paints its cloud tip. Left installed on the tablet (owner's
  wish). Two app closes found and fixed on the way: the drawer's stand-in and its real preview both asked for tip
  pictures they were not given (now the stand-in draws the disc, the preview is handed the pictures, and a row that
  still cannot draw stays empty instead of closing the app).
- **Note 9 11-13 20:24-20:37** (APK of `9ffc56639`): the same set imported through "Import…", same sentence, 17 files
  beside the MyPaint charcoal, all 18 on the Imported shelf with their own previews, no app close; after an app
  restart "CLOD 1" was still in hand and painted (the restart fix, seen). Left installed on the Note 9.
- **What the Photoshop importer drops for this set** (the importer's own per-brush notes, logged under
  `JoyBrushImport` on the Note 9 11-13; never shown to the artist): two bristle brushes refused; brush textures kept
  but not drawn (the textures are Photoshop patterns, not image files, and patterns are not imported); noise (6
  brushes) and wet edges (5) have no JoyBrush equivalent yet; wet and mix variance of the wet mixer (wtVr, mxVr, 5
  each), colour purity and colour variance; roundness dynamics (the tip keeps one fixed roundness); flip X/Y and the
  dual brush; tilt scale clamped to 1 and texture scale clamped to 64. Every unmapped setting is kept raw in the
  brush file (`extensions`), so a later JoyBrush can use it without importing again.
- **Krita: Val's Realistic Ink Pen, v1 and v2** (downloaded 11-13 by the JoyBrush command session after the owner's
  yes, from https://krita-artists.org/t/vals-realistic-ink-pen/144394, into `D:/JoyCreator-brush-samples/`, outside
  the repo, never committed). The forum post states no licence; each bundle's own `meta.xml` says **CC-BY-SA**, author
  "Val / echolessowl", dated 16/10/2025 and 22/11/2025. One preset per bundle. Findings on the PC (11-13):
  1. Every real bundle failed to parse: a CDATA section in the preset text was sliced after the read position had
     moved past it. **Fixed** in `KritaImport` (regression test `aPresetWithACdataSectionConverts`; core 2960 green).
  2. After that fix both are still refused: "its preset XML has no <paintop id=…>". Real Krita presets are
     `<Preset paintopid="paintbrush">` with about 200 `<param name=…>` entries (brush_definition as nested XML,
     Size/Opacity/Flow/Rotation sensors with curves, Scatter, Sharpness, CompositeOp, masking brush…). The importer
     reads a simplified layout of its own design and has **never read a real Krita file**. Owed: a reader for the real
     format (Pixel / "paintbrush" engine first: auto-brush mask, spacing, pressure curves, rotation, scatter, blend),
     tested against these two files. **Built 11-14** (`KritaRealPreset`, a75d17632): the real form is translated
     into the layout `KritaImport` already maps (engine id, auto-brush tip and ratio, diameter, spacing, every
     switched-on sensor with its inputs and curves; the rest kept raw). A 0..1 size curve now scales the diameter
     instead of being read as pixels. On the PC both bundles convert (1 brush each, nothing refused).
  3. **Note 9 11-14 00:04-00:07:** both imported through "Import…" → `!! Val's realistic ink pen.brush.json` and
     `… V2.brush.json` in `Supplies/Brushes`, both on the Imported shelf with fine-ink previews; left installed.
     What the importer drops (its own notes): the "fuzzy" (random) sensor has no JoyBrush input; about 190
     settings are kept raw and unused, among them **CompositeOp multiply** (the pen multiplies in Krita and
     paints normally here), Darken, Sharpness/Softness, the HSV sensors and the whole masking brush.
     **Test tablet 11-14 00:52-00:57** (main-line build 1d56a6cf4, after the owner unlocked it): both imported ("Added
     1 brush from "Vals_Realistic_Ink_Pen"."), 19 files in `Supplies/Brushes`, and the 17 Photoshop brushes are
     still on the Imported shelf after the update. Left installed. **Painting with V2:** a slow stroke draws a clean
     ink line; a fast stroke thins to almost nothing. The preset's size listens to pressure AND speed, and the
     speed input (a ChildSensor with no curve, read as a straight 0..1 line) does not behave as it does in Krita.
     Owed: check Krita's speed default and the speed scale against JoyBrush's speed input, then retest.
  - Found on the way: picking a picture by mistake says "None of the brushes in … could come across" (a PNG is
    tried as a Krita preset); a plainer "isn't a brush file" would be kinder. Small. **Fixed by cloud job 20 (2026-12-04):** a PNG with no Krita `preset` text chunk now says
    "isn't a brush file JoyBrush can read" (`BrushFileImport`, test `aPlainPicturePickedByMistakeIsNotABrushFile`); phone check owed.
- **Krita: Memileo Impasto and Metallics by Draneria** (both CC-BY-SA per the command session): need a browser
  download by the owner into the same folder; not here yet.
- Entry point moved 11-13: "Import…" sits under the shelf names (always in view); at the end of the All list it was
  out of reach on the tablet.

## 12-05 Note 9 ("Phone sweep" session, cloud build of `c5048bb75`)
- ✅ Brush drawer > "Import..." > a plain PNG: "'ani1_figure_tail' isn't a brush file JoyBrush can read. It takes
  Photoshop, Procreate, Krita and MyPaint brushes." (`tasks/screens/phone-sweep-20261205/26_brush_import_plain_picture_message.png`)
- Pack brushes on the Imported shelf: could not be tried, opening a pack crashes the app (see [PACK-1](PACK-1_joypacks.md) 12-05).

## What is left
1. [x] Self-contained brush file (`androidkit/brush/BrushFile`), round-trip tests. 11-13.
2. [x] `library/SuppliesBrushes`: read and write `Supplies/Brushes/*.brush.json` through the folder; reading creates
       nothing; name clashes get " 2". 11-13.
3. [x] Drawer "Import…" + picker + sentence; brushes merged into the list; tip pictures handed to the canvas and the
       previews. Tablet and Note 9, 11-13.
4. [ ] Packs: the same reader also lists `PackShelf.installed(fs, "brush")` under each pack's name (JBX-48, step 2 of
       the PACK-1 spec).
5. [~] Real Krita presets: reader built, Val's two bundles on the Note 9 and the tablet (11-14). Owed: the speed
       response (fast strokes vanish), Memileo Impasto and Metallics when the owner downloads them, a Procreate file.
       **12-09 IMP-a (jb-tools, `2b5cf4b31`):** Krita's speed sensor reads full at 30 px/ms, Joy Brush's at 3 px/ms, so a
       Krita speed curve is now laid on Joy Brush's axis (`KritaImport.kritaSpeedOnJoyAxis`, tests in `KritaImportTest`).
       The 30 px/ms is from memory of Krita's source (it could not be fetched); owed: re-import Val's V2 and draw fast.
       **12-11 (room-sweep):** 30 px/ms confirmed in Krita's source (`kis_painting_information_builder.cpp`:
       `qMin(1.0, speed / maxAllowedSpeedValue)`, config default 30; speed in view px/ms from `KisSpeedSmoother`).
       Replayed fast stroke through the real dabber (`KritaImportTest.aFastStrokeWithAKritaSpeedThinnedInkKeepsKritasWidth`):
       2 px/ms keeps Krita's 1 - 2/30 of the width (was 33 % with the mapping off: fail-first shown), jb-core 3246/0.
       Krita reads view pixels, Joy Brush canvas pixels: equal at 100 % zoom. Still owed: Val's V2 drawn fast on a phone.
6. [ ] Help mapping for the STATE row (Joybot HelpBook) with the Joybot lane.

## Specs, handoffs and evidence
- Audit row JBX-18 in `tasks/audits/remaining_work_20261113.md`; folder kinds `studiokit/.../joyfolder/FileKind.java`;
  pack spec `tasks/jobs/PACK-1_joypacks.md` ("Spec for the JoyBrush lead").

## Files and traps
- New small files only, plus hooks in `BrushDrawerView` (one row) and `JoyBrushActivity` (brush list, picker result).
  The brush-set session (`claude/brush-set-20261113-81446f`) touches media/Unibrush/bench files, none of these.
- The folder is a SAF tree: read and write through `JoyFs`, never `File` paths.
- Never show an importer's reason text to the artist; log it.

## 12-08 phone-check sweep (cloud emulator; the Note 9 was not reachable, so nothing here is a phone pass)

- ✅ emulator: the brush from an installed pack is on the JoyBrush shelf and can be chosen (run 48100619871, [shots](../screens/phone-sweep-20261208/pack.jpg)). The hand-made test brush has no source format, so it sat under Inks & pens, not Imported. Drawing with it needs a real GPU: Note 9 owed.

## 12-17 IMP-a on the Note 9 (jb-tools)

Val's realistic ink pen V2, as imported on 11-14 (`Supplies/Brushes/!! Val's realistic ink pen V2.brush.json`, id
`supplies.val-s-realistic-ink-pen-v2-389faea`, source kpp), drawn by the bench (`jb_bench_brush_file`, debug only: adb's
pen is a finger, which pans once a pen has been seen). Build 4bcc3805f, queue `jbtools-impa-impd`: a slow C (600 ms) and a
fast C (120 ms, about 15 px/ms) both leave a clean line; ink pixels 1595 slow, 1752 fast. The fast stroke no longer
vanishes. Shots in the queue's results folder. IMP-d is still open: no pack brush is on the phone to try.

## 12-22 Procreate, take-back, packs (jb-tools)
- IMP-b: the reader took the archive's object numbers for positions in the file. Files in the real layout (`tools/make_test_procreate.py`, written by Python's own plist library) were refused or misnamed; fixed 0d4ba4157, 3 tests failed first. Left: one file exported by Procreate itself (owner).
- BIM: "Remove these 3" on the Note 9: readable, one tap took back all three.
- IMP-d still open: the pack brush was read by the app (folder brushes log) but no run has yet picked it from the shelf and painted. Runs 1 and 2 stopped in the test script (it closed the drawer itself); run 3, `jbtools-rows3-n9`, waits for the Note 9 to be plugged in.
- `input motionevent` draws nothing on the Note 9 (Android 10): draw over the Joybot bridge or with a bench instead.
- **IMP-d closed 12-22:** a pack's own-format brush is listed on the shelf of its kind (here Paint), is chosen and paints (emulator run 51188979728; read from the pack on the Note 9 the same day). A pack brush with its own tip-texture picture paints without that texture: only the four built-in textures are supported.

## 12-23 Arriving from Photoshop, Procreate or Krita (BRA-1, jb-tools, ac40b79af1)
The files are ours: `tools/make_arrival_brushes.py` writes one of each kind, one ask to a brush (they stand in
`joybrush/core/src/jvmTest/resources/arrivals/`; `make_test_abr.py` makes a big one). `ArrivingBrushesTest` holds each brush
to what its file asks: 32 checks, all 32 failed on the app as it was (9897689e64).

**What was wrong, by program**
- Photoshop: a control that is off carries 25 fade steps, which were read as a fade in from nothing, so most brushes began
  invisible; a fade ran backwards; opacity by pressure was frozen at the first, lightest touch; minimum size, scatter,
  jitters, colour jitter, blend, flips, roundness and "follow the line" were dropped or misread; a picture brush came in as wide as its
  picture, not at its own size; flat tips leaned the wrong way; one damaged tip refused the whole file; versions 1 and 2 refused.
- Procreate: a size is a share, not pixels (a pen came in 0.3 px wide); opacity, roundness, rotation, colour jitter; a
  built-in grain refused the whole brush.
- Krita: flat tips were turned a quarter; spacing 1.5 became 0.015; picture tips (inside the preset, beside it in the bundle, GIMP
  .gbr) were lost; eraser, blend, scatter, tilt; a newer curve with "is_corner" refused the brush; names came from the file.

**Said plainly**: the sentence names what most of them lost and why a kind cannot come; the brush's own settings (hold it)
say "From Photoshop, Inks. Not carried over: wet edges." The same set again, under another file name, adds nothing.

**Finding a brush, touches from the page**

| | Before | Now |
|---|---|---|
| Import… | drawer, scroll the kinds to the foot, tap (3) | drawer, tap (2) |
| See what came in | drawer, scroll, Imported (3) | it opens by itself (0) |
| One brush of a big set | scroll through all of it | Find, a few letters, tap |
| A starred or recent one | drawer, Mine, tap (3) | the same (3); a held brush counts as recent too |
| Its settings | drawer, hold (2) | the same |
| Back to the brush before | drawer, Mine, tap (3), or 1 with the finger move "Last tool" | the same; owner's pick owed (BRA-b) |

**Left**: wet edges, noise, grain pictures, bristle and wearing-down tips; one file saved by Procreate
itself (IMP-b). Brushes brought in before today keep their old reading: import the file again for the better one.

Proof: four suites green (core 3462, androidkit 1718, jb-android 1102, Studio 428), emulator walks 13/13 and 13/13, Note 9: four sets, the same set again, 500 brushes in 84 s; [before and after](../screens/arriving-brushes-20261223/before_after.jpg)

## 12-24: second tips (BRA-c, 16d2803574)

A Photoshop brush's second tip (Dual Brush) comes over: its picture or round shape, size, spacing, scatter, count and blend.
The first try let the second tip ride on each dab, and with dabs set close the next dab filled the holes, so it hardly showed.
It now lies still along the stroke (brush version 20, `DualTipSpec.alongStroke`; in the Unibrush editor "Second tip lies":
On each dab / Along the stroke). Our own Dry and Creases, and every brush saved before, draw as they did. A brush brought in
before today keeps the old reading: import it again.

Proof: suites green on the landed code, PC shader check of 36 cases, emulator walk 51605808091 7/7 with a set we made;
[before and after](../screens/second-tips-20261224/before_after.jpg). Not compared with Photoshop itself side by side.

## 12-24: the hunt (BIM-h)

Every fault below had a test that failed on the code as it was (eight failed on the old code).

| What a person does | Before | Now |
|---|---|---|
| Brings in a set whose ending is wrong ("Leaves.abr" that is a Krita bundle, a set saved as .zip or .bin) | refused | read by what is inside it |
| Brings in a zip of more than 64 files | the rest left out without a word | up to 1,024 files; if there is more, it says so |
| Brings in an empty file, a .rar or a .7z | "damaged or half downloaded", or "not a brush file" | says it is empty, or to unpack it first |
| Runs out of room half way | an error, "Nothing was added" while some were | stops at once: "Added 11 brushes. Your phone is full: 189 did not fit." The rest come when it is imported again |
| Has some of the set already | "Added 6 brushes. 2 were already there" (4 came) | counts what came in |
| Has the app killed half way | an unfinished file stayed in the folder | importing again completes the set, nothing doubled, nothing unfinished left |
| Imports a set again whose brushes all share one name (past the 40th), or have very long names | came in twice | known |
| Wants a set gone later | only file by file in the Library | a bin beside the name of an open set: the set goes to Trash, with Undo; its stars and the set come back whole. Not offered on brushes of a Joy pack or ones without a set |
| Has the drawer open while brushes are taken back | the drawer still offered them | shows what is there now |
| Types in Find with 900 brushes | the drawer stood still 2 to 3 s (emulator) at the first letter, long enough for the key to count twice | the list is made when the typing rests and the letter counts once; on the Note 9 with 891 brushes (queue 1521, typed twice) no frame took 0.7 s, 99 of 100 under 0.05 s, making the list 0.17 s. The emulator still shows frames of 3 to 4.6 s there, of which the drawer's own steps explain 0.6 s; the rest was not traced |
| Stops one import and starts another | the stopped one could go on | each has its own Stop |

**Held, nothing to fix:** 5,000 damaged copies of our four sets (bytes changed, pieces missing or doubled, lengths that lie): every one is refused
or brings in legal brushes, none crashes, runs out of memory or takes long (`DamagedBrushesTest`). Find and stars with 500 to 2,000 brushes.

**Limits:** the Undo button goes with its banner after a few seconds; after that the set is in the Library's Trash. A set of
hundreds takes a while to leave (300 in 19 s on the emulator); the banner counts down.

Proof: `ArrivingSetsTest`, `SuppliesBrushesTest`, `BrushDrawerFindTest`, `DamagedBrushesTest`; emulator walk `jb_arrive_hunt`;
[pictures](../screens/brush-hunt-20261224/hunt.jpg). Not run on the Note 9 yet.
