# DOC-1: One Markdown document object, everywhere (teleprompter, JoyBrush board, Studio object)

**Milestone:** M1 (cross-wing; owner idea 12-10)  ·  **State:** 🟡 A0 engine landed (studiokit/markdoc); drawer, looks, Obsidian CSS and heading looks being ported onto it (TEXT-1)  ·  **Owner:** A0 cloud-jobs-land; A1, E1, E2 TEXT-1  ·  **Checked:** 2026-12-10 against `18002da90` (and `origin/claude/capture-rebuild` at `48ef9639e`)

## Why it matters (for the user)
Write words once as a plain `.md` or `.txt` file and use them anywhere in Joy Creator: read them off the screen
right beside the lens while the camera records (only the camera is saved, never the words), paint around them on a
JoyBrush board, and scroll down them on video in Studio. It replaces his old routine: text on one side of the screen,
a webcam on the other, a screen recording, then cropping the text out afterwards.

## The owner's idea (paraphrased, 12-10)
1. **Capture teleprompter.** Load a .txt or .md file; it sits near the camera punch-hole so the eyes stay near the
   lens. Markdown renders properly, tables too: simple but nice. Four ways to scroll: thumb (a finger mostly out of
   frame), auto-scroll, buttons, a Bluetooth remote (faster/slower). Speed is a vertical scrubber: the further from
   centre, the faster it scrolls that way. Optional horizontal ticker across the top, under the punch-hole. The
   recording saves only the camera.
2. **JoyBrush document board.** A board kind beside image boards: set its aspect ratio, it fills that shape
   handsomely, a finger scrolls it.
3. **Four-finger tap hides ALL the UI** (it exists; see below). Only the canvas, no board borders, paint like paper.
   While hidden: a finger still scrolls documents; a tap on an animation plays it (loop that a tap starts and stops,
   or plays only while held: set per board while the UI shows); a finger tap on a tiling board toggles its tile; the
   pen always draws.
4. **Studio markdown object** with its own drawer: keyframe scroll position, aspect ratio and zoom; background on or
   off; load style sheets (Obsidian-compatible CSS) plus a few default looks; can wear TextLab/VisLab Looks.
5. **One object, everywhere**, with a text-only preview (no thumbnail image).
6. "Have an agent think about anything I'm missing": the gap list below.

