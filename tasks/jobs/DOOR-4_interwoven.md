# DOOR-4: Wings that hand work to each other

**Milestone:** M2  ·  **State:** 🟡 partly built (Studio to JoyBrush landed 12-05)  ·  **Owner:** open; each flow with the owning wing's lead  ·  **Checked:** 2026-12-05

## 12-06 evening: Note 9 check (owed-checks session)

- 🟡 Studio › Add › Add image › "Paint on this frame in JoyBrush" opens JoyBrush on the frame; the phone's Back returns to the same Studio project with nothing changed. A robot swipe pans the canvas instead of painting, so a painted stroke coming back as a layer still needs the pen (owner try).

## Why it matters
"Interconnected, interwoven": a drawing should become a video clip, a look should go on a timeline, a
character should be usable everywhere, and the Library should show all of it. Today some of these exist,
some are one-way, and some are missing.

## Done when
- [ ] Each flow below works in both directions where that makes sense, is phone-proven, and has a STATE row.

## Flows (state on 10-27)
| Flow | State |
|---|---|
| JoyBrush → Studio: "Send to Studio" | ✅ makes a new project; **into an existing project** is 🟡 built on `claude/send-to-studio-existing-20261027` (clean off `joy-creator`, pushed 10-27; rules test 16/16, receiver type-checked, no phone test): a chooser appears when projects exist, and the board lands as one more looping layer at half the canvas |
| Studio → JoyBrush (edit a frame or picture as a drawing) | 🟡 landed 12-05: Add image › Paint on this frame in JoyBrush; Back to Studio into the same project (section 12-05 below) |
| JoyBrush boards → Studio / SpriteLab (board export, internal receiver) | 🟡 JoyBrush roadmap BOARD-RESIDUAL |
| VisLab looks in Studio's visualiser | ✅ 10-22 (with keyframable knobs) |
| VisLab effects as Studio effects | ✅ agent-tested 10-27 |
| Studio objects drive a VisLab look (R8) | 🔨 VisLab roadmap |
| SpriteLab sheets inside VisLab looks (R7) | 🟡 VisLab roadmap |
| Sprite sheets reusable across projects | ⬜ STATE §9 #13; [ANI-1](ANI-1_puppets_and_sprites.md) |
| Library shows every kind (projects, drawings, recordings, exports, looks, sheets, characters) | 🟡 drawings and projects yes; looks, sheets, characters: check |
| Joybot available in every room | 🟡 [BOT-1](BOT-1_joybot_owed.md) |
| Share-in to any wing | 🟡 into Studio; drawings and looks: check |

## What is left
- [ ] Confirm each row against the code (DOOR-1 will surface most of them).
- [ ] Land "Send to Studio into an existing project": build an APK from `claude/send-to-studio-existing-20261027`, check it on the Note 9 (send a board into an empty project, into one with a video, the same board twice, back out of the chooser), then land. It no longer waits for [HYG-2](HYG-2_one_main_line.md): the receiver is identical on both lines.
- [ ] One flow at a time, smallest gap first.

**11-23 night (website lane, queue job 16):** the branch `claude/send-to-studio-existing-20261027` needs no rebase: its commit (`cbd071f68`) is already on `joy-creator` as `8b238c428`, and today's receiver (`JoyBrushBoardImportActivity`) has the chooser plus FX-1's show on top of it. Cloud debug build of `joy-creator` at `f4da75502`: green, installed on the Note 9. **Phone check NOT finished:** from JoyBrush's export menu, Whole drawing + Flat picture shows "Send to Studio", but the three drawings I could use did not reach the chooser: a new blank one ("nothing is drawn yet"), the colourful Drawing 5 ("8215 by 4181 pixels, more than one picture can hold"), and Drawing 16 ("not enough memory to save this drawing"). adb finger and stylus swipes do not paint, so I could not make a small drawing. Still owed: a small drawn picture or an image board, then Send to Studio into "Restore video test" (the Note 9 has that project), the same board twice, and back out of the chooser. The refusal messages are plain and kept the drawings safe. Nothing of the owner's was changed (a blank "Drawing 17" was created by my test).

**11-24 02:30 retry (website lane):** took the phone lock (free at 02:31, released after) and tried again. In a fresh drawing on the Note 9 I drew with the phone tool's `swipe`, `input swipe`, `input stylus swipe` and `input motionevent DOWN/MOVE/UP`, with the default brush, the second brush and after tapping the rail's circle buttons: **no mark appeared** on the canvas and Undo stayed grey, so no small drawing could be made and the chooser was not reached. JoyBrush's activity is not exported, so `am start` cannot open it directly either. The lobby's room carousel was also hard to drive by taps (a tap on the room name worked only at y 262, the strip swipes jumped unpredictably). Needs either the exact adb recipe the symmetry checks used (the 10-20 handoff says "ink brush, finger swipes by adb"; that brush was probably not the default one), a tiny image brought in through Open… (JBX-11), or the owner's pen. Three blank test drawings (Drawing 17, 18, 19) are left on the Note 9; the owner's drawings are untouched.

