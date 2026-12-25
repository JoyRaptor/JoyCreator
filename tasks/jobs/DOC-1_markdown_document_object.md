# DOC-1: One Markdown document object, everywhere (teleprompter, JoyBrush board, Studio object)

**Milestone:** M1 (cross-wing; owner idea 12-10)  ·  **State:** 🟡 core landed d8d78f4d9: A0 engine (studiokit/markdoc), A1 drawer + strips, E1 five looks + Obsidian theme files, E2 TextLab heading looks; emulator DocDrawerTest 2/2 (strips = direct, 0 px, all five looks); Note 9 check 78 queued; **B1/B2 + DOC-1q Capture teleprompter built** on `claude/doc1-prompter` (emulator capture_prompter 48677192915: 28 PASS, 0 FAIL, 1 LOOK; not on a phone); **B3/B4 (DOC-1f ticker, DOC-1g countdown, rehearse, H2 Screen card) + strip anywhere built** on `claude/doc1-prompter-fg` (emulator 48685007469: 44 PASS, 0 FAIL, 1 LOOK); other hosts not built  ·  **Owner:** A0 cloud-jobs-land; A1, E1, E2 TEXT-1  ·  **Checked:** 2026-12-10 against `18002da90` (and `origin/claude/capture-rebuild` at `48ef9639e`)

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

## Engine API (one engine: DOC-1a `studiokit/markdoc`; drawer, looks and outline by TEXT-1, 12-10)
One engine, pure Java, package `com.fadcam.markdoc` in **studiokit** (reached by `:app` and `:joybrush-android`); see
"A0 built" below for the parser and layout. TEXT-1's first copy (a Kotlin engine in joybrush core) was deleted 12-10 when
A0 landed; its drawer, looks, Obsidian theme reader and outline were moved onto this engine. PC tests: `bash
tools/jvm-harness/run-markdoc.sh` (MarkdocTest for parse/layout/scroll, DocLookTest for looks/themes/strips/outline/scrubber;
also in `run-studio-all.sh`). Names may still grow; nothing below is removed without a note here.

```java
// 1. parse: the text is the source of truth
List<Block> blocks = MdParser.parse(text);           // MdParser.title(blocks) for the Library
// 2. a look: colours + faces + proportions, never px (same look on phone, tablet, 4K export)
DocLook look = DocLooks.byId(id);                    // all five ship (owner 12-10): clean-dark (default), paper,
                                                     // big-prompter, obsidian, typewriter; unknown id -> Clean dark; a fresh copy
DocCss.Result r = DocCss.parse(css, base, id, name, dark);   // imported Obsidian theme file -> r.look, r.refused, r.ignored
DocStyle st = look.style(widthPx);                   // sizes for a page width; look.measurer(m) lays on line spacing
// 3. layout (hosts on Android do this through DocPage, below)
DocLayout lay = DocLayout.of(blocks, widthPx, st, look.measurer(measurer));
lay.height; lay.lines; lay.headings                  // Line(kind, block, y, h, x, runs, marker, quote, cols, header)
// 4. scroll math (static; all hosts)
DocScroll.max/clamp(lay, viewH, y); DocScroll.byLines(...); DocScroll.lineAt(lay, y); DocScroll.headingAt(lay, y)
DocScroll.progress(lay, viewH, y) / DocScroll.atProgress(lay, viewH, p)   // Studio keys 0..1, both ways
DocScroll.toHeading(lay, viewH, i)                   // jump: heading i at the top of the window
DocScroll.outline(lay, viewH)                        // Studio's Outline tab: OutlineEntry(title, level, scroll, progress);
                                                     // the first heading is at 0; each row's progress goes back to its scroll
DocScroll.speedFromScrubber(offset, halfRange, maxPxPerSec, 0.08f)   // the prompter's scrubber: centre stops, sign = direction
new DocStrips(512, lay.height)                       // the strip cache's arithmetic (visible / keep +-1)
```
Drawing (A1): hosts never lay text out themselves, so preview, board and export agree by construction.
```java
// studiokit com.fadcam.doc
AndroidTextMeasurer m = new AndroidTextMeasurer();          // one per drawing thread
DocPage page = DocPage.of(text, widthPx, look, m);          // layout + what the drawer needs; rebuild on text/look/width
DocDrawer d = new DocDrawer(DocDrawer.DEFAULT_STRIP_PX);    // 512 px strips painted once, kept +-1 around the view
d.setDocument(page);                                        // strips dropped, painted again as they come into view
d.draw(canvas, scrollY, viewportPx);                        // per frame: only places strip bitmaps
d.release();                                                // host gone / document closed
DocDrawer.paintRange(canvas, page, pictures, top, bottom);  // export frame or still, no cache, same pixels
```
It paints: background, code boxes, inline code chips, links (underlined), strike, quote bars (unbroken down a quote),
bullets and numbers, task boxes (drawn, ticked when done), rules, tables (header band, lines, aligned cells).

