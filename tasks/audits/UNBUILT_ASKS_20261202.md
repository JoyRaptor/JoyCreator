# Unbuilt owner asks, checked against the code (job 07, written 2026-12-03 for the owner's 12-02 request)

His words (12-02): "We really need to catch up on a lot of the nooks and crannies of UI features that have not been built out
yet, and features that I had talked about that haven't gotten done yet. Really go through with a fine-tooth comb ... Only then can
we start polishing."

**How this was made.** Four read-only passes (by room group) walked the roadmaps, job cards, STATE, audits, owner decisions and
design pages, then grepped today's code (branch HEAD `4eddaab36`) for each item. Nothing was built, run or phone-tested. States:
**built-visible**, **built-hidden-or-unreachable**, **half-built**, **not-built**. Where a row says "card only" or "not re-grepped"
the state comes from a document, not the code: treat it as unverified. The launch hide list
(`app/src/main/assets/launch/hidden_features.json`) is empty, so nothing built is hidden by the launch switch.
Known weak spots: a few rows were judged from one grep (Avatar brows and jaw); the Library "won't open" cause is a reading of the
code, not proven. One TextLab row was wrong on the first pass (it searched only `app/`, not `studiokit/`) and was corrected.

## Rooms in this file
1. Studio, 2. Capture/recorder, 3. JoyBrush, 4. SpriteLab, 5. VisLab, 6. TextLab, 7. Avatar, 8. Library/lobby/settings, 9. Joybot.
(The tables below come from the four passes; their own short headings are kept.)

---

### Unbuilt asks: Studio and Capture/recorder (read-only audit, 2026-12-03)

Checked against the code on branch `cloud-job/07-unbuilt-owner-asks-audit-47025528723` (HEAD `4eddaab36`). Nothing was edited except this file.
States: **built-visible**, **built-hidden-or-unreachable**, **half-built**, **not-built**.
Sources are short names for files under `tasks/` (cards in `tasks/jobs/`, audits in `tasks/audits/`, 12-02 reports in `tasks/cloud-jobs/`).
Note: the cloud-job commit `63c20ad78` added only the job cards 04-07. No code for jobs 04, 05 or 06 has landed.
Hide list (`app/src/main/assets/launch/hidden_features.json`) is empty, so nothing built is hidden by the launch switch.
Where a row says "not re-grepped" the state comes from the card or audit only.

## 1. Studio (app/src/main/java/com/fadcam/ui/faditor)