## What exists today (inventory, 12-10)
- **No Markdown library in the build.** Two tiny hand parsers only: Joybot's chat bubble (bold, bullets, strips
  heading hashes and code ticks: `app/src/main/java/com/fadcam/ui/faditor/ai/joybot/JoybotChatViews.java` ~l.283)
  and the release notes (`app/src/main/java/cc/joycreator/updates/NotesParser.java`, 86 lines, "the small Markdown
  subset"). Neither does tables, code blocks, checkboxes or styles. DOC-1's engine should replace both later.
- **HTML-to-video precedent:** Studio's AI slide object renders authored HTML in a WebView and captures a PNG
  sequence in the `:export` process (`ui/faditor/slides/SlideRenderer.java`, `SlideCaptureEngine.java`,
  `model/GeneratedSource.java`: "the HTML is the source of truth, renders are caches"). Too slow for a keyed scroll
  every frame, but its source-of-truth rule is the one DOC-1 follows.
- **JoyBrush boards:** `joybrush/core/src/commonMain/kotlin/cc/joycreator/joybrush/core/doc/DocModel.kt`:
  `enum class BoardKind { CANVAS, ANIMATION, SPRITE, PUPPET, CHARACTER }` (append-only, bump `DOC_VERSION`, R3);
  `Board(rect, clipToBoard, fps, frames, grid, tiled, end = loop|pingpong|hold|blank, ...)`. Tiling is the per-board
  `tiled` flag. No document kind.
- **Four-finger hide already exists** (JB-2.01/JB-2.02): `androidkit/CanvasGestures.kt` (two-finger tap undo,
  three redo, four `onToggleUi`; one finger pans only once a pen has been seen; a one-finger tap does nothing),
  `JoyBrushActivity.toggleChrome()` (~l.2372) fades the top bar, strip, hairline, layer column and `boardOverlay`
  (board borders) in 170 ms, and **calls `boardController?.stop()` while hidden**, so animations stop. The tilt pad
  hides with it (`chrome/TiltPadView.kt`). The pen always draws already. Before a pen is seen, one finger draws.
- **Studio object model (Java):** `ui/faditor/model/Timeline.java` holds overlay clips, text items, adjustment
  layers and visualiser layers; a title wears a TextLab look as `TextOverlayItem.textLook`
  (`cc.joycreator.textlab.TitleLook`, TEXT-1); VisLab layers are `model/VizLayer.java`; keys through `KeyableSpan`
  and `KeyframeDiamondControl`. JoyBrush already draws TextLab looks through `StudioTextLab.renderBlocking`
  ([JB-TEXT](JB-TEXT_text_tool.md)); packs on the shared `PackShelf` (studiokit).
- **Capture rebuild** ([REB-CAM](REB-CAM_camera_recorder_rebuild.md), branch `claude/capture-rebuild`, 48ef9639e,
  not landed): new `ui/capture/` (`CaptureFragment` 822 lines, `CaptureScreen`, `CapturePicture`, `RecordButton`,
  3-way Camera/Screen/Audio toggle, voice recorder). Owner pick **E3** puts tap-to-focus, pinch-zoom and
  slide-to-brighten **on the picture itself**; **H3** an eye button hides the picture (Joybot sleeps on it).
- **Remote:** "Remote" in this app is FadCam's browser remote over Wi-Fi (`streaming/*`,
  [REB-REMOTE](REB-REMOTE_remote_rebuild_smaller.md), being rebuilt smaller). **No Bluetooth/HID key handling
  anywhere** (no `KEYCODE_VOLUME_*`, `KEYCODE_PAGE_*`, `KEYCODE_MEDIA_*` in app or JoyBrush); only TV D-pad focus in
  `MainActivity` and the S Pen button as plain key events (W1-P030/P031, `joybrush/PEN_TRICKS_20261209.md`).
- **Joy folder:** `studiokit/src/main/java/com/fadcam/joyfolder/FileKind.java` already reads `.md`/`.txt` as
  `DOCUMENT` (Material group); `LOOK` lives in `Supplies/Looks` and has no `.css` ending yet. Earlier versions
  (P084) apply to anything saved in the folder.
- **Module reach:** `:app` -> `:joybrush-android` -> `cc.joycreator.joybrush:core` (KMP, JVM `commonTest`). `:app`
  does not list core itself today, so slice A0 must add it (or a sibling pure module).

## Design: one engine, thin hosts
- **The object** = a reference to one `.md`/`.txt` file in the Joy folder (the text is the source of truth; never
  rewritten by us unless he edits it in-app) + a small **DocView** (aspect, zoom, scroll, style id, look id,
  background on/off, font scale, margins) saved by whichever host holds it (board, Studio object, Capture's
  per-script memory). Library shows it as text: title (first heading or file name) and the first lines.
- **Engine** (pure Kotlin, PC-tested, in joybrush core commonMain under a new `markdoc` package): parse
  (CommonMark + GFM tables, task lists, fenced code, strikethrough; JetBrains `org.jetbrains:markdown` is KMP and
  pure Kotlin: check its size first, else a hand parser of exactly that subset) -> block tree -> **layout** at a
  width through a `TextMeasurer` interface (fake measurer on the PC) -> line boxes with y offsets -> scroll math
  (scroll by px, by line, by heading; ticker run). Style = `DocStyle` (fonts, sizes, colours, spacing, rules,
  table look) filled from a default look or a CSS subset.
- **Android drawer** (one class, shared): draws line boxes to a Canvas with `StaticLayout`, caches the laid-out
  document as horizontal strips (bitmap tiles) so scrolling only moves a window; Studio uploads the window as a
  texture. Same drawer in preview and export (parity by construction).