Looks shelf (`:app`): `com.fadcam.doc.DocLookShelf.all(ctx, dark)` (folder thread) = the five + every imported Obsidian
theme (`.css` in `Supplies/Looks/`, the only style sheets, owner 12-10; files over 1 MB skipped; refusals listed per look);
`DocLookShelf.look(ctx, key, dark)` for a saved key `builtin:<id>` / `folder:<path>`.

VisLab look as the page background (DOC-1m, landed 12-11): Document tab > **Background look** row (still of each look,
None first; hover label per chip). Saved as `DocObject.visLook` (JSON `"vis"`). Draw order: page colour (`underColour()`,
only with Page background on), then the look's picture, then the words (the page is laid out clear: `pageColour()` is
false). Page background off puts the look straight on the video. Sound: `DocVisSound.at(timeline, t)` = the song under
the moment, else the clip's own sound (speed and loops counted), else none (the look runs on its own clock). Preview:
`DocVisBack.preview` via `StudioVis.previewFrame` (max 540 px, repaints on arrival); export: `DocVisBack.export` via
`StudioVis.renderBlocking` at the box size. Proof: DocObjectTest 57/0 (fail-first: save/copy/song-end faults caught);
emulator doc_studio 48751490841 every VERDICT and probe check PASS (look covers 100% on the page colour, 40% on the
video, preview vs export 5.05, vs words alone 82); avatar emulator DocVisBackTest PASS (Pixel 4, 576 MB). Owed: a Note 9
look. The Pixel 4 profile for doc_studio was tried and dropped: Android 11's folder picker ignored taps on the cloud
emulator (runs 48743596246, 48745167752); DocStudioProbe instead skips heading looks and the VisLab background on a heap
under 64 MB and says so.

Heading looks (E2): `new cc.joycreator.textlab.DocHeadingLooks(ctx, Map<level, TitleLook>, onReady)` implements
`DocDrawer.HeadingPictures`; `d.setHeadingPictures(looks)`; in `onReady` (main thread) call `d.invalidate()` on the drawing
thread. For export call `looks.prepare(page)` (worker thread) first, then pass `looks` to `paintRange`. Pictures are baked
into strips: no per-frame cost. In Studio (DOC-1m, 12-10): the document's Document tab has a **Heading look** row (the
title's chips with moving pictures, Plain first); the look is saved on the document (`DocObject.headingLook`, JSON
`"head"`) and goes on # and ## (`DocPages.HEADING_LEVELS`). `DocPages.headings(d)` gives one `DocHeadingLooks` per look;
the preview's `DocBoxView.setHeadings` bakes them into its strips (`TextOverlayLayer` repaints on arrival); an export's
`new DocPages(ctx, true)` draws every heading before the page is handed back and `release()`s at the end. Low memory
(12-11, 762b6feec): a heading picture that cannot be drawn full size is drawn at half, then quarter size, down to 16 px,
and scaled up; each step is logged (`DocHeadingLooks`, warn); only if no size works does that heading keep the page's
own look, and that is logged too. Proof: emulator DocDrawerTest on the Pixel 4 profile (576 MB heap) 3/3, every # and ##
drawn, strips = direct 0 px, looked vs plain 97,764 px differ; Note 9 check 80 (12-10): **7 of 7 headings drawn**, app
heap 512 MB, strips = direct 0 px, looks prepared in 5.0 s. The stock emulator profile gives an app 16 MB, too little
for TextLab's letters (build-speed asked to raise it). Seen on the Note 9: the probe's look (Dark Steel) draws dark
letters that almost vanish on Clean dark (**fixed 12-23**, see the end: the look was drawn at its first instant). VisLab backgrounds: not built yet (next slice).