**Ruling 11-24 (lead):** the Note 9 check is marked **owner to try**: send a drawn picture or image board from JoyBrush into "Restore video test" and check it lands as one more layer, twice, and back out of the chooser. Agents leave the Note 9 to the hover-labels lane.

## 11-24 code-side check of the flow table (website lane, no phone; `joy-creator` at 8c0c580c5)
| Flow | Found in the code | Verdict |
|---|---|---|
| JoyBrush to Studio, new project and into an existing one | `JoyBrushBoardImportActivity` chooser (New project or a project by name), `BoardAttachPlan`, FX-1's show on top; STATE rows `joybrush.board-export`, `joybrush.board-to-existing-project` | Built; Note 9 check **owner to try** (above) |
| Studio to JoyBrush (edit a frame or picture as a drawing) | No "Edit in JoyBrush" action, intent or button anywhere in `app/src/main` or `joybrush-android` | **Nothing flows back, confirmed.** A design is needed before any code (which Studio items, as a layer or a new drawing, how the result returns). |
| VisLab looks in Studio's visualiser; VisLab effects as Studio effects | Present (`vislab/studio`, STATE 5.5) | Built (rows as before) |
| Library shows every kind | `LibraryKind`: projects, drawings, sprite sheets, avatars, recordings, photos, exports, clips, images, audio, documents, supplies (brushes, papers, palettes, **looks**, fonts, plugins), project media; `LibraryClassifier.kindOf` maps each file type | Built for all existing kinds. **Gap:** the new Avatar Studio files `.character.json` and `.scene.json` (`FileKind.CHARACTER`, `SCENE`) have no case in `LibraryClassifier.kindOf`, so they would fall to OTHER (not listed). The lobby shows characters only through `CharacterStore` and the old rig list (`PartsReader`). Left to the Avatar lane (their format and open action); noted in `tasks/avatar/CHANNEL.md`. |
| Share-in to any wing | `ShareInActivity` takes SEND and SEND_MULTIPLE for image, video and audio only; `.joypack` has its own opener (PACK-1) | Pictures, video, sound and packs yes; a shared drawing (`.joybrush`) or a look file has no door (looks arrive as packs). Not a bug until the owner wants it; add a filter and a branch in `ShareInActivity` if so. |
| Sprite sheets reusable across projects | Not re-checked here (STATE section 9 item 13, [ANI-1](ANI-1_puppets_and_sprites.md) holds it) | Open |
| Joybot in every room | BOT-1, BOT-7 (lobby guide, room buttons) | Built; see those cards |

## 11-28 SHELL-23 on the cloud emulator (website lane; script `send_to_studio.sh`, runs 46142540197 to 46146283802)
- **Found:** a JoyBrush image board's own **Export** control (the icon under the board's tool bar, "Export this board as a picture, or every...") opens an export sheet: "This board" and "All image boards", with the chips PNG and **Send to Studio** (Send to Studio is already the chosen one when the sheet opens) and one big Export button; frames 1, layers 1. The Studio project to send into exists ("Untitled audio" in a chosen Joy Creator folder, made by `choose_folder` + Blank audio project).
- **Not yet seen:** the chooser that lists "New project" and the existing project by name, the layer landing in the project, the same board twice, and backing out. The runs stopped before the chooser: one tapped the board-name control instead, one switched the chip back to PNG, and the last run's Joybot flow did not open the board (the bubble row needs a clean start). Row stays ⏳. Next: start the script from a board made with the proven Drawing bubble sequence (`bot7_create_tree.sh` "Drawing" landing), then tap "Export this board" and the Export button, and shoot the chooser.
- **11-28 SHELL-23 result (run 46168753880):** ✅ **the chooser and "into an existing project" PASS on the cloud emulator.** From a JoyBrush image board: Export, "This board", Send to Studio, Export opens the chooser **"Where should I take it?" with "New project" and the existing "Untitled audio"** (`tasks/screens/emulator-20261127/shell23_chooser.jpg`); choosing "Untitled audio" opens that Studio project with the board's picture placed as one item (Joybot's hand-off flight plays, the hint "Editing an item", Undo shows 1 step) (`shell23_landed_in_project.jpg`). ✅ **Backing out**: Back from the chooser returns to the board and sends nothing (`shell23_back_out.jpg`). ⏳ **The same board twice** was not exercised (the script could not find the Export control after restarting the app; the sheet resets to PNG every time it opens, so Send to Studio has to be picked each time). Note for the script: Send to Studio is not remembered between openings. Rows closed: chooser, into an existing project, back out; still open: the same board twice (one more run).