- **Hosts:** Capture prompter overlay; JoyBrush DOCUMENT board; Studio doc object + drawer. Each is thin.

## Engine API (A0, published early for the hosts; TEXT-1, 12-10)
Package `cc.joycreator.joybrush.core.markdoc` in joybrush **core commonMain** (pure Kotlin, no Android). `:app` gets
`implementation("cc.joycreator.joybrush:core")` (the composite build already substitutes it). PC tests:
`bash tools/jvm-harness/run-markdoc.sh` (plain Kotlin compiler from the Gradle cache, `tools/jvm-harness/ktc.sh`;
no Gradle). Names may still grow; nothing below is removed without a note here.

```kotlin
// 1. parse: the text is the source of truth; parsing never changes it
val doc: MdDoc = MarkDoc.parse(text)          // CommonMark subset + GFM tables, task lists, fenced code, ~~strike~~
doc.title                                     // first heading's words, else null (Library shows file name then)
doc.blocks: List<MdBlock>                     // Heading(level, inlines) Paragraph Quote(blocks) ListBlock(ordered,
                                              // start, items: ListItem(task: Boolean?, checked, blocks)) Code(lang,
                                              // text) Table(aligns, header, rows) Rule
doc.plainText()                               // words only, one line per block (ticker, text-only preview, search)

// 2. style: every number in px at scale 1; colours ARGB Ints
val style = DocStyle.DEFAULT                  // or DocLooks.byId(id).style; DocCss.parse(css, base, dark).style
style.scaled(k)                               // zoom / the prompter's A-/A+

// 3. layout at a width, through the host's measurer (Android: Paint; PC tests: a fixed-advance fake)
interface TextMeasurer { fun width(text: String, font: DocFont): Float; fun metrics(font: DocFont): FontMetrics }
val lay: DocLayout = DocLayout.build(doc, style, widthPx, measurer)
lay.height; lay.lines: List<DocLine>          // y, height, baseline, runs: List<DocRun>(x, text, font, colour, flags)
lay.shapes: List<DocShape>                    // rects for code/quote/table/rule/checkbox, drawn under the runs
lay.headings: List<DocAnchor>                 // y of each heading (scroll-by-heading, a contents list)
lay.linesIn(top, bottom)                      // the lines a window shows (the drawer's strip cache asks this)
line.heading; line.text                       // heading level of a line (0 = body); its words

// 4. scroll math (all hosts: Capture prompter, JoyBrush board, Studio keyed scroll)
val sc = DocScroll(lay, viewportPx)
sc.clamp(y); sc.maxScroll; sc.progress(y)     // 0..1
sc.byLines(y, n); sc.nextHeading(y); sc.prevHeading(y); sc.lineAt(y)
sc.outline()                                  // Studio's Outline tab: OutlineEntry(title, level, scroll px, progress 0..1)
sc.atProgress(p)                              // keyframe value 0..1 -> scroll px (progress(y) is the inverse)
sc.speedFromScrubber(offset, halfRange, maxPxPerSec)   // B2's scrubber curve: centre stops, sign = direction
```
Drawing (A1, built 12-10): hosts never lay text out themselves, so preview, board and export agree by construction.
```java
// studiokit (so :app and :joybrush-android both reach it); studiokit has api(core), so the engine comes along
AndroidTextMeasurer m = new AndroidTextMeasurer();          // build the layout with THIS measurer; one per thread
DocLayout lay = DocLayout.build(MarkDoc.parse(text), style, widthPx, m);
DocDrawer d = new DocDrawer(DocDrawer.DEFAULT_STRIP_PX, m); // 512 px strips painted once, kept +-1 around the view
d.setDocument(lay, style);                                  // new text/width/look: call again (strips dropped)
d.draw(canvas, scrollY, viewportPx);                        // per frame: only places strip bitmaps
d.release();                                                // host gone / document closed
DocDrawer.paintRange(canvas, lay, style, m, pictures, top, bottom);  // export frame or still, no cache, same pixels
```
Looks (E1, built 12-10): `DocLooks.ALL` (all five ship, owner 12-10: Clean dark default, Paper, Big prompter, Obsidian-like, Typewriter),
`DocLooks.byId(id)` falls back to Clean dark. `com.fadcam.doc.DocLookShelf.all(ctx, dark)` (`:app`, folder thread) =
built-in + every imported Obsidian theme (`.css` in `Supplies/Looks/`; the only style sheets, owner 12-10) through `DocCss` (no url/@import/fonts, refusals listed per look);
`DocLookShelf.style(ctx, key, dark)` for a saved key `builtin:<id>` / `folder:<path>`.