Modern themes (DOC-1l, 12-11): `DocCss` works out `calc()` (innermost first, brackets; mixed units or a divide by
zero leave the value unreadable, never wrong), reads var() fallbacks that hold brackets (`var(--x, hsl(30, 70%, 72%))`,
`var(--a, var(--b))`) and `color-mix(in srgb, A p%, B)`. Test fixture `tools/jvm-harness/fixtures/obsidian-theme-modern.css`
is written in the layout of current community themes (Style Settings block, hsl(var(--base-h)...) bases with calc(),
body.theme-* halves, :is(), nesting, a data: font, a remote import); DocLookTest 97/0, the new checks failed first.
No third-party theme file was fetched (downloading one needs the owner's yes).

Frame-time gate (A1), settled 12-11 on a real view: `DocViewFrameProbe` (debug) scrolls a hardware-drawn view 3 screens,
12 px a frame, and reads Android's frame metrics (draw + sync + command issue; -ez looks, -ez baseline = no drawer,
-ez ahead false = the old way; per-frame CSV). Findings, Note 9 queues 1022-1031: the drawer's own work is ~0.6 ms; the
cost was one strip painted (27 ms) or first uploaded (24 ms) inside a frame, after which every frame waited a whole
refresh (2 -> 13-16 ms) for the rest of the scroll. Fix: `DocDrawer.setPaintAhead(true)` (on in PrompterView and
DocBoxView): the strip about to show is painted on one shared low-priority worker and, on a hardware canvas, copied to a
hardware bitmap there; a software canvas (exports, tests) keeps ordinary strips; a strip still missing when it shows is
painted at once. The page's measurer is locked while a strip paints (its Paints are not thread-safe). Result 1031:
painted ahead 2.66-4.03 ms median with 3-8 slow frames of 452 in 4 of 6 runs; in-frame painting had 56-123 in every run.
The phone itself sometimes slips into the slow state (the no-drawer baseline did once, 220 slow frames), and the run
after it was slow too. Proof: DocDrawerTest.paintAheadKeepsStripPaintingOutOfTheFrame (avatar emulator OK 4; a build with
paint-ahead switched off, branch `tmp/doc1b-fault`, failed it); doc_studio 16 PASS, every parity check; a GPU-strips-only
trial (copy inside the frame) was dropped: no gain.

Device proof: `adb shell am broadcast -n com.fadcam.beta/com.fadcam.doc.DocDrawProbe [--ez looks true]` (debug): strips
vs direct painting pixel for pixel, scroll timing, and `files/doc/look-<id>.png` for each of the five looks.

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
- Export a document board or Studio doc as PNG/PDF. (Obsidian `[[links]]` and callouts: drawn since 12-23.)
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
- 12-11: the rendered preview is built as the editor's **Read** side (`DocReadView`: shared `DocDrawer`, Clean dark, strips painted ahead, finger scroll and fling; an Edit | Read pill in the bar as the prompter's column/ticker pair, side remembered, Edit at first; reading writes nothing). Emulator `library_doc` step 2b, run 48838885938: all 20 checks PASS. The Read side's phone look rides with the next portable Library check.

## 12-10 B1/B2 + DOC-1q built (Capture teleprompter; DOC-1d, 1e, 1q)
- **Where:** branch `claude/doc1-prompter`, new `app/src/main/java/com/fadcam/ui/capture/prompter/` (`Prompter` glue, `PrompterView` words, `SpeedStrip`, `PrompterControls`, `PrompterTune` look sheet, `PrompterPicker`, `PrompterPrefs`; pure `PrompterKeys`, `PrompterSpeed`, `PrompterMotion`, `PrompterPlace`); `CaptureFragment` gains 8 lines of hooks; `fragment_capture.xml` the button `capture_prompter_toggle`; strings in `strings_prompter.xml`. The recording engine is untouched: the words are an ordinary view over the TextureView.
- **What he gets:** a button at the top left of the camera picture (solid cyan when on) opens it; the first time it lists the Joy Creator folder's .md/.txt (index at once, then a fresh look through the folder) plus **New script** (makes "Script.md" at the top, opens the document editor; the words reload on return). The words sit in a column near the top centre (centred under a top cutout when the phone reports one, else the middle), drawn by the shared DocDrawer in the five looks (Clean dark default), with a reading line at 30 %. The look sheet (no dim) has the five looks, word size (60-240 %), column width (40-100 %) and a **Mirror** tick box. The place in each script and the strip's spot are remembered.
- **Scrolling:** play/pause, slower/faster (0.25 lines a second a step), back to the top under the picture; the A2 strip at the right edge (knob below the middle reads on, above goes back, the middle stops; squared curve from `DocScroll.speedFromScrubber`); held still then dragged, the strip moves anywhere on the picture. A finger on the words scrubs them; a fling keeps going at the finger's speed and settles (0.3 s) to the speed it set, which becomes the strip's setting (max 8 lines/s). Remote keys (`PrompterKeys`): volume up/down, right/left arrows, media ff/rewind = faster/slower; page down/up, down/up arrows, media next/previous = half a window ahead/back; media play-pause, headset button, space, enter, D-pad centre = start/stop; Home = top. Taken whole (down and up) so volume never changes; a small label says which key did what.
- **Modes:** Screen and Audio hid it at this step; superseded by B4 below (Screen shows it behind the H2 card).
- **Proof:** `bash tools/capture-tests/run.sh` 166/166 (new `PrompterTest` 68: strip curve and its inverse, steps, fling, easing, key map, motion ends, placement no-cutout / centred hole / Fold off-centre hole); planted fault (knob inverse without the dead zone) failed 5. Cloud compile 48671475876. Emulator `capture_prompter` (phone) 48677192915: button, picker with the pushed script, words laid out (85 lines), controls, strip, five looks + size + width + mirror, Paper applies, a tap on the words is not a focus tap while a tap on the picture outside them still focuses (E3), auto-scroll moves, two injected volume-ups take 1.0 to 1.5 lines/s, page down jumps, media play-pause stops, a fling sets 8 lines/s and runs on, strip knob bottom = 8, middle = 0, long-press-drag moves the strip and saves its spot, **a take recorded with the prompter open: Paper colour in the take's 4 frames 0.0 vs 0.44 of the busiest tile in a screenshot during the same take** (debug `PrompterFrameProbe`, MediaMetadataRetriever, within 6 per channel), Screen and Audio hide it, Camera shows it again, place remembered, no crash. LOOK: the emulator does not expose the volume setting, so "volume unchanged" is unproven there.
- **Not yet:** a phone (Note 9 / Note 20) look and real Bluetooth remote; pinch-zoom with the prompter open (adb cannot pinch; the focus tap is proven); vertical flip (only left-right mirror); Joybot help (DOC-1n). (The strip moving over the whole screen came with B3/B4 below.)