## 12-05 Studio to JoyBrush and back (side session of the 12-04 orchestrator, `claude/door4-studio-jb-e60cb1`)
**What the owner gets:** in Studio, Add › Add image › **Paint on this frame in JoyBrush**. The frame the playhead shows
(titles, layers, grade, all of it: the export's own composed frame, as Save frame and Joybot's eyes use) opens in JoyBrush
as a new drawing in the Library, "Frame from <project>": the frame is the bottom layer ("Studio frame") and an empty layer
on top is the one you paint on. A one-time line says how it goes back. In JoyBrush, Joybot › Files › Export… has
**Back to Studio** (the row that says Send to Studio for other drawings): it goes straight into the project it came from,
no "Where should I take it?", as a new picture layer at the playhead, fitted to the canvas, so it sits exactly over the
frame. Joybot's FX-1 carry plays. The Studio editor you came from is the one that comes forward (no second editor left
underneath that could save over it). If the project was deleted meanwhile, the usual chooser asks.

**Smallest honest path, reused:** Add image sheet (one more row, no new surface), Studio's `ComposedFrame`, JoyBrush's
whole-drawing Send to Studio row and `JoyBrushBoardImportActivity` (the FX-1 receiver, which already put a picture into a
chosen project with `AIChatState.putLayerInsert` → the editor's own "Image as new layer", one undo step). New: 
`androidkit/io/PictureDrawing` (a picture → drawing contents, pure), `handoff/StudioReturn` (makes the drawing, names the
project), `faditor/StudioFramePaint`, `sprite/BoardReturn` (go back without asking), the editor's `onNewIntent`.

**Found on the emulator and fixed:** paint past the frame's edge made Whole drawing (cropped to everything drawn) bring back
a bigger picture with paper round it. Back to Studio now always sends the drawing's own page (the frame's size).

**Proof**
| Check | Result |
|---|---|
| Failing first | `PictureDrawingTest` failed in the cloud before the code (run on `4296b0321`); `run-paintroundtrip.sh` and `AddImageTest` failed locally first; the page check fails on `02be7c78e` |
| Cloud tests | jb-androidkit 1474/0, jb-android 738/0, Studio harness 150/0 (incl. `paintroundtrip`, `addimage`, `english-lint`, `undo-lint`) |
| Cloud emulator | run 47556893006 (script `paint_roundtrip.sh`): Add image row, JoyBrush opens on the frame, robot strokes, Back to Studio, a second picture layer in the same project (undo 1 → 2), Joybot's carry, activity list = lobby + one editor. Before: run 47553540659 on `joy-creator` (no row). Pictures: `tasks/screens/door4-20261205/` |
| Note 9 | **Owed.** The phone was held by other lanes (phone-sweep, then wc-complete) all afternoon of 12-05. APK with this code: cloud run 47556934141 (`476811f43`, same feature as the landed commit). To do under the lock: a project with a video, Add image › Paint on this frame, catch the one-time tip, draw (pen or the owner; adb swipes did not paint on the Note 9 on 11-24), Joybot › Files › Export… › Back to Studio; check it lines up and only one editor is left |

**Not done / limits**
- A project with no video (a blank audio project with a picture) previews square but exports 9:16, so the frame is 9:16 and
  comes back narrower than the canvas. That is Studio's preview and export disagreeing for video-less projects, not this
  path; a follow-up for the Studio lane. With a video the canvas and the export agree.
- The board export icon's Send to Studio (an image/animation board) does not carry the way back; the whole drawing does.
- The one-time "how it goes back" line was not caught in the emulator's pictures (taken a few seconds late).

## 12-06 resume note: video-less preview vs export shape
Branch `claude/studio-fixes-20261206` (pushed, NOT landed; thread "Fix the open Studio bugs", 12-06, wrapped up early to save credits).
- ✅ built, not checked on a screen: a project with no film (only the black spacer) previews 9:16 like its export (`model/NoFilmCanvas`, used by `FaditorEditorActivity.resolveCanvasAspect` and `ExportManager.inferSourceDims`; the preview used to measure the 16x16 spacer and draw a square). Test `run-nofilmcanvas.sh` (failed before). Not changed: an image-only project with real photos still exports 1080x1920 while the preview takes the photo's shape (worth a look). Owed: emulator/Note 9 look, then land.