Heading looks (E2, built 12-10): `new cc.joycreator.textlab.DocHeadingLooks(ctx, Map<level, TitleLook>, onReady)`
implements `DocDrawer.HeadingPictures`; `d.setHeadingPictures(looks)`; in `onReady` (main thread) call
`d.invalidate()` on the drawing thread. For export call `looks.prepare(lay)` (worker thread) first, then pass `looks`
to `paintRange`. Pictures are baked into strips: no per-frame cost. VisLab backgrounds: not built yet (host-side).

Device proof: `adb shell am broadcast -n com.fadcam.beta/com.fadcam.doc.DocDrawProbe [--ez looks true]` (debug).

## Gaps the owner did not mention (must-have / nice-to-have)
**Must-have**
1. **Screen mode would record the words.** The Capture toggle has Screen: a screen recording includes the prompter.
   Camera mode is safe (the overlay is UI, never in the camera pipeline). Rule: in Screen mode the prompter hides
   itself or says plainly it will be recorded. Fail-first test both ways.
2. **Gesture clash on the picture:** E3 already uses taps, pinch and vertical slides on the camera picture. Prompter
   scrolling must live on the prompter panel and the scrubber, never on the picture.
3. **Placement per phone:** the Note 9 has no punch-hole (lens in the top bezel); the Note 20 has a centred hole; the
   Fold has two screens. Read `DisplayCutout`; fall back to "top centre"; front camera only (back camera: offer
   mirror mode for a beam-splitter rig).
4. **Reading line + font size + margins + mirror/flip.** A faint cue line where the eyes should sit; pinch or A-/A+
   for size; narrow column so the eyes barely move; horizontal and vertical flip for prompter glass.
5. **Countdown before recording** (3-2-1, scroll starts on record, optional) and **remember the position per
   script** (reopen where he stopped; jump to top).
6. **Edit in-app**, plain text with a live preview: he works one-handed on the phone, so "load a file" alone sends
   him to another app.
7. **Where scripts live:** pick from the Joy folder (DOCUMENT kind), save new ones there; share-in a `.md`.
8. **Bluetooth remotes send ordinary keys:** handle volume up/down, page up/down, arrows, space/enter, media
   play/pause/next/prev, and let him see which key did what. Volume keys must not also change volume while the
   prompter has them.
9. **CSS safety:** no `url()`, `@import`, fonts or images from the network, no scripts; only the subset we map.
   Local images in markdown only from the Joy folder; links shown, not followed while recording.
10. **Note 9 cost:** no WebView in the per-frame path, no shader per glyph; one cached strip texture; TextLab looks
    only on headings (cached pictures), never on body text.
11. **Hover labels and Joybot help** for every new button (house rules); STATE rows; tick box for on/off settings.

**Nice-to-have (not counted)**
- Voice-paced scrolling (scroll follows speech, offline). Risky: the recorder holds the mic and offline recognisers
  differ per phone or add a large model. Post-ship.
- Rehearse mode (prompter without recording, timer shows read length / words per minute).
- Joybot writes or tidies a script ("make this 60 seconds", "split into beats").
- The Wi-Fi Remote page shows the script and its speed on a laptop (after REB-REMOTE).
- Export a document board or Studio doc as PNG/PDF; Obsidian `[[wiki links]]` and callouts.
- Landscape / Fold layouts beyond "it fits": a side column when the phone is sideways.