## 12-10 B3/B4 built (Capture teleprompter; DOC-1f, 1g, owner's strip-anywhere)
- **Where:** branch `claude/doc1-prompter-fg` (from joy-creator 4d5ccf783). New in `ui/capture/prompter/`: pure `PrompterWords` (the words in reading order; maps a column or ticker scroll to the word at the reading point and back) and `PrompterTake` (modes offered, the Screen card's rule, the 3-2-1, rehearse, the one-take hide); `TickerPainter`, `PrompterCues` (countdown and rehearse), `PrompterScreenCard` (dialog kit, kind WARN). `fragment_capture.xml` is wrapped in a `capture_frame` FrameLayout so the strip can sit anywhere; `CaptureFragment` gains 3 hooks (record press in Screen mode, consent refused, the clock's take state). Recording engine untouched.
- **B3 (pick B3):** a two-half switch beside the script (column / ticker, chosen half solid cyan) flips the shapes; opens as the column; remembered. The ticker is one line (words at body size, read words dimmed, a mark above and below at the lens or the middle) in the same slot near the top centre; the same strip, keys, buttons and finger (sideways) drive it; one "line" of speed is a column line's worth of words, so the pace is the same. Switching keeps the word at the reading point (the column's reading line eases up to the first line near the top, so word 0 is reachable).
- **B4:** a take that begins with the prompter showing rolls the words after a big 3-2-1 over them (look sheet tick box "Count down 3-2-1", on by default; off = roll at once); the take's end stops them. **Rehearse** (button after the speed) counts and rolls with nothing recording, a "Rehearsing" badge on the words; pressing it again (or a take starting) goes back to where it began. **H2:** Screen mode now shows the prompter; record with it showing opens the glass card "The teleprompter would be recorded": **Hide the words** (this take only; they come back when the take ends or Android's consent is refused) or **Record them** (stays on screen, captured). Audio still hides it.
- **Owner addition:** long-press then drag moves the speed strip anywhere on the Capture screen, clamped to it and clear of the dock; remembered as shares of the screen (`strip_sx/sy`).
- **Proof:** `bash tools/capture-tests/run.sh` 200/200 (PrompterTest 102: shape round trips at 82 column scrolls and 76 ticker words, countdown, one-take hide, rehearse, strip clamp); planted fault (column reading point without the top ease) failed 4. Emulator `capture_prompter` (phone) 48685007469: **44 PASS, 0 FAIL, 1 LOOK** (volume setting unreadable, as before): ticker opens on the column's word (519) and the column comes back on it, ticker 90 px vs column 491 px; Rehearse 3-2-1 then scrolls, no take, back to its start; a take counts 3-2-1 then rolls and its frames still hold no prompter colour (0.0 vs 0.44); Screen mode shows the prompter, record shows the card, Hide closes it, the consent is declined with Back (never tapped), the words come back, no screen take; the strip dragged to below the picture (inPicture=false) and back; all 28 earlier checks green.
- 12-11 phone looks: Note 9 queue 1043 (ticker under the punch-hole, back to the column, 3-2-1, Rehearsing badge with the words rolling and no take) and tablet 1042 (column and ticker). **Not yet:** the Screen-mode card on a phone; "Record them" through a real screen take (needs the system consent); Joybot help (DOC-1n).