| What he asked (source) | State | Evidence | Size | Phone check |
|---|---|---|---|---|
| Export a range: from the playhead to the end, or typed times, in the export sheet (12-02 report, cloud-jobs/05) | not-built | `FaditorEditorActivity.showExportConfirmation` (~14491) has only whole project or named regions. No "Range" row, no typed From/To. `ExportSheetParts` has size/quality/name only. `RegionExportPlan` is the only partial-range path | medium | yes |
| See every bookmark and region on the ruler, not only when the playhead sits on one (12-02, cloud-jobs/06) | half-built | `EditorTimelineView.drawBookmarkGlyphs` (~7005) draws every bookmark as a small flag shape, but draws a region band only for the single "active" region (`markerWorkspace.activeRegion()`). Other regions have no band. Names show only in the popup | small | yes |
| Set a region's end while scrubbing; controls must stay reachable and tapping outside must not lose the half-made region (12-02, cloud-jobs/06) | not-built | `TimelineMarksPopup` is a modal `PopupWindow` with `setOutsideTouchable(true)`; the draft In/Out (`draftIn`, `draftOut`) live inside the popup and its label shows only while it is open. No floating "End region here" chip exists | medium | yes |
| Previous / next mark buttons, or tap a flag to jump (12-02, cloud-jobs/06) | built by cloud job 20 run 47240750422 (always-on ◀ ▶ chip, mark names on jump; tapping a ruler flag still opens the list), phone check owed | Tap on a ruler bookmark toggles/opens the popup (`toggleBookmarkNear`, `onOpenMarks`); popup rows seek (`host.seek`). No previous/next mark buttons found (grep) | small | yes |
| Auto-markers: Detect's moments become timeline marks (FOLD-1, SPEC_AUTO_MARKERS) | built-visible | `markers/MomentsReader`, `AutoMarkMapper`, popup button "Moments Detect found" (`TimelineMarksPopup` ~338, `FaditorEditorActivity.addDetectMomentsAsMarks`). Never checked on a phone with a real Detect recording | small | yes |
| Auto-markers: loud moments (not only Detect events), clusters as one chapter region, Joybot "add the moments" idea, automatic option (SPEC_AUTO_MARKERS owner decisions 1-3, SHELL-50) | not-built | `MomentsReader` reads only `ai_event` rows. No audio-loudness source, no clustering, no Joybot idea (grep of `add_moments` finds only the popup) | medium | no |
| Marks: Note 9 checks of finishing a region, loop timing, region export, rename, undo (STU-3 card, STU-C5) | half-built | Built (`markers/**`, commit b3c2b23b0); STU-3 card box "owner has tried it" still unticked | small | yes |
| Path object, text on a path, motion paths, paths as masks (STU-5, STU-G5, ROADMAP queue row 12) | built-hidden-or-unreachable | `model/path/PathItem.ENABLED = false` ("hidden switch"); `PathPlan`, `PathDraw`, `ProjectStorage` plumbing exist; no screen in `tools/` or the editor uses PathItem. Waits on the owner's pick (`design/UI-Path-options.html`) | large | no |
| Time authority: editor and export agree on clip starts and transitions (STU-5, STU-E2, STU-1 notes) | half-built; D10 (gapless seek in the second half of a 2x clip) built by cloud job 20 run 47243246418, phone check owed | Export half and `PreviewClock` built 11-24. Open: the playhead during a transition (D9); the preview does not overlap clips as the export does (STU-1 card ~109) | large | yes |
| Transition pieces carry no volume curve or fade (STU-E3, launch_triage) | not-built | `ExportManager.buildTransitionItem` (~5560) builds no audio processors for the transition piece. Built by cloud job 20 run 47172324545, phone check owed: the piece now follows the clip's volume curve and fades (`VolumeAudioProcessor.forPiece`). | medium | yes |
| Export speed "one tap, fast": one-pass GPU stage (STU-G4, STU-5 card, ROADMAP row 25) | half-built | Measured 1.2x real time on Note 9 (11-24), judged fine for launch; one-pass stage not built | large | yes |
| Everything in one GL compositor, true layer order (STU-7 step 2, owner 11-28) | half-built | `compositor/` exists; ROADMAP row says S1-S4 landed, preview/export agreement still being proven. Owner: "never done before" | large | yes |
| Motion blur: puppets, avatars, filmed video, finish, A/B, help, owner looks (STU-7) | half-built | `motion/card/MotionBlurCard`, `HighFootageExportEffect` used in `ExportManager`; visible (no hide entry). Card steps C5-C7 unticked, owner looks #1 and #2 owed | large | yes |
| A picture for every effect and TextLab generators as effects (STU-6; STATE row ~194 still says "nothing built") | built-visible | Commits d539ac214, 237a3f416, d5bc2d633, 26d530ec8 (12 new effects draw on Note 9); `studiokit/.../fx/FxTextLabDefs`. STATE row is stale. 11 effects still not checked on a clip | small | yes |
| Restyle Studio's ~90 plain dialogs (studio_dialogs_audit, STU-D4) | built-visible | `FaditorEditorActivity` has 0 `new MaterialAlertDialogBuilder` and 95 `StudioDialog` uses; `res/values/styles.xml:178` sets the Studio `materialAlertDialogTheme`. The old audit is out of date | small | no |
| Move-in-time scrubber for sprites, audio and picture-in-picture, not only text (STU-F5, SPEC_OBJECT_TIME_SCRUBBER) | half-built | Only `attachTextOverlayTimeScrub` exists (`FaditorEditorActivity` ~31072); its comment says "v1 slice: TEXT OVERLAYS only", and the push-through toggle is hidden | medium | yes |
| One snapping authority; playhead snaps to keys, clip edges, markers (INBOX "improve snapping", STU-5) | half-built | `SnapAuthority` decides routed snaps (card 11-24, 39 checks). Feel-check on phone owed; playhead snapping to keys and marks not separately proven | small | yes |
| Multi-select fade/trim and playhead rework (STU-F4, S16, S20) | not-built | `LayerRowRenderer` and `EditorTimelineView` have selection code but no multi-select fade/trim; open in launch_triage (not re-grepped further) | medium | yes |
| Luma key and parameter drivers (STU-G7, S10) | luma key built by cloud job 47168737379, phone check owed; parameter drivers not-built | `ChromaKey.MODE_LUMA_*`, Colour/Dark/Bright chips in the Chroma key tab | medium | no |
| Bend on video (picture-in-picture, spine) and mesh bend on sprites/PiP/text/spine (STU-G6, S13) | half-built | `sprite/SpriteMeshDraw` and mesh fields on `TextOverlayItem`/`Clip` exist; bend on text preview passed, export vs preview not compared (STU-1 card ~41). Video bend not built | large | yes |
| Sprite corner pin and transform surface (STU-1) | half-built | Corner drag registers and undoes ("Distort sprite") but the visual result is unproven | small | yes |
| Audio ducking with a real voice lane; fade-in readout showing 24.41 s (STU-1) | half-built | Reachable only with a voice lane; later notes say it was driven with a spoken test file. The readout oddity was never confirmed | small | yes |
| Struck words and cut silences really leave playback and export (STU-B3) | built-visible | STATE row ~256, built 11-15 after the owner's ruling. The five checks from the 11-10 landing (STU-B1) are still owed on a phone | small | yes |
| Transitions: owner places every type and looks for black frames (STU-C4, STU-1) | half-built | Test projects made; only Radial confirmed on reopen; other types between different clips not checked | small | yes |
| Sweep leftovers: caption motion, caption eye/outline, Invert on images, Puppet tab clip, sprite Lanes pills, audio envelope (STU-4, queue job 17) | half-built | Fixed in code (commits 99f8b3ad5, 3422a7a5a, d95fc897c); on-phone re-check never done (card boxes unticked) | small | yes |
| Sprite warp net looks detached from the sprite (owner 10-15, STU-4) | not-built | Open box on the STU-4 card; no fix commit found | small | yes |
| Drawer helper duplicates and picker/popover look (STU-4, studio_tools_audit, STU-D5) | half-built | Same-pixel ones done (8048674a6); the rest change the look and wait on the owner's taste. Colour picker hex wrap: owner said do not touch | small | no |
| Hover labels on every Studio button (owner rule, STU-D1, HOVER-1) | half-built | `util/HoverLabels` and the sweep landed 11-23; Avatar buttons and a phone hover check owed | medium | yes. Colour swatches in Marks and the recorder annotation palette named by cloud job 20 run 47241119861, phone check owed. |
| Double-tap closes every drawer; one slider row everywhere (STU-F2, S11) | double-tap half built by cloud job 20 run 47184226783, phone check owed (text, sprite, visualizer, adjustment already closed; captions now do; audio and PiP keep their own toggles); one slider row not built | Open in launch_triage; rule in `layers/DrawerToggle` | medium | yes |
| Studio top bar into the play row on tablet and sideways phone (UI-TOPBAR, owner direction 4) | built-visible | Built 11-28, emulator-checked; Note 9 sideways look owed; drawers starting at the screen top on tablet unchecked | small | yes |
| Wide-screen Studio: drawer as a side panel beside the preview; Joybot chat as a panel (TAB-1, K7) | half-built | Drawer side panel built by TAB-1; Joybot chat panel (360 dp, right) not built (TAB-1 card ~116). Owner has not picked the wide designs | medium | yes |
| Per-word caption styling, save-as-preset everywhere, low-bandwidth Baseline export, export failure report (STU-G8 wish list) | not-built (export failure report built by cloud job 20 run 47240217758, phone check owed: the failure dialog's Details/Copy now gives a plain report; the other three stay open) | No per-word style class found (grep); wish list only | large | no |
| Studio to JoyBrush: edit a frame or picture as a drawing, with a way back (SHELL-24, JBX-21) | not-built | No "edit in JoyBrush" entry in `ui/faditor` (grep). Only one-way Send to Studio exists | large | yes |
| Send to Studio into an existing project (DOOR-4, queue job 16) | built-visible | On joy-creator (8b238c428); card says the owner should try it (adb strokes leave no mark) | small | yes |
| One persistent live strip for recording / export / AI / transcribe that survives leaving the editor (SHELL-20) | not-built | No LiveStrip class (grep). Export has its own `ExportProgressStripeView` only | large | yes |
| Joybot: a chat visit with several parked steps marks only the top step; "edits against a revision" (STU-B5, BOT-A17, BOT-3, queue 22) | not-built | Design on the BOT-3 card, no code; triage cites `ChatAssistantActivity` ~3833 | large | yes |
| Name layers: drawer rename, chips, missing-file text (BOT-4, queue 24) | built by cloud job 47168416594, phone check owed | Timeline bars show item names (`ItemLabel`); drawer rename and chips left (per card, not re-grepped) | small | yes |
| Getting images in: Generate / Paste / Files from one "Add image"; Share to Joy Creator (INBOX 09-24 item 1) | half-built | Manifest has `ACTION_SEND` handlers and `joyfolder/studio/ShareInActivity`; slides/AI generation exists; no Paste route found in `AddAssetBottomSheet` | medium | yes |
| Name layers: drawer rename, chips, missing-file text (BOT-4, queue 24) | half-built | Timeline bars show item names (`ItemLabel`); drawer rename and chips left (per card, not re-grepped) | small | yes |
| Getting images in: Generate / Paste / Files from one "Add image"; Share to Joy Creator (INBOX 09-24 item 1) | built by cloud job 20 run 47178160850 (Studio Add > Paste picture), phone check owed | Manifest has `ACTION_SEND` handlers and `joyfolder/studio/ShareInActivity`; slides/AI generation exists; no Paste route found in `AddAssetBottomSheet` | medium | yes |
| Length-change picks: what happens to layers above when a transition or trim changes length (OWNER_TEST_LIST 11-28) | not-built | Owner decision page only; no code | medium | no |

## 2. Capture / recorder (fadrec, recording, remote, FOLD-1)

| What he asked (source) | State | Evidence | Size | Phone check |
|---|---|---|---|---|
| Screen recording must rotate with the phone, with no forced setting (12-02, cloud-jobs/04) | not-built | `ScreenRecordingService` (~531) reads the saved orientation preference once at start and sizes the encoder; no `onConfigurationChanged`, no rotation handling or virtual-display resize | medium | yes |
| No squash: recorded size follows the screen, and the camera bubble keeps its aspect (crop, never stretch) (12-02, cloud-jobs/04) | not-built | Same lines: forcing "landscape" swaps encoder width and height whatever the screen is, which stretches a portrait screen. No pure size class or test exists | medium | yes |
| Ask the Android screen-capture consent once per session, not on every Record (12-02, cloud-jobs/04) | not-built | `FadRecHomeFragment.requestScreenCapturePermission` (~1258) calls `createScreenCaptureIntent()` on every start; `ScreenRecordingService` (~473) stops and nulls the projection when a take ends; nothing keeps the grant between takes | medium | yes |
| Home recorder landscape in the house layout (UI-1, SHELL-07) | built-visible | `res/layout-land/fragment_home.xml` exists; STATE row (~732) says the landscape Home recorder is in house look 11-15. The UI-1 card box is stale | small | yes |
| Story Board: pin, tag and sequence clips and notes, hand a rough cut to Studio (FOLD-1, SHELL-52, ROADMAP queue row 3) | not-built | Only the old gallery `forensics/ui/ForensicsGalleryFragment`, renamed in words ("Story Board is clear"); no sequencing, no hand-off to Studio | large | yes |
| Multi-camera: front and back at once; a remote phone as another angle; becomes Studio layers (FOLD-1, SHELL-53) | half-built | `dualcam/` package (front+back picture-in-picture) exists; STATE: device state unknown. No remote-phone angle and no Studio-layer import (no `dualcam` reference in `ui/faditor`) | large | yes |
| Dual-stream (screen plus webcam file): webcam rolls over on long recordings, linked badge, trim/split mirroring (FOLD-1, FUTURE_PLANS C1, SHELL-54) | half-built | `fadrec/encoding/WebcamEncoderPipeline` javadoc: rollover "intentionally NOT implemented"; the screen service does roll over (`ScreenRecordingService` ~596) | medium | yes |
| Smart Detection restyle and motion/noise-triggered capture as a Capture mode (FOLD-1, SHELL-51) | half-built | Pass 1 colours done (847fa3c49, 3ae7cb152, 41bd48941). `motion/domain` (detectors, policy, trigger mode) exists in FadCam form; no Capture-mode entry found; evidence-board decor needs a design page | large | yes |
| Remote Studio: watch and control from a browser, restyled, locked by pairing code (FOLD-1, SHELL-49) | built-visible | Restyled and locked 11-15 (proven on the test Fold); `strings_remote.xml`. A remote phone as second camera is not built (see multi-camera) | small | yes |
| Annotation on screen recordings becomes a JoyBrush layer (FOLD-1, ROADMAP queue row 24) | not-built | `fadrec/ui/AnnotationService` is still the FadCam-form tool (strings moved 11-24); no JoyBrush layer link found | large | no |
| Joybot starts/stops screen recording and drives the webcam bubble (BOT-A29, BOT-4) | half-built | Report, pause, resume, stop done (`CaptureRules.decideScreen`); start is blocked by Android's consent dialog by design; webcam bubble not built | medium | yes |
| Rebuild the recorder on Joy Creator code: Home recorder, service, Records, players (SHELL-56) | not-built | `fadrec/` and `ui/home` are still FadCam code; XL, not scheduled | large | no |
| Capture / recorder tablet layout (SHELL-61, TAB-1) | not-built | Triage note: "Capture / recorder tablet layout not found"; only the landscape `fragment_home.xml` | medium | yes |
| No leftover "FadCam" or "FadRec" text; Menu switch with overlay permission revoked (UI-1) | half-built | Most strings moved (FREE-1/2, L18 batches); the UI-1 card still lists the Menu-switch check, the "Camera" label and chip colours as owner calls | small | yes |
| Recording on a nearly full disk stops safely (SHELL-31) | half-built | Triage says done (STATE 11-12/15), but no free-space check (`StatFs`, `getUsableSpace`) was found in `fadrec/` or the camera recording services; proof exists only on the STATE row | small | yes |
| Retire `AvatarToggleView` and its eye-colour preference (UI-1) | not-built | UI-1 card unticked; not re-grepped | small | no |

## The five things the owner hits in everyday use

1. Screen recording with the front camera held sideways: no rotation, a squashed face, and Android's "start casting?" question on every Record (Capture rows 1-3).
2. Exporting a range from the playhead to the end: the export sheet only does the whole project or named regions (Studio row 1).
3. Dropping a start flag, scrubbing, and being unable to reach "set end"; only the active region shows as a band on the ruler (Studio rows 2-4).
4. Moving sprites, sound and picture-in-picture in time by dragging: only text can be moved that way (Studio time-scrubber row).
5. Sending a frame back to JoyBrush, and having no single strip that shows a running export or recording once he leaves the editor (Studio JoyBrush and live-strip rows).

---

### Unbuilt owner asks: JoyBrush and SpriteLab (audit for job 07, read-only, 2026-12-03)

Checked against the source at HEAD `4eddaab36` (branch `cloud-job/07-...`). "Phone check" means a person or agent must see it on the phone; nothing here was run. States: built-visible / built-hidden-or-unreachable / half-built / not-built.

## 1. JoyBrush (paint and animate)

| # | What he asked (source) | State | Evidence | Size | Phone check |
|---|---|---|---|---|---|
| 1 | Pencil shading must not blank squares; a long dry-media session must stay bounded (cloud job 01, `tasks/cloud-jobs/01-pencil-tiles-lost.md`) | half-built: part B fixed on an unmerged branch; part A (duplicate texture owner crash) not found | Commits `611a106e8`, `c981bebe7` exist only on `origin/cloud-job/01-pencil-tiles-lost-47023082113`, not on HEAD. Its result note says the crash cause is unproven. `UndoLog.kt` check still stands as the safety net | medium | yes (15 min of shading on the Note 9) |
| 2 | "Make editable lines" should remove the paint and add lines as ONE undo step (job 03; `CONCEPTS_LINE_PARITY_20261127.md`) | not-built (first landing only: lines go on top, paint stays) | `SelectController.kt:460,516` only adds lines; no cloud-job 03 branch exists; the 11-28 owner test list says "removing it in the same step is next week" | medium | yes |
| 3 | Select on paint: move, copy, delete, flip, fade outside, clip (SEL-PHASE-B; `specs/SELECT_PIXELS_20261114.md`) | not-built (design only) | `CanvasSelectionHost.kt:496` `liftPixels` returns null; `SelectTool.kt:781` toasts "Paint can't be moved or edited yet. Only lines can." | large | yes |
| 4 | Outside-selection fade (SEL-C3) | not-built | Blocked on a compositor hook per roadmap; no hook in source | large | yes |
| 5 | Lines over realistic paint, and Smudge splitting a line (K26, SLICE-SMUDGE) | not-built | Roadmap rows BLOCKED; only a pure planner exists | large | yes |
| 6 | Tap-fill (paint bucket) | built (job 20) | Fill pen exists; no tap-fill dispatch in `joybrush-android` (no `FloodFill`/tap-fill reference). FILL_TOOLS audit 11-24 says core only | medium | yes. **Built by cloud job 20 run 47176773743, phone check owed:** strip bucket button, `TapFillRaster`, `TapFillTool`, `JbCanvasView.tapFill`. |
| 7 | Moving the symmetry line should be one Undo step (JBX-04) | not-built | `chrome/GuideOverlayView.kt` has no undo hook; roadmap L5 still lists it | small | yes |
| 8 | Zoom readout while pinching with a way back to 100% (JBX-07) | built by cloud job 47165768996, phone check owed (ZoomReadoutView) | No `ZoomReadoutView` anywhere in `joybrush-android` or androidkit | small | yes |
| 9 | Export: SVG for editable-line drawings; PSD; JPEG/WebP (JBX-19/20) | not-built | No SVG or PSD reference in `JoyBrushActivity.kt`; the SVG writer exists only in core. Roadmap EXPORT-FORMATS: "PSD and SVG have no screen" | medium | yes | **SVG half built by cloud job 47176455720, phone check owed** (Export menu "Export as SVG"); **JPEG and WebP built by cloud job 47182622281, phone check owed** (Export menu); PSD still open.
| 10 | Bring in brushes from packs (PACK-1, JBX-48; BRUSH-IMPORT step 4) | not-built | No `PackShelf` use in `joybrush-android` | medium | yes. Built by cloud job 20 run 47239928152, phone check owed. |
| 11 | Import brushes: Krita speed response, Memileo packs, a Procreate file; Joybot help text (BRUSH-IMPORT steps 5-6) | half-built | `library/BrushImportFlow.kt` and the drawer "Import..." row are built and seen on the Note 9; fast strokes vanish for some Krita presets; help mapping still open on the card | medium | yes |
| 12 | One brush editor for every brush (BRUSH-UI §L mockup) | built-visible, owner look owed | 11-27/28 build, Note 9 after-shots at `tasks/screens/brush-editor-20261127/`. Old lines saying "Unibrush has no Clear/Test" are stale (built in step 5). Still owed: a real S Pen comparison of picture-tip stage strokes; card's "done when" boxes are unticked | small | yes |
| 13 | Hover outline under a hovering pen (OIL-KNIFE; JBX-08) | half-built (built, never seen working) | `HoverOutlineView` is installed; agents cannot inject a pen hover, so the lean direction is unchecked | small | yes |
| 14 | Proto Pencil 2: light press stays grey, firm press goes black | built-visible, owner verdict owed | `MediaSpec.kt:141` has it; retuned 11-28; on the 11-28 test list | small | yes |
| 15 | Oil: paint squeezed up at stroke sides and heaped ahead (OIL-KNIFE ledger E2); Palette knife 1 | not-built | Card item 1 "[~] still open"; only the soft passage and colour pull are built | large | yes |
| 16 | Palette knife 3, varied hairs: owner tries them and rules (JBX-38, card item 5) | half-built | Built 11-11/11-13, "not owner-tried"; card item 5 unticked; the owner parked the knife on 11-11 | medium | yes |
| 17 | S Pen side button: switch lay and scrape, or swap colour pair (JBX-39) | not-built (decision) | OIL-KNIFE "Brainstorm" note only; no code | small | yes |
| 18 | Big brushes much faster: 512 px oil, cold first stroke, water flush, half-resolution sim (MEDIA-SPEED; JBX-34) | half-built | MEDIA-SPEED card items 2-5 unticked; roadmap says big oil is about 4-8x faster, owner look at turns owed | large | yes |
| 19 | Water about 20x faster (WATER_SPEED steps 1-3, JBX-33) | not-built | ATLAS-SOLID card lines 649-655 unticked; only the Fast/Detailed switch shipped | large | yes |
| 20 | Never refuse for room: owner paints a long session on Note 9 and Note 20 with no refusal (ATLAS-SOLID) | half-built | Built 11-10; owner test boxes at card lines 15, 644, 654 unticked; streaming saves still half built (a save holds every byte at once), so the memory cap stays | large | yes |
| 21 | Watercolour on a rough page: tile boundary where set paint meets live thick paint; grainy-preset look; wet-sheet memory (ATLAS-SOLID lines 651, 664, 581) | half-built | Not seen failing; owner's eye owed; 218 MB on Detailed unmeasured on Note 20 | medium | yes |
| 22 | Paper: pick texture sizes, GPU borrower/seam/save checks, owner evaluation of the 45 papers (JB-PAPER-RES; JBX-44) | half-built | Card: sizes measured, "owner picks owed", the 45-paper build is no longer on the phone | large | yes |
| 23 | Live tween playback and export: GPU rendering, controls, resource lifetime (TWEEN-LIVE, JBX-28) | not-built (live side) | Core tween code exists and board export is refused before cache; no live tween consumer in `joybrush-android` or androidkit main | large | yes |
| 24 | Unibrush: context loss and recovery, replacement-failure safety, Note 20 (L6, JBX-41) | not-built | Roadmap UNIBRUSH row "Open: context loss, Note 20" | medium | yes |
| 25 | Vector watercolour finish: cold first stroke, fade matrix, grainy look, width redo not pixel exact (WC-COMPLETE) | half-built | Roadmap L9: 11-14 Note 9 pass with those named gaps | medium | yes |
| 26 | Open... in JoyBrush brings a file in as a new drawing; thumbnails use paper and last view (L4, JBX-15/16) | built-visible (old docs stale for Open) | `JoyBrushActivity.kt` More menu: "Open... ... as a new drawing; this one stays". Paper and last-view thumbnails not confirmed; job 14 (premium previews) just landed | small | yes |
| 27 | Placed reference pictures with editable stroke overlays; Edit original vs Drop to canvas; Joybot region prompts (INBOX 10-14; JBX/BOT-A32) | not-built | No placed-image class in `joybrush-android`; roadmap calls it a follow-on brief | large | yes |
| 28 | Edit a Studio frame or picture as a drawing (JBX-21, SHELL-24) | not-built | Roadmap/audit: "nothing flows back" | large | yes |
| 29 | Tuft tuning screen from the owner's main folder (JBX-46) | not-built | No `TuftTuning*` file in `joybrush-android/src/main`; orphan never landed | small | no |
| 30 | Paint on a paint layer automatically when an ink layer or mask is selected (JBX-31) | not-built | Audit row; A3/A5 refusals were softened but this auto-redirect not found | medium | yes. Built by cloud job 20 run 47176811839 (mask half; an ink layer cannot exist in a current file), phone check owed: oil/pencil/watercolour with a mask selected paints the layer and says so. |
| 31 | Symmetry: shape every copy of tapered/dashed strokes; tuft and fill symmetry (JBX-22); scatter, 30-copy speed, pen tilt checks (JBX-23) | half-built | Roadmap SYMMETRY row; plain-paint copies only for those cases | medium | yes |
| 32 | Boards, Tile, Sprite boards, animation clips and frame duplication owner acceptance (JBX-24/26/43) | half-built | Roadmap CLIPS: "owner acceptance owed"; FRAME-DUP captured and joint cases not done | large | yes |
| 33 | JoyBrush puppet and character boards (JB-7.01 to 7.04; AN-20) | not-built | Draft specs only; no `puppetBoard` or `characterBoard` code | large | yes |
| 34 | Icons: build the owner's picked set as vector drawables (ICON-1) | not-built | Options page built 11-15; "Owed: his picks"; card line 49 unticked | medium | yes |
| 35 | Annotation (screen capture) becomes a JoyBrush layer; a JoyBrush text tool (FUTURE C4; TX-15) | not-built | No text tool in `joybrush-android/src/main` | large | yes |

## 2. SpriteLab (sprites, puppets, SpriteLab, ANI-1)

| # | What he asked (source) | State | Evidence | Size | Phone check |
|---|---|---|---|---|---|
| 1 | A lone Dangle pin on a tail tip should swing and settle (cloud job 02) | not-built | `puppet/PuppetDangleBake.java:34-35` skips a dangle pin with no bone on purpose; no job 02 branch; 11-28 test list says "doesn't swing yet" | medium | yes |
| 2 | Puppet basics proven on a phone: pins, key, live take, tape drags, bone tap, rotated-picture pins (ANI-1; AN-06) | half-built | Tablet and Note 9 passes 11-13/14 saw pose and take; tape drags, bone tap, per-pin easing never run; the 11-28 collapse fix needs a phone re-check | medium | yes |
| 3 | Puppet drawer covers the picture on a tablet in landscape (ANI-1 11-14 finding) | not-built (noted, not fixed) | Card: "Usability finding, not fixed" | small | yes |
| 4 | Timeline grab bar, overlapping corner widget, "Everything" chip (finish ledger C1-C3) | not-built | Ledger C1-C3 still open; C2 waits for the owner's screenshot | small | yes |
| 5 | Face and voice drivers for a picture rig (ledger C4) | not-built | Its own spec; half-built only in `avatar/` | large | yes |
| 6 | Sprite "three missing doors": saved animations as chips, cell names on chips and tape, a sheet library across projects (ANI-1) | half-built | Cell names and tags are stored; `SpritePalettePanel.onPresetChipTapped` exists; no sheet-library class anywhere in `app/src/main`; ANI-1 line 31 unticked | medium | yes |
| 7 | Sprites in Add asset, the owner thought sprites were lost (FUTURE A1) | built-visible (old list stale) | `AddAssetBottomSheet.java:196` has the Sprite row | small | no |
| 8 | Sprite warp net looks detached from the sprite (owner 10-15; STU-4) | half-built | Open on ANI-1 card line 33; corner-pin and bend dragging never checked beyond the 11-13 partial pass | small | yes |
| 9 | Keyboard shortcuts in the sprite editor (arrows, Shift x10, Space, Delete, undo) (SPRITELAB_PARITY) | built by cloud job 47167151461, phone check owed | No `onKeyDown` or `KeyEvent` in `ui/faditor/sprite/` | small | no |
| 10 | Preview zoom and a Fit-preview button | built by cloud job 47170314598, phone check owed | `PreviewZoom` + zoom row under the Play preview (`SpriteSheetEditorActivity.addZoomControls`) | small | yes |
| 11 | Sources rail: grey out or restore each merged sheet; range select on chips | built by cloud job 20 run 47240435351 (All / None chips, press-and-hold range on the Bake rail, `SourceRail`), phone check owed | Each sheet chip already lit or greyed the sheet; range select and All/None were missing | medium | yes |
| 12 | Bulk Name "from clips" and "copy to other sheets" | built by cloud job 47169355981, phone check owed | Only "base + number" bulk tools in `SpriteSheetEditorActivity.java:2000` area | small | yes |
| 13 | Key-colour picker samples the wrong pixel after a reorder (FUTURE A5) | built (`SpritePick`, commit 8bb9a6b8c; row was stale, checked 12-04) | Code at `SpriteSheetEditorActivity.java:4225-4387` was not re-read for the bug; no fix commit found | small | yes |
| 14 | GIF/WebP preview per clip, onion anchor ghost, sheet from video (FUTURE A3, AN-11) | not-built | No sampler or GIF/WebP preview in `ui/faditor/sprite/` | large | yes |
| 15 | Onion-skin colour per side, sheet pinch-zoom, bake columns and padding pills | built-visible (old list says unconfirmed) | `onionPastColour` and `onionFutureColour` in the activity; `ScaleGestureDetector` in `SpriteGridEditorView.java:164`. Bake pills not confirmed | small | yes |
| 16 | Bend and corner pin on sprites, dragged on a phone (AN-09; STATE) | half-built | Bend drag seen 11-13; yellow corner-pin squares, preview equals export, and edge-start drag not checked | small | yes |
| 17 | Puppet/mesh bend on PiP, text and the spine (FUTURE S13) | not-built | STATE marks the bend row 🔵 | large | yes |
| 18 | Per-key easing override for puppets, only if the fit guesses wrong (FUTURE A8) | not-built | No code; owner-gated | small | no |

## What the owner hits in everyday use
1. Long pencil shading in JoyBrush can still blank squares on the Note 20; the fix for the memory limit sits on an unmerged branch.
2. Make editable lines leaves the old paint under the new lines, so one Undo does not give a clean replace.
3. Paint (not lines) still cannot be selected, moved or deleted; the app says so in a toast.
4. A Dangle pin on a tail tip does nothing in a live take, and the puppet drawer covers the picture on a tablet.
5. SpriteLab on the phone lacks preview zoom, keyboard shortcuts, the Sources rail and a cross-project sheet library.

---

### Unbuilt parts: VisLab, TextLab, Avatar Studio (audit, 2026-12-03)

Read-only audit for job 07. Checked against the tree at `4eddaab36` (branch `cloud-job/07-...`, Avatar room last touched `d61d19dc6`).
States: built-visible / built-hidden-or-unreachable / half-built / not-built. "Agent phone-tested" in the old lists is not the owner's sign-off.
Sizes: small / medium / large. Most Avatar row numbers are `tasks/avatar/PARITY.md` rows. Cloud jobs 08-12 (owner 12-02) are the open work orders for most Avatar rows; they have not landed any commits yet (`git log` shows no Avatar commit after the 11-29 look commits).

## 1. VisLab (music visualiser)

| What he asked (source) | State | Evidence | Size | Phone check |
|---|---|---|---|---|
| Sign off R1-R16 by trying them; judge the room's backdrop glow (`VISLAB_ROADMAP.md`, remaining_work VL-11) | not-built (owner step) | Every row says "[x] agent phone-tested 10-27/28, owner sign-off pending" | small | yes |
| R1 audit: floating visualiser over a recording, needs his "Start now" tap (`VISLAB_ROADMAP.md` owed row, `VISLAB_TODO.md` line 172) | half-built | `VisOverlayService`, `OverlaySound`, `AnnotationService` exist; R3 (close by X) checked 10-22, R1 never seen | small | yes |
| R2 audit: floating visualiser on Android 12+ (`VISLAB_TODO.md` 173) | not-built (unchecked) | Same files; no Android 12 run on record | small | yes |
| D2: hour-long heat test of the floating visualiser over a game while recording (`VISLAB_TODO.md` 188) | not-built (owner deferred) | Unchecked box; no heat log | medium | yes |
| R9: avatars shown inside a look, on the phone (`VISLAB_ROADMAP.md`, VL-04) | half-built | `vislab/studio/StudioArt.java` and `VisRenderer` mention avatar; never tried with a performed take | small | yes |
| A look's own key knobs, 3-4 per look family (`VISLAB_TODO.md` ~153 "Still owed") | half-built | Music-link strength and per-look links exist; the short "key knobs" list per family is not there | medium | yes |
| Element packs with new shader pieces, `vis-element` (`PACK-1`, `VISLAB_TODO.md` 196, VL-09) | not-built | No `vis-element` string anywhere in `app/src/main/java`. Packs read looks and parts only (`vislab/room/PackLooks.java`) | large | yes |
| Emitter (sparks off a logo or words) as a VisLab layer (`TEXT-1` spec, VL-10) | not-built | No `tl-particles` or emitter element in `assets/vislab/types.json` or Java | large | yes |
| Studio's per-letter text animations offered as VisLab letter styles (FUTURE_PLANS V3, VL-08) | not-built | VisLab keeps its own six letter styles only | medium | yes |
| VisLab V2: stop the GPU-to-CPU-to-GPU copy per frame inside Studio (`VISLAB_REVIEW_V1_V5_20261101.md`, VL-06) | not-built (measured only) | Step 1 (reuse one bitmap) not built; words in a look still cost about 5 ms a frame | medium | yes |
| V3 and V4 speed fixes tried on a phone; forced timeout and Cancel re-forced after the merge (`VISLAB_ROADMAP.md` V1-V5 row) | half-built | Code landed 11-13; speed of V3/V4 never measured on a phone | small | yes |
| A look that cannot be read should show the same fallback in preview and export, or a plain notice (VL-01) | built by cloud job 20 (slot 1, queue 11), phone check owed: both already fell back to classic; the preview now shows a chip saying why (`LookFallback`) | Review doc "seen, not changed"; not on joy-creator | small | yes |
| Close or keep visualiser Studio Tier 3 (custom HTML visualisers, ffmpeg templates) (FUTURE_PLANS S24, VL-13) | not-built (decision) | `tasks/feature-visualizer-studio-spec.md` only | small | no |
| Play-all sprite sheet check: pick a real sheet, each Play mode, reopen, Studio export (`VISLAB_ROADMAP.md` ~109) | half-built | Built; "phone test owed" line still there | small | yes |
| R10 Echo trails: known limit that other effects around a cut still render per clip (`VISLAB_ROADMAP.md` R10) | half-built | Fixed for echo 11-15 (`fx/SharedFxHistory`); no owner try | small | yes |

## 2. TextLab (film-poster text looks, packs)

| What he asked (source) | State | Evidence | Size | Phone check |
|---|---|---|---|---|
| Owner's verdict on the heroes and the lifted looks: Rusted, Crystal Ice, Phantom, Dust, Water drips; next level for Liquid Chrome, Diamond, Retro Pop, Hologram (`TEXTLAB_ROADMAP.md` T12, `TEXT-1`, TX-10) | half-built | 42 looks in `assets/textlab/looks`; his verdicts "owed" on the card | large | yes |
| "Looks that would sit on a Hollywood poster": fire toward the photograph, water with splashes (`TEXT-1` What is left) | half-built | Fire and water exist, card says "good stylised fire, not yet the photograph" | large | yes |
| Studio: sliders for a title's look (TX-01) | half-built | `textlab/TextLookRow.java` has progress and light only; knobs are edited by "Edit in TextLab" round trip. TextLab roadmap T3 says Look row with FX, bend, pin; per-knob sliders in Studio not there | medium | yes |
| Titles that wear a look use the look's font and colour, not the title's own bold/colour (`TEXT-1` What is left) | half-built | Still how it works; the look decides | small | yes |
| An FX'd title bends in export (`TEXT-1`: "an FX'd title never bends in export") | built by cloud job 20 run 47175271823, phone check owed | Listed under Wider; `TextFxGlEffect` handles the effect, bend not carried | medium | yes |
| Bundle open-licence display fonts (TX-11) | half-built | `assets/textlab/fonts` has Bebas Neue, Cinzel, Orbitron, Pacifico, Racing Sans One (OFL files); the card still says "needs his yes" for a larger list | small | no |
| Own font file in the room | built-visible | `TlFonts`, roadmap T7 (Supplies/Fonts); not owner-tried | small | yes |
| Hand-drawn ink (a JoyBrush drawing) as the letter (`TEXT-1`, T15) | not-built | No ink/piece code in `textlab/` | large | yes |
| A JoyBrush text tool so looks have somewhere to go (TX-15) | not-built | JoyBrush has no text tool; card says it is the JoyBrush lead's call | large | yes |
| Weld mode for script faces; vines/fur that grow along letters; material from a photo of a shiny ball (`TEXT-1` later list) | not-built | No `weld` in `textlab/`; no growing elements in `parts.json` | large | yes |
| Packs: pack screen/manager (list, remove, update), pack signing, the shop and paywall, release waves (`PACK-1`, TX-14) | half-built; manager (list, remove with Put back, update wording) built by cloud job 20 run 47175061028, phone check owed; signing and shop remain | `PackInstaller`, `PackOpenActivity` install and show a pack; no manager screen; signing and shop owner decisions | large | yes |
| Packs: JoyBrush brush/paper/palette shelf reading `Supplies/Packs/` (`PACK-1`, TX-13) | not-built | Reader spec only | large | no |
| Pack help-topic mapping (`PACK-1` line 82) | half-built | Roadmap says `textlab_pack` topic named 11-24; STATE row exists | small | no |
| STU-6 stage 1: effect picker as a grid of pictures and a live swatch on every effect card (STU-6, TX-06) | built-visible | `app/.../faditor/tools/FxSwatchViews.java`; commits d539ac214, 237a3f416 are on this branch. Phone look owed | small | yes |
| STU-6 stages 2 and 3: Generate cards and over-video effects (TX-07, TX-08) | built-visible, shaders unproven on a phone | `studiokit/.../fx/FxTextLabDefs.java` and `FxTextLabDefs2.java` (corrected: the first pass searched only app/src). Note 9 pass and owner look owed | small | yes |
| Name the wing, the Note 20 run, a long run's heat (T18, TX-16) | not-built (owner) | Roadmap "waits on the owner" | small | yes |
| Phone proofs still owed: the 11-15 audit fixes (T19), the Library card seen (TX-03), Studio pack grades and caption styles in the UI (TX-12) | half-built | `run-labs-audit.sh` 45 checks pass off phone; "not yet seen on a phone" | small | yes |
| Per-letter motion carried to the particles (`TEXT-1` later list) | not-built | Listed as later | medium | yes |

## 3. Avatar Studio (phone room vs the web pilot `tools/avatarlab/`)

Reachable: lobby door (`LobbyFragment` lines 1353, 1432) and Studio (`FaditorEditorActivity` 45781) open `AvatarRoomActivity` (manifest line 207). Nothing hides it. Face capture, face pins, walk with your face, shoulders, scenes and Send to Studio are built; the pilot's mask editor is not.

| What he asked (source) | State | Evidence | Size | Phone check |
|---|---|---|---|---|
| "One-to-one parity of look and feel with the web app, as good or better, all the features and all the feel" (cloud job 08, owner 12-02) | half-built | `cloud-jobs/08` not done; `tasks/avatar/LOOK_PARITY.md` does not exist; 11-28 look pass landed only partly (`tasks/screens/AVA-LOOK_20261128/`) | large | yes |
| Eyes: Looking, blink by itself, hold/centre the blink (PARITY 1) | built-visible | `EyeSections.java`, `file/BlinkCentre.java`; emulator-seen 11-29 | small | yes |
| Eyelids: add, invisible/drawn, tilt, blink by closing the lids, remove (row 2) | not-built | No "Add eyelids" string; pilot needs `AL.addLids` | medium | yes |
| Mouth: how it talks, shapes, "Other mouths" (rows 3-4) | built-visible | `MouthSections.java`, `PartsView.java` ("This is the sound") | small | yes |
| Brows/jaw/nose: Lift, Drops, "The face stretches with it", Depth (row 5) | half-built | PARITY says built; `FeatureSections.java` exists but the string "The face stretches" is absent | small | yes |
| Head angles pad: Move the dots, Mirror, Copy/Rename/Remove angle, Size (row 6) | not-built | Only `LandmarksScreen.java` (whole head); "Move the dots" absent | large | yes |
| Arms and legs set up: numbered drawings, arrows, Resting pose, Flip elbow/knee (row 7) | not-built | No such strings; `RestPose.java` is something else | medium | yes |
| Limb actions: Copy this arm, Move the whole arm, In its hand / On its foot (row 8) | not-built | No strings | medium | yes |
| Arrange part and body: In front / Behind / Half and half, Comes in front from (row 9) | half-built | Stack and Very front/back exist (`LayersView`, `file/Stack.java`); "Half and half" absent | medium | yes |
| Limb bending: elbow or hose, Wobble, Thickness, Bend to reach, Cross-fade, hand rests (row 10) | half-built | Only "Bend to reach" and Stretch strings found; no hose, wobble, hand rests | large | yes |
| Limb walking: arms become feet, This leg walks, Step timing (row 11) | half-built | `Walker.java` has step timing; no UI to set it | medium | yes |
| "Showing now" strip, Flip elbow, Mend its pins (row 12) | half-built | `MotionSections`/`AvatarRoomActivity` mention Showing now; flip elbow and mend pins not found | medium | yes |
| Ground and walking settings, walk/float chip (rows 13, 15) | built-visible | `WalkSections.java` ("Drops to all fours"); Walk settings chip seen on emulator | small | yes |
| Colour sets: from a picture, add by hand, becomes/reaches, how it arrives (row 14) | not-built (UI) | Shader and `Inputs` carry colour sets; no "From a picture" or "Colour sets" screen string | large | yes |
| Shapes: reshape with pins (built); named shapes, handles in Perform (row 16) | half-built | `ReshapeLayer.java`, `file/Reshape.java`; named shapes absent | medium | yes |
| Follows: signal to property (row 17) | built-visible | `FollowSections.java` | small | yes |
| Masks: Show only inside, Hide where (row 18) | not-built (UI) | Drawing code handles masks (`CharacterGl`); no phone control strings | medium | yes |
| Carried by, Its looks, Make this its usual look, Change its picture (row 19) | not-built | `SheetParts` has a "usual look" string for the sheet cutter only | medium | yes |
| Loop speed and Stream (How many, Each lasts, Drifts, Fades out, Sways) (row 20) | half-built | "Loop speed" in `MotionSections`; stream controls absent ("Fades out" none); **Stream built by cloud job 20 run 47243800890, phone check owed** | medium | yes |
| Round shape per layer: Turns, Nods, lies flat, stands off (row 21) | not-built | Round-head sliders only | medium | yes |
| Loop speed and Stream (How many, Each lasts, Drifts, Fades out, Sways) (row 20) | half-built | "Loop speed" in `MotionSections`; stream controls absent ("Fades out" none) | medium | yes |
| Round shape per layer: Turns, Nods, lies flat, stands off (row 21), built by cloud job 20 (queue 27), phone check owed | built-hidden-or-unreachable | Round-head sliders only | medium | yes |
| What is this? and Pin it again (row 22), built by cloud job 20 run 47179034406, phone check owed | not-built | Rename and Remove built; strings absent | small | yes |
| Fit by hand: readout and Size/Turn built; Mirror owed (row 23) | half-built | Emulator `AvatarFitMenuTest`; Mirror absent | small | yes |
| Labelled body map and path tabs; tablet rail map (row 24) | not-built | Chips row and one path line only | large | yes |
| Stance row with a picture per stance, "A new stance" sheet (row 25) | half-built | `StanceCard.java` chips; "A new stance" appears in code only | medium | yes |
| Named pins: Neck, Shoulder, Elbow, Hand, Hips (row 26) | built by cloud job 20 run 47244077959, phone check owed (limb pins named earlier; head Neck, torso Hips, tail Tail base added) | `PinsLayer` unnamed dots | medium | yes |
| Stage buttons: Hold this pose / Held pose / Back to Set up; Onion skin (rows 28-29) | built by cloud job 20 run 47175566930, phone check owed | No "Hold this pose" string; "Onion" only in Studio's Frame/Item, not the room | small | yes |
| Body's own angles, Follows the head (row 33) | half-built; built by cloud job 20 run 47239950014, phone check owed | Give angles, Follows the head, Mirror the other side (`BodyAngles`); adding a further angle from a picture and dragging dots not built | medium | yes |
| Perform: more pads to turn, Turn right round, Show-off loop, voice meter (rows 35-36) | half-built | "Let go of everything" built; "Turn right round" and show-off absent; one head pad | medium | yes Show-off loop, voice meter and Turn right round built by cloud job 20 run 47247351231, phone check owed; more turn pads still open. |
| Menu: Create new avatar card; Add pictures into the open character; One long card per part (rows 39-40) | half-built | Captions built (emulator-seen); "Add pictures", "One long card" absent; "New avatar" string exists in resources, not seen | medium | yes |
| Sheet cutter: the pilot's real body placement (sockets); parts land in Extras (handoff 11-28) | not-built | `SheetCutterView` places parts by role only | medium | yes |
| FACE-1: your face drives the character (Face chip, calibrate neutral, edit takes) | half-built | Built and owner-tried on the Note 9 11-22 (`FACE-1` card); phone room has Face chip, `FaceDrive`, `FacePins`, "Check directions"; the "one-tap neutral" calibration shows only as "Check directions" and the pilot's `al-face.js` equal-to-phone item stays unticked | medium | yes |
| FACE-2: place a face mask once per drawing and pose expressions; "Make the face" (`FACE-2` card, `face/MaskDrive.java`) | half-built | Phone reads and plays a mask (`MaskDrive`, matches pilot within 0.005 px); making the mask and Poses tab exist only in the pilot (card: "placing and posing it on the phone is not built"); owner's Topps mask try not ticked | large | yes |
| SHRUG-1: shoulder shrugs from the camera, own lane, Links, Set up Shrug section | half-built | `face/Shrugs.java`, `ui/ShrugSections.java`, strings "Shoulders", "Shoulder sensitivity"; no phone run; card unticked: take playback, drift after a one-sided shrug, Note 9 cost (`SHRUG-1` lines 74, 78) | medium | yes |
| A voice recorded on a take; played with it (owner test list 11-28) | half-built | `TakeVoicePlayer`, `VoiceCapture` landed with emulator test; real speaker and mic not tried | small | yes |
| Scenes: walking across a scene; Send to Studio as separate layers (owner test list) | half-built | `scene/` and `SceneStudio` landed; camera lane keyframes, haze/wind, scene video file not done (PROGRESS rows) | medium | yes |
| Send one part to JoyBrush and back (`AVA-1` card line 285) | not-built | No "Send to JoyBrush" string | medium | yes |
| A blank start: first-run door and guided path for someone with no art (`AVA-1` 861) | not-built | "answered in chat, not built" | medium | yes |
| Pose keys beside performed takes; library of saved looks (`AVA-1` 866) | not-built | No code | medium | yes |
| Avatar ideas: viseme calibration, behaviour hotbar, mesh density, auto cut-out, AI 3/4 views (FUTURE_PLANS A7, AN-19) | not-built | Only `LifeSignals` exists; nothing reads it per the FACE-1 card | large | no |
| Pilot gaps: clipping layers and blend modes from a PSD; eye whites (`AVA-1` 215) | clipping layers built by cloud job 20 run 47242968347, phone check owed; blend modes and eye whites not-built | Card lists "not built in the pilot" | medium | no |
| The whole phone run on the Note 9, then the owner's look (`PROGRESS.md` last row) | not-built | "⬜ lead"; most rows say "not tried on a phone" | large | yes |
| Owner's yes on the phone spec; his verdict on the pilot structure (`AVA-1` 13, 214) | not-built (owner) | Unticked | small | no |

## What the owner hits in everyday use
1. Avatar Studio opens from the lobby, but a long list of the pilot's controls is simply missing in the room: eyelids, head angles, limb bending, colour sets, masks, named pins, body map. PARITY lists 22 rows still open.
2. Face capture and shrugs are in the room, but a mask for a painted head still has to be made in the web pilot, and nothing in the room's Avatar features has been walked through on a real phone this month.
3. TextLab's room, looks and packs work, and the Studio effect pictures and TextLab-made effects are built (phone look owed); a title's look sliders are reached only through "Edit in TextLab".
4. VisLab works and was agent-tested, but the floating visualiser over a recording and Android 12 are unchecked, avatars in a look were never seen on a phone, and new shader pieces and the sparks emitter are not built.
5. No pack manager, no signing or shop, and no JoyBrush text tool: looks have no way to be removed or updated from a screen, and the owner's "sign off" on VisLab and TextLab verdicts is still waiting on him.

---

### Unbuilt owner asks: Library, lobby, Settings, files, packs, FadCam leftovers, and Joybot

Audit date 2026-12-03, read-only, branch `cloud-job/07-unbuilt-owner-asks-audit-47025528723`. Sources: `tasks/ROADMAP.md`, job cards in `tasks/jobs/`, `OWNER_DECISIONS_20261127.md`, `OWNER_TEST_LIST_20261128.md`, the audits named in the brief, `FUTURE_PLANS.md`. Each row was checked against today's code where a class, string or file could be searched. Where I could only read a card (no code to search), the Evidence column says "card only". Nothing here was run on a phone.

State words: built-visible / built-hidden-or-unreachable / half-built / not-built.

Note on `app/src/main/assets/launch/hidden_features.json`: `hide_unproven` is true but the `hidden` list is empty. So nothing from the launch hide list is actually hidden yet; every "built-hidden" door below is hidden only if the owner picks it (see `launch_hide_list_20261115.md`), except Motion Blur (`studio_motion_blur`, engineering hide) and Avatar (card says hidden for launch).

## Table 1: Library, lobby, Settings, first run, files, packs, FadCam leftovers

| # | What he asked (source) | State | Evidence | Size | Phone check |
|---|---|---|---|---|---|
| 1 | "When I clicked Library from the home page it didn't come up" (owner 12-02, `tasks/cloud-jobs/13-library-wont-open-from-home.md`) | not-built (bug open; job text only, no fix commit) | HEAD `4eddaab36` only added the job cards. Lobby door calls `LobbyFragment.openLibrary` -> `LibraryFragment.show`, which returns silently if a fragment with the Library tag already exists (`LibraryFragment.java` line 76-77). A ghost or stale fragment in the back stack would swallow the tap, which fits "poking random stuff fixed it". This is my reading; not proven. | small | yes |
| 2 | "Nice previews for every file type, preferably animated; fonts with a font preview; premium browser" (owner 12-02, cloud job 14) | half-built | Job 14's audit file `tasks/audits/LIBRARY_PREVIEWS_20261202.md` does not exist. `LibraryThumbs.java`: only sprite sheets animate (`SheetDrawable`); fonts get a static specimen (`library_font_sample`); everything else is a still Glide picture (`.dontAnimate()`). No waveform, brush or paper sample, avatar idle, text shimmer or video scrub loop found in the library package. | large | yes |
| 3 | Fonts shown in themselves with a short sample (job 14 step 3.1) | built by cloud job 20 run 47239917161 (`LibraryFontSample`: longest sample the font can draw, none for a font that would show boxes), phone check owed | Font drawn in its own face with one sample string (`LibraryThumbs.bind`, FONT branch). Needs no animation but no longer-sample line either. | small | yes |
| 4 | Sprites and clips loop their frames (job 14) | built-visible for sheets | `LibraryThumbs.bindSheet` plays the whole sheet while the card is shown. Sprite clips and avatar characters as separate kinds: not checked beyond this path. | small | yes |
| 5 | Audio waveform, brush and paper sample strokes, video poster plus scrub loop, text shimmer (job 14) | half-built: palette, paper and brush tiles built by cloud job 20 run 47175008916, phone check owed (video scrub loop, text shimmer still not built) | No waveform or brush-preview code in `ui/library/`. Video uses a single frame at 1 s (`FRAME_US`). | large | yes |
| 6 | Previews cached, no extra files in the user's folder (job 14 step 2) | half-built | Glide's own cache is used; no `.joycreator/previews/` store and no eviction rules written. Needs a decision, not found in code. | medium | no |
| 7 | Part previews in every list and picker, a check so new lists cannot ship without one (`PREVIEW-1`) | half-built | `tools/check_part_previews.py` exists with an "owed list that only shrinks"; card lists places still "Not started" and no owner look at any room. VisLab layer rows and parts shelf built by cloud job 47239975032 (colour strip, `LayerSwatch`), phone check owed. | medium | yes |
| 8 | Every button has a hover label (`HOVER-1`, owner principle 09-12) | built-visible (code), phone check owed | `HoverLabels.installEverywhere`; `tools/check_hover_labels.py` reports 0 unnamed per BOT-2 note. Note 9 (Android 10) cannot be given a real hover; long-press label seen on lobby search (`tasks/screens/hover1-20261123/`). Avatar paths and mouse/S Pen hover owed. | small | yes |
| 9 | Lobby front door: clear whether you draw, edit, visualise, animate, record (`DOOR-2`, S18) | not-built (waiting on owner pick) | Roadmap S18 and `OWNER_DECISIONS_20261127.md` row 1: nothing built until he picks a direction on `tasks/design/UI-Front-door-picks_20261028.html`. | large | yes |
| 10 | A new user can say in 5 seconds what they can make and start in one tap (`DOOR-2` acceptance) | half-built | Lobby has rooms, floor words and recents; the honesty pass landed (`0c5a597dc`). The five-second test has not been run. | medium | yes |
| 11 | Recents cap: 10 or a slot per kind (`DOOR-2` owner call) | half-built | `lobby_audit.md` says the row shows 10 cards; the owner call is still listed open on the roadmap. | small | no |
| 12 | Lobby on tablet / landscape rethink (`TAB-1`, owner 11-13) | half-built | Two-column lobby built 11-15; roadmap says "the owner's wide-lobby rethink" is left. Home recorder landscape still the old layout (`UI-1` card). | medium | yes |
| 13 | Joybot chat as a right-hand panel on wide screens (`TAB-1` K7) | not-built | Card line 116: "Not built yet: Joybot's chat as a panel (360 dp, right, full height)". | medium | yes |
| 14 | Every screen checked at four sizes with a screenshot each (`TAB-1`) | half-built | Checklist item unticked; STATE has no per-wing size rows. Detect Moments and path-options screens are not built, so cannot be checked. | medium | yes |
| 15 | First run: intro, permissions where used, folder step, demo project (`DOOR-3`) | half-built | `OnboardingActivity` (AppIntro) has no permission page by design (SHELL-36). Folder step fixed 11-13 but "not re-seen". Demo project: a hero hover string `hover_library_demo_project` exists; the card's demo-project item is unticked. | medium | yes |
| 16 | The intro text approved 9-09 (S5, `OWNER_DECISIONS` row 5) | not-built (waiting on owner) | The text was never saved to the repo; DOOR-3 card first item unticked. | small | no |
| 17 | Joybot guides the first run, then lives in his corner; tap him for the tour again (`BOT-5`, `DOOR-3`) | not-built | `BOT-5` card: "first-run guide is the owner's" and the item is unticked. `OnboardingActivity` still uses stock AppIntro slides with FadCam-era animation assets (comment at line 58). | medium | yes |
| 18 | Onboarding and What's New in the Joy Creator theme (`DOOR-3`) | half-built | Manifest now gives both `Theme.FadCam.JoyCreator`. `UI-1` card still lists "eyeball on the phone" for What's New and the update sheets, and the intro welcome page is described as a stretched phone layout. | small | yes |
| 19 | Icons for every room, tool and board (`ICON-1`, owner row 16) | not-built (waiting on owner picks) | Options page `tasks/design/UI-Icons-options.html` built 11-15, "Owed: his picks"; the vector drawable set card item unticked. | large | no |
| 20 | One tick-box and palette style app-wide (`STYLE-1`) | half-built | Sweep built 11-23; phone look "owed, not checked"; the JoybotSwitch call is the owner's; Avatar lab web pilot has about 23 cyan/switch mentions that wait on the Avatar lane. | small | yes |
| 21 | No user-visible "FadCam" or "FadRec" text (`UI-1`, `FREE-2`) | half-built; built by cloud job 20 run 47243282463 (strings slice: dead FadCam toast and FadMic strings removed, old folder path in the screen-drawing dialog default fixed, `tools/check_visible_fadcam.py` guards it), phone check owed | `values/strings.xml` still has 60 lines matching fadcam/fadrec (many are string names or the licence line, `copyright_info`). `fr` and `ps` have English sentences from before; native review owed. Constants still define `RECORDING_DIRECTORY = "FadCam"` and `Faditor_` file prefixes (kept so old files are found). | medium | no |
| 22 | Permanent app ID (S1 / `FREE-2`) | not-built (waiting on owner) | `app/build.gradle`: `applicationId "com.fadcam"` with `.beta` debug suffix; the Play ID is read from a Gradle property. Owner pick `cc.joycreator.app` not made. | small | yes |
| 23 | FadCam folder names on the phone replaced (`FREE-2`, `FILE-1`) | half-built | `FadCamFolderMove` copies old folders into the Joy Creator folders on first start; owner test list says to try it. Not seen on a real phone by the owner. | medium | yes |
| 24 | Cut FadCam cloud and promo parts (decided 10-28) | half-built; About slice built by cloud job 47173537550 (author email, "featured by" claims and upstream website gone from About; Contact hidden until the owner gives an address), phone check owed | Code still references `fadseclab` / Supabase in `Constants.java`, `AboutFragment.java`, `SharedPreferencesManager.java`, `fragment_about.xml`, and a `ic_launcher_fadseclab_round` mipmap. | medium | no |
| 25 | Remove 11 unused FadCam classes and 4 unused drawables (S10, owner row 15) | not-built (waiting on owner OK) | `forensics_board_doodles` drawable still present; `UI-1` card lists unused items "remove only with S10". | small | no |
| 26 | Replace FadCam's own avatar toggle with Joybot (`BOT-5`, `UI-1`) | half-built | `JoybotSwitch` exists; `AvatarToggleView` file is gone from `ui/` search, but `UI-1` card still lists "Retire AvatarToggleView and its eye-colour preference" and `fadrec/ui` services still mention the toggle. | small | yes |
| 27 | Your own links instead of FadCam Pro / donation text (owner row 4, SHOW-1) | not-built (waiting on owner) | `OWNER_DECISIONS` row 4; About "View source" link is an owner call (S9). | small | no |
| 28 | Hide-unfinished-features switch for launch (owner row 2) | half-built | Switch works (`LaunchGate`), list file empty. Nine "coming soon" gadgets, FadMic, Profiles, Motion Lab, Wear OS and the rest still reachable. | small | yes |
| 29 | Settings: classic FadCam Settings, Records, Studio list and About still reachable | built-visible (by design) | `classic_screens` KEEP in the hide list; the Settings hub's last row opens classic Settings. | small | no |
| 30 | No way to lose work, every wing (`SAFE-1`) | half-built | 26 findings, 21 fixed; open: J6 engine saves, a screen for kept copies (`KeptCopiesSheet.java` exists in the library package, reach not checked), TextLab title edit, one sitting of Note 9 phone checks. | large | yes |
| 31 | Move undo on a big file; recording when the folder is missing (`FILE-1`, owner row 11) | Undo toast after Library trash: built by cloud job 20 (run 47173945333), phone check owed; Library still has no Move action | Card lines 23-24 unticked. The Library has no Move action; Trash refuses files in use. | small | yes |
| 32 | About a dozen storage roots still outside the shared folder (avatars, fonts, voiceovers, drawing working copies) (`FILE-1`) | half-built | Card line 27 unticked; SAFE-1 moved characters and fonts into the folder 11-12. Voiceovers and working copies not confirmed moved. | large | yes |
| 33 | JoyBrush half of the Joy Folder (`FILE-1`, `joybrush/briefs/JOY_FOLDER_FOR_JOYBRUSH.md`) | not-built | Card line 25 unticked. | large | yes |
| 34 | Presets and settings into the folder; version history (`FILE-1` owner's list) | not-built | Card line 28 "Later". | large | no |
| 35 | Paste a picture, the third "way in" (`FUTURE_PLANS` F-4) | built-visible | `ClipboardPicture.java`; hide-list row `library_paste_picture` says Library > Add > Paste, phone-seen 11-14. Old FUTURE_PLANS row is stale. | small | no |
| 36 | Library shows everything, voiceovers with their project, Supplies/presets row (`FUTURE_PLANS` F-2, `DOOR-4`) | half-built; Avatar Studio character and scene files now list under Avatars and a character opens in the Avatar room: built by cloud job 47175324506, phone check owed | `LibraryKind.SUPPLIES`, `SupplyReader`, `PartsReader` exist. Voiceover grouping and presets row unconfirmed. | medium | yes |
| 37 | Library multi-select, recordings sub-filter, Save to gallery, Details (`FREE-1` no-loss gaps) | built-visible, phone checks owed | `LibraryBatchBar`, `LibrarySourceChips`, `LibraryItemSheet`; card line 58 "phone checks owed, not run" for Save to gallery, Details, batch actions. | small | yes |
| 38 | Joy packs: install from file, shelf, packs read by VisLab and Studio (`PACK-1`) | half-built | `.joypack` install built; owner has not tried it. Open: opening a pack from the Library or a share, JoyBrush shelf, VisLab element packs, signing, shop. Help mapping "pending" (`help_pending` row 388). | large | yes |
| 39 | Joy pack shop and signing (owner decisions) | not-built | `PACK-1` lines 118, 142: "Owner decisions, not built". | large | no |
| 40 | Help mapping for STATE rows marked pending (about 50 rows, `help_pending_20261113.md`) | half-built | List made 11-13 against 110 topics; `HelpBook` now has 148 topics, so some were filled, but the list was not re-run. | medium | no |
| 41 | Hard-coded English removed from user-visible code (`hardcoded_english_20261113.md`) | half-built (layout half built by cloud job 47178236655; dialog button words, tooltips and words joined to a value built by cloud job 47243771346, phone check owed) | 517-line audit; no card closes it. | large | no |
| 42 | Tests of the Library on a cold start, Note 9 and Note 20, never uninstalling (`OWNER_TEST_LIST_20261128.md`) | built by cloud job 20 run 47239922688, phone check owed (owner's list now has a Library and lobby section) | The test list covers Studio, JoyBrush and Avatar; it has no Library or lobby item, so those are untested by him. | small | yes |

## Table 2: Joybot (BOT-1 to BOT-7, help, tools)

| # | What he asked (source) | State | Evidence | Size | Phone check |
|---|---|---|---|---|---|
| 1 | Never say "doing it" and then "I can't"; check first, say so once with the nervous animation (BOT-7) | half-built | `Preflight.java`, `HonestClaim.java`, `HelpBook.saysItCant` exist. BOT-7 card item unticked; one tile test said the script gave a wrong answer and a re-run is owed. | medium | yes |
| 2 | In the lobby, ask before acting in a project you can't see (BOT-7) | half-built | `LobbyGuide.java`, `CarriedAsk.java`; card item unticked and "owner look owed". | small | yes |
| 3 | Create tree: icon bubbles ordered by what you make most, each lands in the right room set up (BOT-7) | half-built | `CreateTree.java`, `CreateBubbles.java`, `CreateUsage.java`, `CreateLanding.java` exist, landed 11-15, agent-checked. Bubble icons wait on ICON-1 picks; Tile landing not seen after a script fix. | medium | yes |
| 4 | "Show me around" as a real tour of the rooms; "What can I do" as buttons (BOT-7) | half-built | `WhatHere.java` built. No tour class found (searched for tour/show_around names in the Joybot folders); the tour is the owner's job with first run. | medium | yes |
| 5 | Room colours show where something will happen (BOT-7) | half-built | `RoomColours.java`, `RoomTint.java` exist; send-arrow colour variants shown on the design page only; owner look owed. | small | yes |
| 6 | Joybot's own character: labelled sprite sheet, mood names, tap for quick voice ask / hold for full chat (BOT-5, owner row 6) | half-built | 40 animations landed 11-15 and 11-20; the owner's own labelled sheet and mood-name OK are still owed; "owner idea, undecided" tap-vs-hold. A pointing frame for "show me where" is still being generated. | medium | yes |
| 7 | Tricks tool: ask him to do a trick (BOT-5, roadmap) | half-built | `ToolRouter.java` only has wording hints ("tricks?|backflip|hop|beg"); the roadmap says the tricks tool "waits on BOT-5". No action tool confirmed. | small | yes |
| 8 | Help answers a question about every STATE feature (BOT-2 core) | half-built (third slice built by cloud job 20 run 47242843706: JPEG/WebP export, Avatar stage aids, double-tap closes drawer, face tracking; eight STATE rows that already had topics now name them; second slice by cloud job 20 run 47185436856: 10 more topics, top bar, What is this, Fade selected, Name from clips, AI apps, Joybot play and idle, loud moments, chapters, Paste picture; phone check owed; slice built by cloud job 20, run 47170396862: 10 topics for the 12-03 STATE rows, export range, regions chip, landscape recording, Capture tablet, Avatar eyelids/limbs/arrange/colour sets, sprite split, sprite frames; phone check owed; the JoyBrush layer ops, Home recorder, Joy packs and remaining pending rows stay open) | 148 `HelpBook` topics. Gaps named on the card: JoyBrush layer ops, Capture (photo, dual camera, Remote, watermark), Settings hub v2, Home recorder, About, Joy packs; 18 topics never asked in the app on a phone. | large | yes |
| 9 | An Avatar room Joybot button and ideas (BOT-2, ANI-1) | not-built | Card line 70 unticked; Avatar stays hidden for launch. | medium | no |
| 10 | Ideas in every room that fit it, phone-checked per room (BOT-2) | half-built | Room ideas built for VisLab, TextLab, JoyBrush (reads the open drawing), Library, Studio; per-room phone checks not complete. | medium | yes |
| 11 | "Done" checked against what actually changed (BOT-3) | half-built | `HonestClaim` built; the card says per-claim touched-id comparison is "a later step". | medium | no |
| 12 | VisLab / JoyBrush jobs that survive a kill and resume without repeating edits (BOT-3) | not-built | Card line 12 unticked; "edits against a revision" is unticked and the card explains why it is hard. | large | yes |
| 13 | Free-model success measured and published (BOT-3, S14) | not-built (waiting on owner key) | Live bench needs an OpenRouter key on the PC; mock bench passes (65/65 per roadmap). | medium | no |
| 14 | Size budget for small-window models read on a phone (BOT-3) | half-built | `PromptBudget.java` built, harness-tested; not phone-tested. | small | yes |
| 15 | Per-step model routing (cheap for simple, seeing for look, strong for plans) (BOT-4) | built by cloud job 20 (run 47164173784), phone check owed; `StepRouter`, cheap pick has no screen yet | No router class found in either Joybot folder; card line 82 unticked. | large | no |
| 16 | Before/after thumbnails on a result card (BOT-4 M6) | not-built | No before/after view code found; card line 83 unticked. | medium | yes |
| 17 | Library-wide B-roll index (BOT-4 M8) | built by cloud job 20 run 47170127978, phone check owed | `CellTags.java` exists for semantic cells but no Library-wide index found; card line 84 unticked. | large | no |
| 18 | Deeper JoyBrush by voice (select, symmetry, paper, undo, export, Send to Studio); cross-wing jobs; Avatar pose and lip-sync (BOT-4) | not-built | Card lines 54-56 and 75 unticked. | large | yes |
| 19 | Pictures: placed reference images, free "design a picture", paid pictures with ask-first (BOT-4, S15) | half-built | `JoybotPictures.java` exists; the hide list proposes hiding `joybot_pictures` as never tried with a paid picture. Placed-image and revision parts unticked. | medium | yes |
| 20 | Launch buttons for AI apps (ChatGPT, Gemini, Claude...) and "notices not interviews" (FUTURE_PLANS B-2, B-4, roadmap item 22) | built by cloud job 20 (run 47164218072), phone check owed | `AiProviders.java` has providers only; no launcher or notice code found. | medium | yes |
| 21 | Joybot skins / several looks (FUTURE_PLANS B-1) | not-built | Listed "Not built", assigned to BOT-5. | medium | no |
| 22 | Bring your own AI: pairing, MCP door (built) and the talk half (BOT-6) | half-built | Tools half built and agent-checked over USB. Talk half (OpenCode first, Claude Code waits on a written reply from Anthropic, S17) not built; a real computer AI on Wi-Fi never tried. Hide list proposes hiding `joybot_bridge`. | large | yes |
| 23 | Hands-free voice loop, read-aloud, OpenAI provider (BOT-1, S16) | built-hidden-or-unreachable (if owner accepts hide list) | Built 10-15; never tried with his voice, OpenAI untested (no API credit). | small | yes |
| 24 | Free-model fallback, borrowed eyes, `add_media`, `relink_missing`, ducking: phone-tried (BOT-1) | half-built | Card line 43 "never tried" on a phone; `add_marker` switched on per the hide list but its phone check is on the launch list. | small | yes |
| 25 | Joybot carries work between rooms (FX-1) | half-built | Landed 11-16; VisLab and TextLab routes, the Settings row, tablet and landscape checks left. | medium | yes |

## What the owner hits in everyday use

1. Tapping Library on the home page may do nothing, because the Library opener ignores the tap if a stale Library screen is already registered (cloud job 13, not fixed).
2. The Library shows mostly still pictures: only sprite sheets move; audio, brushes, papers, text looks, avatars and video get a plain frame or glyph, and the preview audit file from job 14 does not exist.
3. The lobby front door is unchanged because he has not picked a direction; first run is still stock slides with no Joybot guide, no saved intro text and no demo project confirmed.
4. FadCam traces remain in everyday view: the app ID is still `com.fadcam`, old FadCam folder names and `Faditor_` prefixes, the licence/cloud links in About, "coming soon" gadget rows, and nothing is actually hidden because the hide list is empty.
5. Joybot is helpful offline, but "Show me around", the trick action, model routing, before/after cards and the pointing gesture are missing; most of his newer features have never been seen on his own phone.

---

## The next 15 jobs, ranked (everyday UI gaps first)

| # | Job | Why now | Size | Phone? |
|---|---|---|---|---|
| 1 | **Capture rotation and no squash** (cloud job 04): size and aspect maths in a small tested class; bubble crops, never stretches | His 12-02 report; face distorted in landscape; nothing landed | medium | yes |
| 2 | **Screen-capture consent once per session** (cloud job 04): keep the projection across takes, ask again only if revoked | His 12-02 report; the prompt on every Record; Android 14+ limits to be stated plainly | medium | yes |
| 3 | **Studio export range** (cloud job 05): whole / playhead to end / start to playhead / region / typed From-To, live length | His 12-02 report; export sheet has no Range row | medium | yes |
| 4 | **Bookmarks and regions you can see and finish** (cloud job 06): all region bands on the ruler, floating "End region here" chip that survives tapping outside, previous/next mark | His 12-02 report; only the active region draws, the popup loses the half-made region | medium | yes |
| 5 | **Library won't open from home** (cloud job 13): fix `LibraryFragment.show` ignoring a tap when a stale fragment is registered, with a test | Everyday blocker; likely cause found, not proven | small | yes. Fix landed (job 13); the same dead-tap guard in Settings, About and Recently deleted doors fixed by cloud job 20 run 47177118015 (`OverlayDoor`), phone check owed. |
| 6 | **Library previews for every item kind** (cloud job 14): audio, brushes, papers, looks, avatars, video; only sprite sheets move today | His 12-02 ask; the audit file it needs does not exist | large | yes |
| 7 | **Pencil tiles lost on long shading** (cloud job 01): merge the fix on the unmerged branch after review | Work visibly blanks on the Note 20 | medium | yes |
| 8 | **Trace / make editable lines replaces in one undo step** (cloud job 03): old paint left under new lines | His report; Undo does not give a clean replace | medium | yes |
| 9 | **Dangle pin swing in a live take** (cloud job 02), plus the puppet drawer covering the picture on a tablet | His report; pin does nothing | medium | yes |
| 10 | **Avatar room: the 22 open PARITY rows**, in the order of cloud jobs 08 to 12 (look, face rows, limb rows, arrange rows, motion and perform rows) | Large pilot-versus-room gap; the room is a launch feature | large (five jobs) | yes |
| 11 | **Studio time scrubber for sprites, sound and picture-in-picture**, not only text | Everyday editing gap in the Studio table | large | yes. Built by cloud job 20 run 47164163397, phone check owed: sprite and visualizer (object sheet) and sound and PiP (new "Move" drawer tab) move in time like text. |
| 12 | **Hide or finish the FadCam leftovers in everyday view**: "coming soon" gadget rows, About licence and cloud links, Pro/donation text, old folder names | Visible at every launch of the app; hide list is empty. Built by cloud job 20 (slice), phone check owed: Capture "Profiles" row hides on `capture_profiles`. Records dead rows removed by run 47165528817. Capture Mic chip ("FadMic coming soon") removed by cloud job 20 run 47176525117, phone check owed. | medium | yes |
| 13 | **First run and lobby**: Joybot "Show me around", saved intro text, demo project; needs his front-door pick (S18) and intro text (S5) | Owner decisions gate it; build the parts that do not need them first | large | yes |
| 14 | **Capture tablet layout and disk-full check** (SHELL-61, SHELL-31) | Disk-full is already built (`RecordingRoomWatch`, STATE row). Capture reading column on wide windows built by cloud job 20 run 47135254578, phone check owed; a real two-column layout remains | medium | yes |
| 15 | **Auto-markers beyond Detect events** (loud moments, chapter regions, Joybot idea) and the owed STU-3 phone checks | Spec decisions exist; marks now exist to receive them | medium | yes. Loud moments built by cloud job 20 (run 47132366454); chapter regions from bookmarks built by cloud job 20 run 47172046375, phone check owed. Joybot idea "Add the moments" built by cloud job 20 run 47239935315, phone check owed. STU-3 phone checks remain. |

Not on this list because they wait on him: front-door pick, app ID, intro text, Joybot sprite sheet and mood names, paper choices,
key and email decisions, and his verdicts on VisLab and TextLab (see `tasks/OWNER_DECISIONS_20261127.md`).
After these: pack manager and signing, JoyBrush text tool, paint selection/move, SpriteLab phone parity, Joybot trick action and
model routing, then polish.

**Update (SPEC_SEMANTIC_CELLS 5.3, Sprite table row 6):** "build a rig from this sheet" built by cloud job 20 run 47244386422, phone check owed. The saved-animation chips and cell names on chips were already built (STATE rows 291-292); the rest of row 6, a sheet library across projects, is mostly the Library's sprite-sheet tiles.