## A0 built 12-10 (DOC-1a, room-sweep worker)
- **Where:** pure Java in `studiokit/src/main/java/com/fadcam/markdoc/`, not JoyBrush core: `studiokit` is already a dependency of
  both `:app` and `:joybrush-android`, so every host reaches it and JoyBrush's KMP engine files stay untouched. Files: `Span`,
  `Inline` (bold/italic/code/strike/links/images, escapes, unclosed marks stay as typed), `Block`, `MdParser` (ATX + setext headings,
  soft and kept breaks, nested bullet/ordered lists, task boxes, GFM tables with alignment and escaped pipes, fences, nested quotes,
  rules, plain .txt, Windows line ends; never throws), `TextMeasurer` (the host's Paint, or a fake on the PC), `DocStyle` (sizes and
  spacing; looks fill it in E1), `DocLayout` (line boxes with y, runs, markers, quote depth, table column edges; greedy wrap, long
  words by character, tables at natural widths or shared by need with wrapping cells; headings listed for the Outline tab),
  `DocScroll` (progress both ways for Studio keys, jump to heading, heading under a y, line under a y, by lines, visible window).
- **Proof:** `MarkdocTest` 60/60 (`run-markdoc.sh`, in `run-studio-all.sh`; cloud Studio 340/1, the one red was exportsafe's Maven
  429, run on `claude/doc1a-engine`); planted faults caught: table cell dropped (4 FAIL), wrong wrap (2), heading jump off by a px (1).
- **Not yet:** the release-notes and Joybot-bubble parsers still use their own subsets (switch them when DOC-1b draws).