## 12-10 DR4-c and DR4-d proven (front door + files lane)
- DR4-c: `tools/cloud/emulator/scripts/sharein_real_drawing.sh` has Joy Brush make and save a drawing, gives a copy a new drawing id (the same id is kept but not listed, by design), shares it in as another app would, and opens it: filed as `Shared dino.joybrush`, listed, Joy Brush opened that drawing (its log: "library name ... : Shared dino"), no crash. Run 48699673873.
- DR4-d: `tools/cloud/emulator/scripts/nofilm_export.sh` exports a two-photo project (1600x1000 orange, then 900x1600 teal, canvas original): the orange area on the preview measures 1.600, the exported file is 1600x1000. Run 48701531949. The 12-09 fix (`inferSourceDims` -> `NoFilmCanvas.fitPicture`) holds.

## 12-09 DR4-c share-in for drawings and looks, DR4-d film-less preview (branch `claude/sharein-looks-20261209`)
**DR4-c, what the owner gets.** Sharing into Joy Creator from any app now also takes:
- a `.joybrush` drawing: filed at the top of the Joy Creator folder under a readable name (where Joy Brush keeps its own
  copies), put on Joy Brush's list at once (`DrawingLibrary.syncFromFolder`), button **Open in Joy Brush** (the Library's own
  opener). A copy Joy Brush will not list (the same drawing id as one already listed, or not a readable drawing) stays in the
  folder and says so.
- a look (`.vis.json`, `.text.json`, `.grade.json`, `.caption.json`, `.waveform.json`, `.vispart.json`, `.cube`): filed in
  `Supplies/Looks/` (the Supplies folder if the user renamed it); **Open in VisLab / TextLab** for the first two; the others say
  "find it in your Library under Supplies".
- a `.joypack`: `PackOpenActivity` already took SEND with its own filter; because Share now also lists octet-stream/zip, a pack
  shared to Joy Creator is handed straight on to the pack screen (nothing filed).
- anything else that is not a picture, clip or sound (a PDF, a stray zip) is refused in plain words; pictures, clips and sounds
  behave exactly as before (a mixed share is sorted file by file).
Rules live in `studiokit/.../joyfolder/ShareInRoute.java` (pure); host tests in `tools/joyfolder-tests` (2 new, 34 + 35 pass;
deliberate break `LOOK -> MEDIA` failed `share-in routes` with "expected LOOK but was MEDIA", then restored).
**Not proven:** only on the cloud emulator (script `share_in_files.sh`), not on the Note 9; a drawing shared with a name that has no `.joybrush`
ending is not recognised; `text/plain` shares (a `.cube` some apps label that way) are not offered by the chooser.
**DR4-d.** Emulator look script `nofilm_preview.sh`. Open point read in the code: an image-only project with real photos and
canvas "original" is a REAL mismatch. Preview (`resolveCanvasAspect`) takes the first photo's shape; export
(`ExportManager.inferSourceDims`, second loop) returns 1080x1920 for any image clip and every clip is then letterboxed to it
(and overlays anchor to that 9:16 canvas). Not fixed: export has no still-image size reader (`sourceDisplayDims` is video-only), so the
fix means reading photo size and EXIF in the export and deciding a cap for 4000 px photos: not small, and not provable without an export run.