## 12-10 D1/D2 + owner additions built (Studio document object; DOC-1j, 1k, 1s)
- **Where:** branch `claude/doc1-studio-20261210`. A document is a `TextOverlayItem` carrying a `model/DocObject` (file path in the Joy folder, look key, background, text size, and keyed Scroll/Zoom/Aspect on the item's own clock; saved as `"doc"`, absent on every other overlay). So it moves, sizes, turns, fades, takes lanes and undo like a picture, with no new timeline kind.
- **One window authority:** `ui/faditor/doc/DocWindow` says which part of the page shows and how big: the page is laid out at 960 px / text size whatever the video size (same wrap on the phone and in 4K), zoom magnifies about the top centre (never re-wraps, so a keyed zoom is cheap), scroll is whole page px. The preview's `DocBoxView` (strips through `DocDrawer`) and the export's `DocItemDraw.drawOnFrame` (direct paint, sharp) both read it. `DocPages` reads and lays out per thread, once per file/look/background/size.
- **Drawer:** `doc/DocDrawerTabs`: Document (Change, Edit words, five look chips + theme files, Page background tick box, Text, Scroll/Zoom/Aspect with ‹◆›) and Outline (headings, current one lit; a tap = a Scroll key at the playhead that puts the heading at the top; one undo step). Add > Document reuses the prompter's picker (`PrompterPicker` made public with a title).
- **Proof:** DocObjectTest 28/0; cloud Studio 354/0; emulator doc_studio 48691722086 (13 UI checks, 13 probe checks). The first run (48689395751) found the preview 98% identical mid-scroll: the strip drawer rounds the scroll and the export did not. Fixed in DocWindow (whole px), now 0.00 mean diff.
- **Left:** ~~Note 9 look~~ (VisLab background look: Note 9 12-17 `DocVisBackTest` PASS, queue 1220-avaclose-note9, preview, on-video and export pictures show the look moving behind the words; DOC-1m closed); ~~DOC-1t keys on the tape~~ (done 12-10, front door + files lane: `layers/RowKeys` feeds the row's diamonds, hit test and drag; the pose undo snapshot carries the document's keys, restored in place; DocObjectTest 34/34, emulator doc_tape_keys 6/6 run 48710890630); a whole exported file frame-compared (the probe drives the drawing routine); side-to-side pan when zoomed; DOC-1m looks on headings in Studio.

## 12-10 C1 plan (DOC-1h + DOC-1r, jb-tools lane; DOC-1i after)
- **Core (fail-first, commonTest):** `BoardKind.DOCUMENT` appended, `DOC_VERSION` 15. `Board.doc: BoardDoc?` (absent on every
  other board, never written when null): `path` (the .md/.txt in the Joy folder: the file is the truth, as Studio's DocObject),
  `text` (a copy kept for when the file is gone or the drawing travels), `look` (DocLooks id, default clean-dark), `scroll`
  (page px at the board's own width), `collapsed`. **Lock is the board's existing `locked`** (it already refuses move/resize):
  a document board starts locked (a finger scrolls it); unlocked it moves and resizes and does not scroll. Ops in
  `BoardDocumentOps`: `createDocument`, `setDocScroll` (clamped, not an undo step: a view change like F2), `setCollapsed`
  (not an undo step), `setDocLook`, `setDocFile`. Pure `DocBoardScroll`: web-page scroll chaining (owner D1): a vertical
  finger drag goes to the document until its end, the rest to the page; horizontal always to the page.
- **Android:** `board/DocBoardPages` lays the page out with studiokit `DocPage`/`DocDrawer` at the board's width (same engine
  as the prompter and Studio) and draws the visible window into a bitmap; the engine draws it under the layers inside the
  board (a small `GlPaintEngine.drawPaper` underlay hook, asked of the paint lane 12-10), on screen and in board export, so
  paint goes over it and the export holds page + paint. Tools > Boards gains **Document board** (drag the shape out, then pick
  a .md/.txt from the Joy folder or start a new one); its side options: **Lock** tick box, **Collapse**, **Look** (the five),
  **Change document**, **Aspect** (3:4, 9:16, 1:1, A4). Collapsed it is a small document icon at its corner; a tap opens it.
- **Proof:** commonTest (round trip, a v14 file unchanged, kind refused by name in an older reader, chaining math, ops), cloud
  jb suites; emulator or phone: finger scrolls the page, pen stroke lands on the layer above, export PNG holds page + paint.

## 12-11 DOC-1h, DOC-1r, DOC-1i built and LANDED (jb-tools lane, joy-creator 2fb129b22)
- **Document board:** Tools > Boards > **Document board** (also the Boards menu): drag the shape out, then pick a .md/.txt from
  the Joy folder (New document makes "Notes.md"). The page is laid out by the shared engine (studiokit DocPage/DocDrawer) at
  the board's width and drawn on the paper under every layer (`androidkit/gl/BoardUnderlays`, one call at the end of
  `GlPaintEngine.drawPaper`, OK'd by the paint lane), so paint goes over it. Options (the board's lines button): Look (the
  five), Another document, Read the file again, Shape (9:16, 3:4, 1:1, A4, 16:9; unlocked only), Collapse to an icon.
- **D1 finger:** a finger on a LOCKED open document board scrolls its words until the end, then the drawing pans; sideways
  always pans (`CanvasGestures.FingerScroll`, `board/DocBoardRuntime`, pure `DocBoardScroll.chain`). Works with the UI hidden.
  The scroll saves at the end of the drag as a view change, not an undo step (`JbCanvasView.viewBoards`, like frame choice).
- **DOC-1r:** Lock = the board lock (a document board starts locked; unlocked it moves/resizes and does not scroll).
  Collapse = a 34 px icon at the board's corner (no page drawn); a tap on it opens it again; not an undo step.
- **Export:** a document board exports its page as shown (saved scroll) under the paint (`BoardExport` pageUnderlay,
  `board/DocBoardPageExport`).
- **DOC-1i:** with the UI hidden (four fingers), a one-finger tap on an animation board plays or stops it (E1) and on a tiling
  image board turns its tile on or off (F2: not an undo step, as before); before a pen has been seen a finger draws and its tap
  reaches no board (G1, `CanvasGestures.onFingerTap` only while fingers navigate).
- **Proof:** fail-first DocumentBoardTest at 017c3b531 (6 red); green at 1d425c8fa: jb-core 3240/0, jb-androidkit 1526/0
  (BoardExportTest: paint over the page, page where unpainted, refused without a page), jb-android 820/0 (DocBoardGesturesTest:
  G1 tap, tap position, drag chained to the document then the page). Note 9 check queued (board, picker, page, finger
  scroll, pen over the page).
- **12-11 E1 second half built:** an animation board's menu (hold its tab) has **Play only while held (UI hidden)** (tick
  box, one undo step); with the UI hidden such a board plays while a finger holds it and stops on the lift (or a second
  finger). Saved as `Board.holdToPlay`, document version 16 (HOLD_PLAY_DOC_VERSION; HoldToPlayTest failed first at
  0dd65f8e6, 3 red; green at 416a2a092: jb-core 3244/0, jb-androidkit 1526/0, jb-android 821/0).