## Slices in build order (each: fail-first tests, then the phone)
| # | Slice | Wing | Points | Acceptance (tests fail first on the old code or a planted fault) |
|---|---|---|---|---|
| A0 | Engine: parse, layout through `TextMeasurer`, scroll math, `DocStyle` defaults; `:app` reaches it | App-wide | 8 | PC suite: headings, lists, nested lists, GFM table (column widths, wrap), task boxes, fenced code, links, images refs; layout heights stable for a fixed measurer; scroll-by-heading lands on the heading; planted faults (table cell dropped, wrong wrap) caught |
| A1 | Android drawer + strip cache, used by all hosts | App-wide | 5 | Emulator readback: same doc at the same scroll gives identical pixels twice; strip window moves without relayout; Note 9 frame time of a 3-screen doc scroll under 4 ms median |
| A2 | The object: Joy folder pick/new/share-in, DocView, Library text preview, in-app plain editor with preview | Library | 5 | Host test: DocView round-trips; the `.md` file is byte-identical after open/close without edits; Library row shows heading + first lines; emulator: new script saved in the folder, reopened |
| B1 | Capture prompter overlay: near the cutout, reading line, size, margins, mirror, per-script position | Capture | 5 | Host test: placement for no-cutout, centred hole, Fold; emulator: overlay shows in Camera mode and the recorded file's frames contain no prompter pixels (planted overlay-into-pipeline fault fails) |
| B2 | Scroll inputs: thumb drag on the panel, auto-scroll, vertical speed scrubber (distance from centre = speed and direction), buttons, Bluetooth keys | Capture | 5 | Host test: scrubber curve (centre stop, sign, max), key map (volume/page/arrows/media); emulator: injected key events change speed; E3 picture gestures still focus/zoom with the prompter open |
| B3 | Top ticker under the punch-hole (one line, same text, same speed control) | Capture | 3 | Host test: ticker run maps scroll to the same word as the column; emulator screenshot |
| B4 | Countdown, rehearse toggle, Screen-mode rule (hide or warn) | Capture | 2 | Emulator: Screen mode with the prompter on either hides it or shows the warning before Record (fails first with today's overlay) |
| C1 | JoyBrush DOCUMENT board: `BoardKind.DOCUMENT` appended + `DOC_VERSION` bump, aspect ratio, fills the board, finger scroll, paint over it on layers, board export includes the page | JoyBrush | 8 | commonTest: an older reader refuses the new kind by name (R3), a v-old file opens unchanged; emulator: doc board scrolls by finger, pen stroke lands on the layer above, export PNG contains page + paint |
| C2 | Hidden-UI behaviours: doc boards still scroll; tap an animation board = play per its new setting (tap starts/stops loop, or plays while held); finger tap on a tiling board toggles `tiled`; playback no longer stopped by hide when a board asked for it | JoyBrush | 5 | Host test of the tap router (which board is under the finger, what it does); emulator: hide, tap animation, frames advance; tap tile, flag flips, one undo or none (owner pick); pen still draws |
| D1 | Studio doc object + drawer: file, aspect, zoom, background on/off, style; preview and export through the A1 drawer; undo one step per change | Studio | 8 | Studio host suite; emulator `DocParityTest`: paused preview vs exported frame at 3 times, 0% off; planted export-uses-old-scroll fault fails |
| D2 | Keyframes for scroll, aspect and zoom (eased, the house ‹◆› control) | Studio | 3 | Host test: key interpolation; emulator: scroll keyed top to bottom over 5 s, frames at 0/2.5/5 s match the preview |
| E1 | Default looks (3-4) + Obsidian CSS subset to `DocStyle` (variables such as `--text-normal`, `--h1-size`, font, colour, spacing; basic element selectors); `.css` in `Supplies/Looks`; remote loads refused | App-wide | 5 | PC test: a real Obsidian theme file maps its colours/sizes; `url(http…)` and `@import` are dropped and reported; unknown rules ignored, never crash |
| E2 | Looks on documents: TextLab title looks on headings (cached pictures via `StudioTextLab.renderBlocking`), VisLab look as background where the host supports it | App-wide | 5 | Emulator: heading with a look renders the same in board, Studio preview and export; Note 9 time of a doc with 6 looked headings |
| F1 | Joybot help topics, hover labels, STATE rows for each host | Joybot | 2 | Harness: help answers name the entry points; STATE rows present |
| O1 | Owner picks (below) | owner | 1 | Picks recorded on this card |
| O2 | Owner tries prompter, board and Studio object on his phone | owner | 2 | His verdict on this card |

**Total: 72 points** (69 worker, 3 owner). A0 and A1 come first and unblock everything; B, C and D can then run in
parallel lanes; E after D1. B waits for `claude/capture-rebuild` to land (do not build on the classic HomeFragment).

## Owner picks needed
Options page (12-10, true-size phone pictures, one letter per question, copy-picks line): [DOC-1-document-options.html](../design/DOC-1-document-options.html). Row C takes 3-4 looks.
1. **Speed scrubber position:** right edge (thumb side) or left; full height or a short strip.
2. **Prompter shape:** a short column under the lens, the top ticker, or both available with one switch (default?).
3. **Default looks:** which 3-4 document looks ship (e.g. Clean dark, Paper, Big prompter, Obsidian-like).
4. ~~Hidden-UI finger over a document board~~ **Decided 12-10 (owner, in chat): web-page scroll chaining.** A finger on a document board scrolls the document vertically until it reaches its end, then the page takes over; horizontal drags still pan the page; off the document a finger pans the page in every direction. His words: "Similar to how in web pages you can scroll the whole web page, or you can scroll a little side within the web page, and it doesn't steal the vertical from the whole page."
5. **Tap on an animation, the default:** tap starts/stops a loop, or plays only while held.
6. **Tile toggle by tap while hidden:** an undo step or not (today showing a hidden layer is not one, JB-2.04 D7).
7. **Before a pen is seen one finger draws:** hidden-UI taps then do nothing (agent proposal), or taps win.
8. ~~Screen-mode recording with the prompter on~~ **Decided 12-10 (owner, in chat): the teleprompter is for Camera mode only.** It never appears in Screen mode, so there is no warning card (gap 1 and slice B4's Screen-mode rule reduce to "not offered in Screen mode").

**Owner clarifications 12-10:** placement means the general area near the camera (near the top centre), not an exact punch-hole fit; the Note 9 and Note 20 lenses are a few mm apart. Style sheets are imported theme packs, files only, as Obsidian does.

## Owner picks, locked 12-10
His line from the options page: `DOC-1 picks: A2 B3 C1+C2+C3+C4+C5 D1 E1 F2 G1 H2`.

| # | Pick | Meaning |
|---|---|---|
| A2 | Speed scrubber: right edge, short strip | Where the thumb rests. Long-press and drag moves the bar anywhere (addition below). |
| B3 | Both shapes, column first | A switch on the panel flips column / top ticker; opens as the column. |
| C | C1+C2+C3+C4+C5 | All five looks ship: Clean dark, Paper, Big prompter, Obsidian-like, Typewriter. |
| D1 | Finger scrolls the document (web-page scroll chaining) | Vertical drags scroll the document until its end, then the page takes over; horizontal drags pan the page; off the document a finger pans in every direction. Same as his chat ruling (quoted above). |
| E1 | Tap starts, tap stops | Default for an animation board with the UI hidden; each board can switch to play-while-held. |
| F2 | Tile toggle is not an undo step | Like showing or hiding a layer today (JB-2.04 D7). |
| G1 | Before a pen is seen, hidden-UI taps do nothing | The finger keeps drawing; board taps start working once a pen has been seen. |
| H2 | Screen mode: warn, then he chooses | A glass card before recording: hide the words, or record them. **This replaces the earlier chat ruling "Camera mode only"**: he picked H2 on the page afterwards, so the page pick stands. Slice B4 builds the warning card. |

**His additions with the picks (12-10), now part of the slices:**
- **Capture (B1/B2):** long-press-and-drag moves the speed bar anywhere on screen. A finger scrubs the prompter text directly, with momentum: a fling keeps going at its speed, and that speed becomes the speed bar's setting, which he then fine-tunes on the bar.
- **JoyBrush (C1/C2):** the document board's side options gain **Lock**: locked, it stays put and a finger scrolls it; unlocked, no scrolling, and it moves and resizes like a board. **Collapse** shrinks it to a small document icon; a tap on the icon opens it again (a document kept out of the way until he reaches it).
- **Studio (D1/D2):** keyframe the document's **progress** (two keys = two scroll positions, eased between). The drawer gains an **Outline** tab listing the headings; a tap jumps there (for long documents), then he fine-tunes the key.
- Clarifications kept: placement is the general area near the camera (top centre), not an exact punch-hole fit; style sheets are imported theme files, as Obsidian does.

## Files and traps
- Capture: build only on `ui/capture/` from REB-CAM once landed; the recording engine is untouched (REB-CAM rule:
  never land an engine change without the Note 9 safety test). Coordinate on `tasks/BOARD.md` with the REB-CAM worker.
- JoyBrush: `DocModel.kt` is append-only (R3); `JoyBrushActivity.toggleChrome`, `CanvasGestures.kt` are hot files
  for the JoyBrush lanes: check BOARD first.
- Studio: `Timeline.java`, `FaditorProject.java` save format; follow the `GeneratedSource` rule (file is truth,
  renders are caches).
- Never WebView in the per-frame path on the Note 9 (program size and start-up are the cost).

## Ledger patch (for the orchestrator to land; not applied here)

**`tasks/ROADMAP.md`, M1 jobs table:**

```
| [DOC-1](jobs/DOC-1_markdown_document_object.md) | One Markdown document object everywhere: a teleprompter beside the lens in Capture (only the camera is saved), a document board in JoyBrush (plus taps that play, tile and scroll while the UI is hidden), a Studio object with keyed scroll, looks and Obsidian-style CSS | ⬜ spec 12-10 | open | Owner picks 1-8; then A0 engine | 12-10 |
```

**`tasks/POINTS.md` rows (wing in brackets is where each row goes):**

```
| DOC-1a | [App-wide UI] Markdown engine: parse (tables, tasks, code), layout, scroll math, default style; :app reaches it | 8 | [DOC-1](jobs/DOC-1_markdown_document_object.md) | worker |
| DOC-1b | [App-wide UI] Shared Android document drawer with strip cache (all hosts) | 5 | [DOC-1](jobs/DOC-1_markdown_document_object.md) | worker |
| DOC-1c | [Library/files/safety] Document object: pick/new/share-in, text-only Library preview, in-app editor | 5 | [DOC-1](jobs/DOC-1_markdown_document_object.md) | worker |
| DOC-1d | [FadCam freedom / Capture] Teleprompter overlay near the lens: reading line, size, margins, mirror, remembered place; never in the recording | 5 | [DOC-1](jobs/DOC-1_markdown_document_object.md) | worker |
| DOC-1e | [FadCam freedom / Capture] Prompter scrolling: thumb, auto, speed scrubber, buttons, Bluetooth remote keys | 5 | [DOC-1](jobs/DOC-1_markdown_document_object.md) | worker |
| DOC-1f | [FadCam freedom / Capture] Top ticker under the punch-hole | 3 | [DOC-1](jobs/DOC-1_markdown_document_object.md) | worker |
| DOC-1g | [FadCam freedom / Capture] Countdown, rehearse, Screen-mode hide or warn | 2 | [DOC-1](jobs/DOC-1_markdown_document_object.md) | worker |
| DOC-1h | [JoyBrush] Document board kind: aspect, fills, finger scroll, paint over, export | 8 | [DOC-1](jobs/DOC-1_markdown_document_object.md) | worker |
| DOC-1i | [JoyBrush] Hidden-UI taps: play animation (per-board loop/hold), toggle tile, scroll documents | 5 | [DOC-1](jobs/DOC-1_markdown_document_object.md) | worker |
| DOC-1j | [Studio] Document object + drawer, preview/export parity | 8 | [DOC-1](jobs/DOC-1_markdown_document_object.md) | worker |
| DOC-1k | [Studio] Keyframes for scroll, aspect, zoom | 3 | [DOC-1](jobs/DOC-1_markdown_document_object.md) | worker |
| DOC-1l | [App-wide UI] Default document looks + Obsidian CSS subset (no remote loads) | 5 | [DOC-1](jobs/DOC-1_markdown_document_object.md) | worker |
| DOC-1m | [TextLab] TextLab looks on headings, VisLab look backgrounds | 5 | [DOC-1](jobs/DOC-1_markdown_document_object.md) | worker |
| DOC-1n | [Joybot] Help topics, hover labels, STATE rows | 2 | [DOC-1](jobs/DOC-1_markdown_document_object.md) | worker |
| DOC-1o | [App-wide UI] Owner picks 1-8 on the DOC-1 card | 1 | [DOC-1](jobs/DOC-1_markdown_document_object.md) | owner |
| DOC-1p | [App-wide UI] Owner tries prompter, document board and Studio object | 2 | [DOC-1](jobs/DOC-1_markdown_document_object.md) | owner |
```

**`tasks/POINTS.md` Changes line:**

```
- 2026-12-10 DOC-1 card (owner's Markdown document idea: Capture teleprompter, JoyBrush document board + hidden-UI taps, Studio doc object, looks/CSS): +72 (69 worker, 3 owner). Totals re-added by script.
```

## 12-10 DOC-1c built (front door + files)
- `DocText` (studiokit, pure, 46 tests): Library preview (first heading or file name, first lines, marks out, Obsidian front matter skipped), decode/encode keeping BOM and line endings, save only on change (atomic, earlier version kept), create, names for shared words.
- Library: grid cards of .md/.txt show their words (`LibraryDocPreview`, first 4 KB read off the main thread, cached); tap opens `DocEditActivity`; the Documents chip's pill is **New document** (`LibraryNewDoc`, "Untitled.md" at the top).
- Share-in: `.md`/`.markdown`/`.txt` (or text/plain with no ending) is `ShareInRoute.Home.DOCUMENT`, new work at the top; words shared with no file become "<first line>.md". The result offers "Open the document".
- Debug door: `-e kind <chip>` picks a Library chip for scripts. Emulator `library_doc` run 48636221695: all checks pass.
- Waiting on DOC-1a/1b for the rendered preview beside the editor; a Note 9 look is owed.