## 12-09 DR4-b: every hand-off row against the code, and the same board sent twice (branch `claude/dr4b-handoffs-20261209`, no phone)
| Row | Code path | Verdict |
|---|---|---|
| JoyBrush to Studio, new project | `JoyBrushBoardImportActivity.choose` (line 60: no projects, straight in) then `receive` (`StudioLayerOrder.newProject`, canvas clip, overlay, save, reopen check) | confirmed |
| JoyBrush to Studio, into an existing project | `choose` chooser (lines 75-96, Back discards the stage); `receive` lines 214-260: sheet id, `BoardAttachPlan.onExisting` (loop, half canvas); image boards `receiveImage` via `AIChatState.putLayerInsert` (line 138) and the editor's drain (`FaditorEditorActivity` 2877) | confirmed; emulator-proven 11-28 for an image board; the sprite-sheet path was never on a screen |
| The same board twice | was: second send got a fresh sheet id, a second `sheet-<uuid>.png` of identical bytes and a second layer | **wrong, fixed below** (sprite boards); image boards still add a layer each time (see Not fixed) |
| Studio to JoyBrush (Paint on this frame) | `FaditorEditorActivity` 4855-4864 -> `StudioFramePaint.start` -> `StudioReturn.drawingFromFrame`; back: `BoardReturn.target` in `choose` lines 65-74, `JoyBrushActivity.kt` 3886-3900 | confirmed (the 11-24 "nothing flows back" line is stale) |
| Boards to Studio / SpriteLab (board export) | `JoyBrushActivity.kt` 3215-3231 builds the intent, `studio` flag picks `FaditorEditorActivity` or `SpriteSheetEditorActivity` (receiver lines 280-282); sidecar written by `BoardExport.kt` 157 | confirmed in code; the SpriteLab landing was never shown on a screen |
| VisLab looks in Studio's visualiser | `com.fadcam.vislab.studio.StudioVis`, `VisShow`; export side `VisLookGlEffect` | confirmed (present) |
| VisLab effects as Studio effects | `export/VisLookGlEffect`, `VisualizerBlendGlEffect` | confirmed (present) |
| Studio objects drive a VisLab look (R8) | `vislab/studio/VisFollow` (layers follow a Studio object, snaps or keeps offset) | confirmed as code; card said building, VisLab roadmap owns the state |
| SpriteLab sheets inside VisLab looks (R7) | `vislab/studio/StudioPictures` imports `SpriteSheet`, `SpriteSheetRenderer` | present in code, not exercised here |
| Sprite sheets reusable across projects | no library of sheets a project can pick from: a sheet lives in its project's `getSpriteSheets()` | **missing** (ANI-1) |
| Library shows every kind | `ui/library/LibraryClassifier.kindOf`: `CHARACTER` and `SCENE` now map to `AVATARS` (lines 61-62) | confirmed; the 11-24 gap is closed |
| Share-in to any wing | manifest `ShareInActivity` filters: `image/*`, `video/*`, `audio/*` (lines 184-193) plus packs (224-235); `ShareInActivity.sharedUris` 366 | confirmed for pictures, video, sound, packs; **missing** for a shared `.joybrush` drawing or a look file |
| Joybot in every room | not re-read here, see BOT-1 | not checked |

**The double-send finding.** A JoyBrush sprite board's sheet id is the board's own id (`BoardExport.kt` 154-155, `SpritePacker.pack(..., board.id, ...)`). Sending it into an existing project twice: `sheetIdFor` saw the id taken and swapped in a random one, then the receiver wrote a new `sheet-<uuid>.png` (identical bytes) into the project's assets, added a second sheet and a second looping layer on top. So the second send silently piled on: a second copy of the picture, a second layer. (The Joy Creator folder itself is not written by this path: the copy is inside the project's assets. The Fingerprint dedupe lives in the folder code and was not wired here.)
**Fix (smallest):** `BoardAttachPlan.onSend` decides from the board id and `Fingerprint.of` of the picture: same id and same bytes = `UNCHANGED` (no file written, no sheet or layer added, the room lands on the layer already there; a layer the person deleted is re-made); same id, changed bytes = `UPDATE` (the sheet is replaced where it is, its layers stay and restart at the first preset); any other id = new, as before. The receiver (`JoyBrushBoardImportActivity` `receive`, plus `printOf` and `resetTracks`) uses it. No question is asked: a re-send never makes a second copy; to have two, duplicate the layer in Studio.
**Test:** `tools/jvm-harness/BoardAttachPlanTest.java` via `run-boardattach.sh`. Failed first with the old behaviour behind the new call (18 passed, 3 failed: same picture, changed picture, unreadable held picture); with the fix 21 passed, 0 failed.
**Not fixed / unproven:** (1) a plain image board (the "Drawing" bubble path, `receiveImage`) has no board id: sent twice it still adds a second picture layer and a second file, because the picture goes through the editor's own "Image as new layer"; the dedupe needs a fingerprint check in that editor insert (`FaditorEditorActivity` ~2877), left for a follow-up. (2) the receiver edit is not compiled or run on a device from this session (the PC was too loaded; the change relies on the existing `studiokit` Fingerprint). (3) an UPDATE leaves the old picture file in the project's assets (it is different content, and an editor underneath could still undo to it). (4) no emulator script: the emulator cannot draw a sprite board (robot strokes do not paint), and `send_to_studio.sh` only reaches an image board, which takes the unfixed path.

## 12-09 late: DR4-b plain pictures (project lead)
The hand-off path (AIChatState.takeLayerInserts in FaditorEditorActivity) now asks SamePicture first: a picture with the same bytes as an existing picture layer selects that layer and says so, no second layer or file. Add > Image by hand unchanged. run-samepicture.sh 7/7, fail-first by a break; debug build 48456520971; Studio suite 218 (only the Avatar lane's avatar-face fails, from f8d7e2b2d). Owed after the rush: send the same board twice on a phone.