- **12-11 Note 9 run 100:** Tools lists Document board, the picker opened with the Joy folder's documents (03_picker.png);
  the script stopped there (no screen dump while Joybot moved; run 101 finds the picker on the screenshot). The picture showed
  an empty tick box on every row, read as multi-select: removed (a new board's list has none; 8b56a1408, jb-android 821/0).
- **12-11 reopen bug, found on the Note 9 and fixed:** run 101 made a document board in the working sketch and it
  showed (empty dark page: Script.md held no words). Run 102 then met "This drawing didn't open": JbCanvasView's open
  check allowed only canvas, animation and sprite boards (log, run 104: "This renderer does not show puppet or character
  boards yet"). The file was intact. CanvasLoadAdmissionTest.aDrawingWithADocumentBoardOpensAgainAndPuppetBoardsStayRefused
  (encode, decode, open check) failed first at 3abbebd6f (run 48729555770, that exact message); fix landed fd5f4e6a1
  (jb-android 822/0, run 48730830035; the jb-androidkit run hung on GitHub, and no androidkit test touches this line).
  Builds 2fb129b22..a9ce4d816 cannot reopen such a drawing; none went to the owner's Note 20 (e24ec6719 predates it).
  Lesson: a new board kind needs a save, reopen test, not only create and render tests.
- **12-11 Note 9, build fd5f4e6a1:** run 105: the working sketch with a document board opened, a new board was added,
  and after Home, stop and start it opened again (07_reopened.png). Run 107: picking "TEST doc 1210.md" drew its words
  on the page (04_board.png); the one-line page is shorter than the board, so a finger drag panned the drawing (D1).
  Run 106 (read only): Script.md is 0 bytes, so its blank page in 101/105 was right. DOC-1h 8 -> 3.
- **Not yet / limits:** a long page scrolling under a finger, a pen stroke over the page and the exported picture not seen
  on a phone; hidden-UI taps (DOC-1i) and Collapse (DOC-1r) need a hand; a drawing whose screen
  paper is transparent exports the board without its page; the words are a copy (Read the file again picks up edits); the
  board icon is a stand-in until the icon specialist draws it; Multiply layers blend with the page as with paper (to look at).

## 12-11 Note 9 run 111 (build c942ad96f, jb-tools): DOC-1r done, DOC-1h long page
- A 120-line TEST document in the Joy folder, on a new document board: a finger drag scrolled it to lines 10-21 and the
  board's tab did not move (05_scrolled.png). The lock button's hover label read Locked; a tap made it Unlocked (amber
  ring, handles), a second tap Locked again. Lines button: Look, Another document, Read the file again, Shape, Collapse
  to an icon; Collapse left the corner icon (09_collapsed.png), a tap on it opened the page at its saved scroll
  (10_reopened_board.png). Home, stop, start: the drawing opened. No crash. DOC-1r 2 -> 0, DOC-1h 3 -> 2.
- Still owed: a pen stroke over the page, the exported picture (DOC-1h); hidden-UI taps (DOC-1i: four fingers, a hand).

## DOC-1n help (12-11, jb-tools)
- Joybot help topics `library_document`, `capture_prompter`, `studio_document`, `joybrush_document_board` in `HelpBook`
  (English) and all 12 translations in `assets/joybot/help/` (a875c8858). `run-language.sh` was red first (5 topics
  untranslated, one of them `joybrush_oil`, landed English-only by the paint lane), now 4115/0; `run-ideas.sh` 2074/0.
- Hover labels: UI gate clear. STATE rows now name their help topic.
- Seen on the Note 9 (run 112, c942ad96f): in JoyBrush, Joybot answered "how do I use the teleprompter" with
  capture_prompter and "how do I paint over my notes in joybrush" with joybrush_document_board, from the help book. Done.

## 12-17 DOC-1i hidden taps on the emulator (jb-tools, 0bcab4b63)

- `BoardRuntimeController` logs every hidden-UI tap and what it did (tag `JoyBrushHiddenTap`), so a run can read it.
- Fixed: a Tile board made from Tools tiles (armed) before any stroke has wrapped into it, so its saved `tiled` flag is
  off; hiding the UI turns the repeat off and the hidden tap then refused the board. Now the board that was tiling when
  the UI hid counts as a tiling board (`aHiddenTapTogglesTheTileOfTheBoardThatWasTilingWhenTheUiHid`, failing first).
- Emulator `jb_hidden_taps` 10/10 (run 49970801974): four fingers hide and bring back the UI; a tap plays and stops an
  animation board; a tap turns the Tile board's repeat on and off; a tap off the boards lands on the page's board and
  does nothing. Four fingers are one binary write each way to the touch device, with pressure (the device reads a
  pressureless touch as none).
- Left (POINTS DOC-1i, 2): a play-while-held board, and a document scrolled by a finger while hidden.

## 12-23: one real document through all four rooms (jb-tools)

`tools/cloud/emulator/doc_talk.md` (headings, list, table, quote, callout, links, a picture, a long paragraph, Greek, Hebrew)
in Library, Capture, JoyBrush and Studio. Script `capture_doc_walk.sh`; pictures `tasks/screens/doc1-rooms-20261223`.

- **Same page everywhere:** pictures from the Joy folder, callouts, `[[links]]`, highlights, line breaks as in Obsidian, Hebrew order.
- **An outside edit:** before, no room noticed (51381282961); now all four do and keep the place (51394587078). `doc/DocWatch`,
  `DocText.merge`, Studio's Scroll keys follow their headings (`model/DocPlaces`).
- **Titles in a look:** `DocHeadingLooks` asked for time 0, the first instant of the look's entrance, so on the Note 9 nearly every look
  was grey and some titles were missing (queue 1395). It now asks for the settled moment JoyBrush uses,
  and both wait for the last letter (`TitleLook.settledMs`: Handwritten said "LIG", the neons were half lit); a look that breaks, blows away or
  burns by itself is held near its start in a page's title (`holdReadable`). Letters too close to the page
  colour get an edge. `DocStudioProbe --ez heads true` draws every look on both pages. Note 9 queue 1358b: all 37 looks spell the whole title on Clean dark and on Paper.
- **Touches:** film with a script: lines button, script, record = 3, then 1 (the prompter stays). Paint over a page: Tools, Document
  board, drag, pick = 4. In a film, gliding to a heading: Add, Document, pick, Outline, playhead, heading = 6 (the glide needed two keys by hand).
- **Checks:** cloud 853ebde968 jb-core 3426/0, androidkit 1709/0, studio 425/0, jb-android 1066/0; emulator capture_prompter 44/0, doc_studio 40/0, doc_tape_keys 6/0, library_doc 20/0.
- **Not polished yet (DOC-1v):** no "Film this" from the Library; `[[links]]` do not open the note (needs a finder by name and a way back in
  each room); the ticker's Hebrew word order; JoyBrush's Look menu is names only; Library Read is Clean dark only; Studio's see-through
  drawer lies over the page. Library, Capture and JoyBrush not walked on a phone with this build; no pen or real remote tried.

## 12-24: links, Film this, Hebrew on the ticker (DOC-1v, jb-tools, 5ff9d5b67b)

[Before and after](../screens/doc1v-20261224/before_after.jpg). Walk: `capture_doc_links.sh`; before 51506125267 (10 failures), after 51514663988 (14/14).

- **Links** (`joyfolder/DocLink` finds the note, `markdoc/DocHit` the word under the finger, `ui/library/DocLinks` follows): a name is
  found anywhere in the folder, nearest first; `[[note#heading]]` and `[[#heading]]` scroll there; web links go to the browser. Each note opens
  on top of the last, "from X" under its name, Back to the same place. A missing one: "No note called X yet", Start it / Not now.
- **Film this** (`LibraryItemSheet` > `CaptureFragment.film`): Camera mode, the page open near the lens, at the top when it had been read to the end.
- **The ticker's order** (`prompter/TickerOrder`, plain Java): the script is one line cut into pieces by direction. It flows the way most of it reads.
  A phrase the other way takes the same room turned round, so the eye reads it naturally; one longer than the line is folded into parts with a gap between.
- **Two old faults the walk found:** `MainActivity` read a drag on the ticker as a change of room, for every script; Read stayed blank after Edit and back
  when nothing had changed (`DocReadView.setText`).
- **Checks:** PrompterTest 255, DocLinkTests 40, MarkdocTest 87; `capture_prompter` 44/0, `library_doc` all; four cloud suites 0 failed.
- **Left (DOC-1w):** Hebrew bullets and quote bars on the left; links in the other rooms and for the screen reader; a phone look.

## After the restart, 12-24 (jb-tools)

- **Done and on joy-creator:** the code of DOC-1w (Hebrew bullets and quote bars on the right; links followed from the JoyBrush
  board and Studio; links named for the screen reader). BRA-c and PRV-a are landed and closed (code 16d2803574, records 82c8e82072);
  suites on the merged code: core and androidkit in run 51613494733, jb-android in run 51615230767 (that suite's first try never
  started a test: a build-cache fault on the runner).
- **Half done:** the Note 9 look. Queue entry `1465-jbtools-brushrun-note9` is waiting with `apk\jbtools-brushrun3.apk`. It brings
  in the second-tips set, draws, holds a brush for its settings, then shows the Hebrew page in Read and on the ticker.
- **Next:** read `C:\Temp\phone-queue\results\1465-jbtools-brushrun-note9\result.txt` and look at its pictures. If they are right, close
  DOC-1w (2 points: POINTS row and log line, this card, the documents row in STATE) and add the Note 9 to BRA-c's STATE line. Then
  delete that APK.
- **Left as they are, on purpose:** the prompter does not follow links; a Hebrew callout's bar stays where it was.
- No unlanded code, no cloud run to read. Branch `claude/brd-small` equals joy-creator.

## Untidy documents, 12-24 (jb-tools)

[Before and after](../screens/doc-hard-20261224/before_after.jpg): today's app beside this one, on the same three files.

- **Long:** a 1.9 MB script with no empty lines froze the app and it closed; now laid out in 1.5 s on the emulator, a book of 280 chapters in 0.15 s.
  A page of sixty photos: half the memory, none missing (before, the 41st on were left out).
- **Broken marks:** a one-line ``` no longer swallows the rest of the page; words after a comment stay; addresses with brackets, `<br>`, tabs in lists.
  Marks nested thousands deep closed the app (out of stack); past nine a quote is only words.
- **Tables:** uneven rows keep every cell; a wide one gets smaller letters before broken words; no short word is cut in two (594 of 800 sizes did).
- **In a quote:** titles, lists, tables, code and callouts are drawn as themselves.
- **Missing pictures** say their words or their name. **Old files** (Windows-1252, UTF-16) keep their letters, read and saved; before, they were destroyed on save.
- **Checks:** `MarkdocHardTest` 79, `DocTextTests` 74, emulator `library_doc_hard`; the folder tests and the shader checks now run in the cloud (`joyfolder`, `jb-gl`).
- **Not done:** a picture written inside the text itself (`data:`) shows as the word "picture".
- **Web addresses (12-24):** `https://...`, `http://...` and `www....` typed as they are, are links in every room, without the full stop, comma or
  bracket of the sentence round them; never inside code. Nothing is loaded; a tap opens the browser (`MarkdocHardTest` 115, emulator `library_doc_hard`).
- **The Note 9 look (DOC-1w, closed):** queue 1506 ran 12-24 20:47, all as it should be: Hebrew list, ticks and quote bars on the right, the ticker in
  reading order, the link named for the screen reader, the untidy page, a book of 7,000 lines in 0.27 s, a script of 48,000 lines in 2.8 s, an old
  Windows file with its letters, no crash. [Pictures](../screens/doc-note9-20261224/note9.jpg). Built from 25b5ed6df1, before the web addresses.
  Seen on the way, not a row: at the last word the ticker stands still with its button still on Pause.
