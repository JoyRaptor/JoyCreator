# Points to ship

**Ship when this is zero.** Workers subtract points when an item is proven done (phone-proven where relevant)
and add a row when a bug or feature ticket is made. Use the scale below.

Scale (difficulty, never time): **1** a check or tiny fix · **2** small fix or a phone proof pass · **3** medium
feature or fix · **5** large feature · **8** very large · **13** huge or a new subsystem.

How to keep it true: when you close a row, delete it, re-add the totals with a script (never by hand), and add a
line under **Changes** (date, ID, -N). A new ticket is a new row in its wing plus a +N line. Built-but-unproven
(🟡) work stays here until its phone proof passes. Items marked ✅ with proof on the roadmaps are not listed.

Built 2026-12-08 from `tasks/ROADMAP.md` (every job row, the S table, the 12-03 cloud table, the top-25 homes),
the job cards, `tasks/joybrush/ROADMAP.md`, `tasks/VISLAB_ROADMAP.md`, `tasks/TEXTLAB_ROADMAP.md`, the Avatar
PROGRESS / PARITY files and `tasks/BOARD.md`. Where a card's old checklist and the roadmap row disagreed, the newer
roadmap row won.

After-ship ideas (not counted) live in [POSTSHIP_IDEAS.json](POSTSHIP_IDEAS.json), shown to the owner as the
"After-Ship Pick List" page. A picked idea becomes a row here with its points and a +N line, in its wave's section.

**Total open: 566 points**

| Wing | Points |
|---|---|
| Studio | 36 |
| JoyBrush | 154 |
| VisLab | 6 |
| TextLab | 10 |
| Avatar/puppets/SpriteLab | 45 |
| Joybot | 49 |
| Lobby/first-run | 19 |
| FadCam freedom | 54 |
| Library/files/safety | 26 |
| App-wide UI | 34 |
| Play build | 10 |
| Wave 1 (owner picks, after the current list) | 123 |
| **Total** | **566** |

**Owner (needs the owner): 82 points.** These are the rows marked `owner` below (S decisions, sign-offs, his
hands-on tries, accounts). They are part of the total above, not added to it; workers hold the other 485.

M0 hygiene (HYG-1, HYG-3, HYG-5) is counted under Library/files/safety; PERF-4 under App-wide UI.

## Studio (36)

| ID | Item | Points | Source | Who |
|---|---|---|---|---|
| STU-1f | Owner listens to the ducked export of "Restore video test": does the music dip under the voice and come back | 1 | [STU-1](jobs/STU-1_studio_phone_backlog.md) | owner |
| STU-1m | Push and Wipe (all four directions) squeeze the whole picture into the moving strip rather than sliding it / revealing it in place (Note 9 exports 12-09; the original author meant it, "sampled to fill"). Owner: keep the squeeze, or add a true slide and reveal beside it | 1 | [STU-1](jobs/STU-1_studio_phone_backlog.md) | owner |
| STU-1p | Owed after the rush: Note 9 look of STU-1n/1o (kill the export process mid-export: editor says it did not finish with Retry, the Library pill says "Export did not finish"; remove a transition and the total follows) | 1 | [STU-1](jobs/STU-1_studio_phone_backlog.md) | worker |
| STU-1d | Rest of the STU-C6 checks: **12-11 emulator 48790651369 8/8** (a text linked to Pin 3 of a bent sprite through "Follow what?", saved as `#pin2`, one Undo removes it; visualiser drawer sliders two to a row). Found on the way and fixed: "Follow what?" opened as an empty card since the 12-04 dialog kit (JoyDialog dropped a view set after create()). Paused-effect redraw was proven 12-08; the drag-rotation fold was replaced by SPEC A (12-10). Left: a Note 9 look of the fixed picker | 1 | [STU-1](jobs/STU-1_studio_phone_backlog.md) | worker |
| STU-2a | Owed after the rush: Note 9 look of STU-2 (Joybot title slide Undo/Redo keeps the preview right; volume or colour undo leaves the playhead; undo while playing) | 1 | [STU-2](jobs/STU-2_slide_preview_after_undo.md) | worker |
| STU-3a | Phone re-check of marks after the 12-04 changes: loop, region export, rename, reopen, undo | 2 | [STU-3](jobs/STU-3_timeline_marks.md) | worker |
| STU-3b | Owner tries timeline marks and regions | 1 | [STU-3](jobs/STU-3_timeline_marks.md) | owner |
| STU-4a | Sprite Lanes pills held sideways (tablet or owner, the phone may not be rotated) | 2 | [STU-4](jobs/STU-4_studio_sweep_leftovers.md) | worker |
| STU-4b | One popover sheet face, puppet chip ink, hand-built rows in Audio/Puppet tabs (audit fixes 6-8): built 12-10, Note 9 look left | 1 | [STU-4](jobs/STU-4_studio_sweep_leftovers.md) | worker |
| STU-4d | Sprite warp net attached to its sprite: Note 9 look of the 12-04 fix | 1 | [STU-4](jobs/STU-4_studio_sweep_leftovers.md) | worker |
| STU-5a | Phone checks left: preview timing, snapping feel, and the moved text block redrawing at once after a drag trim (1f53ecd19; ripple line and picture-only length proved on the Tab S8 12-09) | 1 | [STU-5](jobs/STU-5_studio_structure_and_primitives.md) | worker |
| STU-5c | Time-authority edge cases (D9, D11 and E5 built 12-10; Note 9 listen left) | 1 | [STU-5](jobs/STU-5_studio_structure_and_primitives.md) | worker |
| STU-5d | Paths and text on a path: switch on and finish after the owner's picks | 5 | [STU-5](jobs/STU-5_studio_structure_and_primitives.md) | worker |
| STU-5e | Export speed ("one tap, fast"). Measured 12-10 (queue 30 traces): layers are cheap (pictures uploaded once; 3 -> 6 layers +1.4 s per film minute), the encoder sets the pace (GL thread blocked on its input 52-54%, decoder idle 1%), so a one-pass GPU stage would save about 1.4 s and was not built. Landed 9aa824612: exports into the Joy Creator folder are written in place and moved in, no copy after. Note 9 re-time (queue 34 r3, 12-15): finish step 2.3-2.5 s vs 2.9-3.7 s old; 0 layers 12.0 s (5.0x) vs 14.7 s; 3 and 6 layers unchanged at ~30 s (2.0x, encoder-bound). **12-11: encoder hint landed** (operating rate 240, realtime priority; was MAX/priority 1 from media3): Note 9 A/B 1013 22.0 s vs 29-33 s, confirm 1016 new 28.6 / 21.8 s vs old 29.7 / 29.6 s, same size, SSIM 0.996. Left: the same A/B on a second phone's encoder (the fold); decoder operating rate untried | 1 | [STU-5](jobs/STU-5_studio_structure_and_primitives.md) | worker |
| STU-5f | S23: pick path designs A to E; ripple pick | 1 | [ROADMAP S table](ROADMAP.md#waiting-on-the-owner) | owner |
| STU-5g | S22: overlapping transitions, where do the outgoing clip's captions end | 1 | [ROADMAP S table](ROADMAP.md#waiting-on-the-owner) | owner |
| STU-5l | Shader transitions (Defocus and kin) paused vs export: fixed 1d926e424 (a one-frame export started its transition at 0 while frames carried full-export times, so the shader read the blend as finished: FrameExportDirective.startCursorMs; the paused GL view's letterbox read a hidden view's 0 width). Emulator MotionOrderParityTest 9/9: export vs plain 0.21% -> 29.66% (now blurs), paused vs export 52.02% -> 0.35% bare, 31.93% -> 0.0% under a layer; frameclamp 27/0 (6 failed before); cloud 341/0. Left: Note 9 look at Defocus and wipe paused vs exported (owed after the rush) | 1 | [STU-5](jobs/STU-5_studio_structure_and_primitives.md) | worker |
| STU-5m | Paused editor wipe vs export: fixed (the editor's painter drew Wipe Left's new clip unsqueezed on the left half; the export's owner-checked shader squeezes it into the right half; both windows were 1500-1900 ms). Shared player/WipeReveal now drives the editor overlay (paused, scrubbing, playing, under a layer), the drawer cards and the Wipe Left icon. Emulator 11/11: wipe 13.87% -> 0.0% bare, 14.84% -> 0.07% under a layer; wipereveal 31/0 (14 failed before); cloud 348/0. Left: Note 9 look (owed after the rush). Push transitions still slide in the editor but squeeze in the export (see STU-1m) | 1 | [STU-5](jobs/STU-5_studio_structure_and_primitives.md) | worker |
| STU-6a | Effect playback jank on the Note 9. Round 1 2ed2ff14c (no double draws). Round 3 landed e2d6a5862 (PreviewWorkSize: while playing, the effect chain works at the size shown on screen, never above the source; paused frames and exports stay at source size: exportsize test, emulator exports frame-equal to joy-creator; playback vs downscaled full size mean diff Caustics 0.87, Stained 3.67, Steamed 0.87, Blur 0.09, Glow 0.14; motion-blur trails kept at source size). Same-day Note 9 A/B (queue 40, base 1b311cde0 vs branch): janky Steamed 53.4% -> 22.9%, Stained 50.9% -> 20.1%, plain 13.2/13.6% vs 14.6/9.6% (unchanged). Left: Caustics did not improve (38.9% -> 39.9%) | 1 | [STU-6](jobs/STU-6_effect_swatches_and_textlab_generators.md) | worker |
| STU-6b | Owner look at the effect swatches and the twelve new effects | 1 | [STU-6](jobs/STU-6_effect_swatches_and_textlab_generators.md) | owner |
| STU-7c | Motion blur 20-shot blind A/B (help topic, Joybot tip and STATE row are live: checked 12-09) | 1 | [STU-7](jobs/STU-7_motion_blur.md) | worker |
| STU-7d | Owner looks #1 and #2 at motion blur defaults | 2 | [STU-7](jobs/STU-7_motion_blur.md) | owner |
| STU-7k | Owed after the rush: Note 9 playing timing of the 720p working size for a playing blurred 1080p clip (STU-7j) | 1 | [STU-7](jobs/STU-7_motion_blur.md) | worker |
| STU-7l | Owed after the rush: Note 9 look at two PiPs and a looped clip in true order (STU-7f); ping-pong and still loops still use the old order | 1 | [STU-7](jobs/STU-7_motion_blur.md) | worker |
| STU-7m | Owed after the rush: Note 9 look at styled and letter-animated titles, preset-playing sprites and visualizers in true order (STU-7g), a still and a ping-pong loop's repeat (STU-7n), and a classic visualizer on a silent clip drawing nothing in editor and export alike (STU-5n) | 1 | [STU-7](jobs/STU-7_motion_blur.md) | worker |
| STU-7h | Owner look at true layer order | 1 | [STU-7](jobs/STU-7_motion_blur.md) | owner |
| UI-TOPBAR | Owner look: the top bar in the play row on the Note 9 held sideways (agents never turn the Note 9, orchestrator 12-11). Side drawers on a tablet proven 12-11 (emulator topbar_drawer, tablet33 both ways round + phone33 sideways: the drawer ends above the play row, all five controls outside it) | 1 | [UI-TOPBAR](jobs/UI-TOPBAR_studio_top_bar_in_play_row.md) | owner |
| S12 | Owner tries the Studio transitions and VisLab's 16 effects in Studio, signs off or names bad ones | 2 | [ROADMAP S table](ROADMAP.md#waiting-on-the-owner) | owner |
| DOC-1t | Studio document: its Scroll/Zoom/Aspect keys shown as diamonds on the timeline tape: **done 12-10** (draw, drag in time, one Undo; DocObjectTest 34/34, emulator doc_tape_keys 6/6 run 48710890630; the Note 9 look rides DOC-1k's) | 0 | [DOC-1](jobs/DOC-1_markdown_document_object.md) | worker |

## JoyBrush (154)

| ID | Item | Points | Source | Who |
|---|---|---|---|---|
| ATL-a | Owner's long paint session on the Note 9, then the Note 20 (wet sheet, Fast vs Detailed water) | 2 | [ATLAS-SOLID](jobs/ATLAS-SOLID_never_refuse.md) | owner |
| ATL-b | Raise the paint room (`MEDIA_RAM_SHARE`) now that streaming saves landed | 3 | [ATLAS-SOLID](jobs/ATLAS-SOLID_never_refuse.md) | worker |
| ATL-e | Water speed steps 1-3 (cheap tilt path, 4x4 running water, step only moving water) | 5 | [ATLAS-SOLID](jobs/ATLAS-SOLID_never_refuse.md) | worker |
| ATL-f | Measure the wet sheet's 218 MB graphics memory on a smaller phone | 2 | [ATLAS-SOLID](jobs/ATLAS-SOLID_never_refuse.md) | worker |
| ATL-g | Wet-sheet small fixes, ledger section C (C2 done 12-09) | 2 | [ATLAS-SOLID](jobs/ATLAS-SOLID_never_refuse.md) | worker |
| ATL-h | Long mixed session reading the incidents log for other lost-square causes; tile seam at re-lit thick paint | 2 | [ATLAS-SOLID](jobs/ATLAS-SOLID_never_refuse.md) | worker |
| OIL-a | Owner looks: heaped paint, crossings, varied hairs | 2 | [OIL-KNIFE](jobs/OIL-KNIFE_real_knife_and_glop.md) | owner |
| OIL-c | Hover outline seen with a real S Pen (window check done 12-09) | 1 | [OIL-KNIFE](jobs/OIL-KNIFE_real_knife_and_glop.md) | owner |
| SEL-a | Owner's try of paint selections on the Note 20 | 1 | [SEL-PAINT](jobs/SEL-PAINT_move_copy_paint.md) | owner |
| SEL-b | Paint crossing editable lines on the same tiles (P7, refused today) | 5 | [SEL-PAINT](jobs/SEL-PAINT_move_copy_paint.md) | worker |
| SEL-c | Paint clip: a brush paints only inside a paint selection (H4 / P9) | 5 | [SEL-PAINT](jobs/SEL-PAINT_move_copy_paint.md) | worker |
| SEL-d | Dim the rest outside a selection (G7 / SEL-C3, needs the compositor hook) | 5 | [SEL-PAINT](jobs/SEL-PAINT_move_copy_paint.md) | worker |
| SEL-e | Bend on the ring (G12) and resting thumb count (G15) | 3 | [SEL-PAINT](jobs/SEL-PAINT_move_copy_paint.md) | worker |
| TWN-a | Owner look at live tweens | 1 | [TWEEN-LIVE](jobs/TWEEN-LIVE_play_and_export_tweens.md) | owner |
| MED-a | Large water brush 10-20x faster without changing the look (no coarser grid) | 13 | [MEDIA-SPEED](jobs/MEDIA-SPEED_large_brushes.md) | worker |
| MED-b | 512 px oil (500-900 ms a stroke) | 5 | [MEDIA-SPEED](jobs/MEDIA-SPEED_large_brushes.md) | worker |
| MED-c | Big knives speed: each paste step is now 0.8-1.5 ms on the Note 9 (12-11), but a blade steps every 0.13 mm, so a fast Scraper scribble is still ~3,600 steps (1-5 s). Next: paired steps with bands (2 passes a step, not 3), the brush pass's fixed cost | 2 | [MEDIA-SPEED](jobs/MEDIA-SPEED_large_brushes.md) | worker |
| MED-e | Large brushes on the Note 20 | 2 | [MEDIA-SPEED](jobs/MEDIA-SPEED_large_brushes.md) | worker |
| PAP-a | S21: owner paints with the 40 papers and flags each (Keep / Maybe a pack / Don't like) | 3 | [JB-PAPER-RES](jobs/JB-PAPER-RES_resolution_evaluation.md) | owner |
| PAP-b | Remove, pack or shrink papers by his picks | 3 | [JB-PAPER-RES](jobs/JB-PAPER-RES_resolution_evaluation.md) | worker |
| PAP-c | Phone decode of grey JPEG heights; final ids; brush and save/export checks | 3 | [JB-PAPER-RES](jobs/JB-PAPER-RES_resolution_evaluation.md) | worker |
| DRG-a | Owner try of brush-button drag with finger and S Pen | 1 | [BRUSH-DRAG](jobs/BRUSH-DRAG_brush_button_drag_and_vector_defaults.md) | owner |
| DRG-e | Editing a very large soft line is refused: one 300 px Soft airbrush wash = 749 unit + 408 composed tiles (~289 MB) over the 192 MB `LineEditBudget` (Note 9 queue 75, 12-09); edit it in batches or a smaller footprint (engine). **Built 12-10, landed 507e5bbbc:** the lines under an edit are drawn batch by batch, each kept only on the batch's tiles (LineTileClip, LineTileClipTest); Fold queue 83 PASS (52 tiles); Note 9 queue 84 (204 tiles) FAIL "Recorded replay returned borrowed or aliased source names": a single-line edit, so the batches never run; an older ownership fault the size refusal hid. Diagnostic naming the holder owed on the Note 9 (queue 89), then the fix **12-11:** queue 89 (Note 9) refused one step earlier, in the composer: "Recorded composition scratch aliases a borrowed owner" (glGen reissued a name an owner list still holds). Not reproduced on the host (3 driver orders, softair, paper, chunked dabs); landed 9841d0de7: the composer now logs which owner holds the name. Note 9 queue 343 owed; the fix targets the owner it names. **12-11 queue 343:** the bench started and logged nothing more for 12 min (no row, no alias report): inconclusive. **6c274535f:** 343 was silent because the home screen came to front and the bench waited forever for a surface; it now gives up in 60 s with a row and logs the screen's state. Fixed one real stale owner (thumbTex kept a deleted name when new storage was refused); not shown to be the 89 cause. Note 9 queue 344 owed. | 1 | [BRUSH-DRAG](jobs/BRUSH-DRAG_brush_button_drag_and_vector_defaults.md) | worker |
| DRG-d | Slice / Smudge on touched line sections (K25 smudge split, SLICE-SMUDGE) | 8 | [JB roadmap](joybrush/ROADMAP.md) | worker |
| BUI-a | Owner tries the one brush editor with the S Pen | 1 | [BRUSH-UI](jobs/BRUSH-UI_one_brush_editor.md) | owner |
| BUI-b | Hover outline and picture-tip stroke with a real pen; find "pattern has to be set" refusal | 2 | [BRUSH-UI](jobs/BRUSH-UI_one_brush_editor.md) | worker |
| BUI-d | Rest of the card: items 1, 2, 4, 6, 7 seen on the Note 9; item 5 design picked | 3 | [BRUSH-UI](jobs/BRUSH-UI_one_brush_editor.md) | worker |
| IMP-a | Krita fast strokes vanishing: **fixed and proven 12-11** (speed axis confirmed in Krita's source, replayed fast stroke keeps Krita's width, jb-core 3246/0). Left: re-import Val's V2 on a phone and draw fast | 1 | [BRUSH-IMPORT](jobs/BRUSH-IMPORT_bring_in_brushes.md) | worker |
| IMP-b | A real Procreate brush file imports | 3 | [BRUSH-IMPORT](jobs/BRUSH-IMPORT_bring_in_brushes.md) | worker |
| IMP-c | Two more Krita sets (owner downloads) and owner's try | 2 | [BRUSH-IMPORT](jobs/BRUSH-IMPORT_bring_in_brushes.md) | owner |
| IMP-d | Pack brushes on the phone (shelf, choose, paint) | 1 | [BRUSH-IMPORT](jobs/BRUSH-IMPORT_bring_in_brushes.md) | worker |
| JBR-a | Owner look at JoyBrush on brand, and the Look-sheet calls | 1 | [UI-JBRAND](jobs/UI-JBRAND_joybrush_on_brand.md) | owner |
| JBR-b | Look-sheet trims from his calls | 2 | [UI-JBRAND](jobs/UI-JBRAND_joybrush_on_brand.md) | worker |
| JBR-c | Real S Pen water stroke and real tilt; layer options cross/tick check | 2 | [UI-JBRAND](jobs/UI-JBRAND_joybrush_on_brand.md) | worker |
| ART-a | Owner look at the JoyBrush art on a phone | 1 | [ART-1](jobs/ART-1_fable_joybrush_art.md) | owner |
| ART-c | Selection row's brush icon | 1 | [ART-1](jobs/ART-1_fable_joybrush_art.md) | worker |
| WC-a | Owner draws editable watercolour lines with the S Pen and judges the wash | 1 | [WC-COMPLETE](jobs/WC-COMPLETE_watercolour_line_finish.md) | owner |
| L2 | Watercolour atlas parity with a fixed simulation clock. **Built 12-11, landed f63ebcf24:** `MediaSimClock` seam (the app never sets it), `mediaAtlasLedgerProbe` runs on a fixed clock and reports `parityProved` (roomy vs squeezed with the park, 0 differing tiles); `MediaSimClockTest` failed first. Queue 91 (any device) owed: the pixel parity that proves T2/T3 **12-11:** queue 91 started nothing (script quoted the brush). Queue 93 (any) owed. **12-11 queue 93:** scripts fixed; oil-round parityProved (18 evictions, 0 differing); wc-round and wc-wash ran 672/672 frames with 0 differing but never parked or evicted, so nothing was squeezed and parity is unproven: open. **141d5210a:** queue 93's watercolour went to the wet sheet (no atlas at all); the probe now turns the sheet off for its runs, draws a stroke of 47 tiles against 23 slots, and never passes a run that squeezed nothing. Queue 97 (any) owed. (With the wet sheet on, ordinary watercolour never uses the atlas.) | 1 | [JB roadmap](joybrush/ROADMAP.md) | worker |
| L4b | Owner look at last-view thumbnails | 1 | [JB roadmap](joybrush/ROADMAP.md) | owner |
| L5 | Owner's own S Pen on the symmetry line | 1 | [JB roadmap](joybrush/ROADMAP.md) | owner |
| L6 | Unibrush: real-driver probe, retry after failed commit, failing engine init, speed, Note 20 | 5 | [JB roadmap](joybrush/ROADMAP.md) | worker |
| L10a | Note 9 acceptance sweeps: Boards / Tile / Sprite, dark-canvas contrast, physical pencil quality | 3 | [JB roadmap](joybrush/ROADMAP.md) | worker |
| L10b | Owner acceptance: clips UI (U1-U8), frame duplicate, Covers / Carries / Leans | 2 | [JB roadmap](joybrush/ROADMAP.md) | owner |
| L11 | Audits still owed: brush imports, representative device workloads (PERF-PORTFOLIO) | 2 | [JB roadmap](joybrush/ROADMAP.md) | worker |
| L12 | JoyBrush STATE rows and Joybot help mappings | 2 | [JB roadmap](joybrush/ROADMAP.md) | worker |
| LIVE | Live capture source (JB-5.20d): captured physical scene activation with save, undo, export gates | 13 | [JB roadmap](joybrush/ROADMAP.md) | worker |
| K26 | Lines over realistic paint (ordered layer/operator connection) | 8 | [JB roadmap](joybrush/ROADMAP.md) | worker |
| EXP | Phone re-check: refused export leaves no empty file; the three export risk fixes | 1 | [JB roadmap](joybrush/ROADMAP.md) | worker |
| PLAIN | Phone look at plain error words | 1 | [JB roadmap](joybrush/ROADMAP.md) | worker |
| BRD | Board residual acceptance (K / K10 / G7a visuals) | 3 | [JB roadmap](joybrush/ROADMAP.md) | worker |
| SET-a | S8 + brush set: Proto Pencil 2 verdict, which brushes stay, the Unibrush name | 2 | [ROADMAP S table](ROADMAP.md#waiting-on-the-owner) | owner |
| SET-b | A brush with a loaded texture. **Built 12-10, landed 507e5bbbc:** Sponge (joybrush/brushes/sponge, grain picture sponge_256.png, also a Unibrush grain choice); its phone look owed **12-11:** queue 86 lineParity counted one line per symmetry copy (the phone's saved guide was on; bench forced none only on plain cases). Landed 30f7b74bc: lineParity sets the run's symmetry at pen-down and counts lanes. Queue 94 (any) owed. **12-11 queue 94:** Sponge alone PASS (lanes 1, one line, recolour/replay match); under a mirror (2 lanes) "Replayed pixels differ from the original stroke": open. **Fixed 92a1514cc:** a mirrored copy's record now keeps its lane frame (StrokeLaneFrame, StrokeCodec v7; files without copies stay v6), so its replay draws the dabs its lane drew (SymmetryReplayParityTest failed first). Queue 98 (any) owed. | 1 | [JB roadmap](joybrush/ROADMAP.md) | worker |
| DOC-1h | Document board kind: aspect, fills, finger scroll, paint over, export. **12-11 Note 9 (105, 107, build fd5f4e6a1):** board made from Tools, page drawn with the file's words, a short page pans, the drawing reopens after save (reopen bug fixed fd5f4e6a1). Left: a long page scrolling under a finger (1), a pen stroke over the page (1; adb's stylus arrives as a finger), the exported picture (1) | 3 |
| DOC-1i | Hidden-UI taps: play animation (per-board loop/hold), toggle tile, scroll documents | 5 | [DOC-1](jobs/DOC-1_markdown_document_object.md) | worker |
| DOC-1r | JoyBrush document board: Lock (locked scrolls, unlocked moves/resizes) and Collapse to a small icon a tap reopens (owner addition 12-10) | 2 | [DOC-1](jobs/DOC-1_markdown_document_object.md) | worker |

## VisLab (6)

| ID | Item | Points | Source | Who |
|---|---|---|---|---|
| VL-a | Owner tries R1-R16 and signs off | 3 | [VisLab roadmap](VISLAB_ROADMAP.md) | owner |
| VL-f | R1 audit (needs a recording) and R2 audit (Android 12+) | 2 | [VisLab roadmap](VISLAB_ROADMAP.md) (12-09 R2: Tab S8 run inconclusive, adb taps passed even through a full-opacity control window; needs a real finger) 12-10 R1 scripted entry (queue 1001, Note 9): stopped at its precondition, Android asks 'Start now' before a screen recording (PROJECT_MEDIA not allowed) and the queue never taps it; R1 needs the owner to tap Start now, or his call to allow capture without asking. R2 stays owed to a real finger (adb input bypasses obscured-touch filtering). | worker |
| VL-h | S25: should a look's sprite pictures live in the Joy Creator folder | 1 | [ROADMAP S table](ROADMAP.md#waiting-on-the-owner) | owner |

## TextLab (10)

| ID | Item | Points | Source | Who |
|---|---|---|---|---|
| TX-c | T12: owner's verdicts on the looks | 2 | [TextLab roadmap](TEXTLAB_ROADMAP.md) | owner |
| TX-d | S24: the wing's real name | 1 | [ROADMAP S table](ROADMAP.md#waiting-on-the-owner) | owner |
| TX-e | Owner's own phone try (room, door, Edit in TextLab, Joybot) | 1 | [TextLab roadmap](TEXTLAB_ROADMAP.md) | owner |
| TX-f | Look quality: fire toward the photograph (waiting on the owner's reference photo; water with splashes is built) | 5 | [TEXT-1](jobs/TEXT-1_textlab.md) | worker |
| DOC-1m | VisLab look as a document page background: LANDED 12-11 (drawer row of look stills, look under the words on the page colour or on the video, moves with the song or clip sound; emulator 48751490841 every check PASS, DocVisBackTest PASS on the Pixel 4); a Note 9 look owed | 1 | [DOC-1](jobs/DOC-1_markdown_document_object.md) | worker |

## Avatar/puppets/SpriteLab (45)

| ID | Item | Points | Source | Who |
|---|---|---|---|---|
| AVA-a | Owner's Note 20 hands-on pass of Avatar Studio | 2 | [AVA-1](jobs/AVA-1_avatar_studio_redesign.md) | owner |
| AVA-b | Phone check of the 14 built-not-phone-tried parity rows (lids, mouth, angles, shapes, round, map, stances, pins, hold, onion, body angles, show-off, menu) | 3 | [Avatar PARITY](avatar/PARITY.md) | worker |
| AVA-h | Video with a key colour, phone run (test `AvatarKeyVideoTest`, 12-11). Fold run (ava-dhv-device): Studio opened Topps on one key-green clip, but the test read the export's bare folder name as a path (0 bytes): fixed to look it up in the folder (Emu.exportedFile). Re-queued on the Note 9 | 2 | [Avatar PROGRESS](avatar/PROGRESS.md) | worker |
| AVA-i2 | A small starter set of bodies and faces for the guided path (art, Fable specialist or the owner's drawings; plus the picker Joybot shows) | 3 | [AVA-1](jobs/AVA-1_avatar_studio_redesign.md) | worker |
| AVA-k | Send one part to JoyBrush and back (owner's idea). **12-10:** JoyBrush half landed (PartReturn, "Back to Avatar" row); the Avatar receiver is left | 5 | [AVA-1](jobs/AVA-1_avatar_studio_redesign.md) | worker; Avatar half built 12-10, cloud-proven, branch claude/ava-k-avatar-half-20261210; points stay until the JoyBrush half and a Note 9 round trip |
| AVA-m | One versioned rig through Studio import, save/reopen, preview, export on a device | 2 | [AVA-1A](jobs/AVA-1A_avatar_round10_review.md) | worker |
| FACE1-a | Live face in the phone room on the Note 9 | 2 | [FACE-1](jobs/FACE-1_face_capture.md) | worker |
| FACE1-b | One-sided smile from the mouth points: built 12-09, a real half smile on the Note 9 owed | 1 | [FACE-1](jobs/FACE-1_face_capture.md) | worker |
| FACE1-c | Studio "From video" (`VideoFaceSweeper`) on the face stage: built 12-09, a clip with a face on the Note 9 owed | 1 | [FACE-1](jobs/FACE-1_face_capture.md) | worker |
| FACE1-d | Studio Record in passes (hold Record for the parts): built 12-09, the Note 9 try owed | 1 | [FACE-1](jobs/FACE-1_face_capture.md) | worker |
| FACE2-a | Owner's verdict on face masks and poses | 1 | [FACE-2](jobs/FACE-2_face_mask_and_poses.md) | owner |
| FACE2-c | Note 9 with a real face: Test with your face turns the head, Make the face captures, Start from your face, See it at bends the head (poses screens built and emulator-proven 12-10) | 1 | [FACE-2](jobs/FACE-2_face_mask_and_poses.md) | worker |
| SHR-a | A real shrug in the phone room on the Note 9, with the body model's cost | 2 | [SHRUG-1](jobs/SHRUG-1_shoulder_shrugs.md) | worker |
| SHR-b | Drift after a one-sided shrug; half shrug from a head tilt: one-ear cause fixed 12-09, a real one-sided shrug owed | 1 | [SHRUG-1](jobs/SHRUG-1_shoulder_shrugs.md) | worker |
| ANI-d | S11: screenshot of the overlapping corner widget; "Everything" chip? | 1 | [ROADMAP S table](ROADMAP.md#waiting-on-the-owner) | owner |
| AVA-p | Stage side buttons vs the pilot (12-09): look, pick and onion now only where a selection shows, Flip added on Perform (built, JVM-proved, phone look owed). Still differs: the pilot's bend-mesh grid button has no phone equivalent (needs a mesh overlay in the stage GL); decide build or keep | 1 | [Parity pass 12-09](avatar/PARITY_AUDIT_20261205.md) | worker |
| AVA-w | Avatar emulator, Scene group: 13 classes that fail in the every-class run (12-11, a264ae854): SceneHaze, SceneVideo, SceneRoom (Topps handed in twice), SceneVoice, SceneEdge, SceneLife, SceneExport (Send to Studio stacked above the go button), SceneLoadRace (the performer handed Topps twice), SceneTake, SceneWalk (crash), SceneFolder, SceneUi, ScenePickers. The two marked are treated as app bugs. A rerun with a clean start per class is going (some may be what the class before left behind) | 6 | [AVA-1](jobs/AVA-1_avatar_studio_redesign.md) | worker (tween-finish) |
| AVA-x | Avatar emulator, other 9 classes failing in the every-class run (12-11, a264ae854): Cards (path tabs, Left arm), FirstRunDoor, FitMenu (Arrange Size slider), TakeVoice (clock), BlinkShots (Eyes card), BodyMap, PoseKeysLooks, X6Popup, KeyVideo (SIGILL crash again). 12-11 (build-speed): FitMenu, BlinkShots, BodyMap were stale tests, fixed and landed 4832c5d69 (each proven by its own single-class run); FirstRunDoor and PoseKeysLooks were state left by the class before (tween-live's clean start per class); KeyVideo's x86 SIGILL is deterministic, skipped on x86 (e240cb790), device run queued. Still red: Cards (omnibus of stale checks: path tabs moved to MapHeader, stage framing), TakeVoice (the sound resyncs from the take clock on the slow emulator; assert against the take clock), X6Popup (a pass now ends when Studio stops, 118e62c9c; tap Record only if a pass is still on), LaneH (chip scale in 180 ms, likely emulator timing) | 4 | [AVA-1](jobs/AVA-1_avatar_studio_redesign.md) | build-speed |
| AVA-q | Side-by-side pass still owed on Layers, arm and eye Set up, the chair/new-scene sheet (menu, export, Joybot sheet, meadow scene done 12-09: menu and Joybot sheet match); each gap becomes a row (queued as entry 141-ava-q-side-by-side 12-10: shots on one device plus a contact sheet; the owner judges) | 3 | [Parity pass 12-09](avatar/PARITY_AUDIT_20261205.md) | worker |

## Joybot (49)

| ID | Item | Points | Source | Who |
|---|---|---|---|---|
| BOT1-a | With a key: free-model fallback, borrowed eyes, add_media, relink, ducking, add_marker undo, offline wording | 3 | [BOT-1](jobs/BOT-1_joybot_owed.md) | worker |
| BOT1-b | S14: an OpenRouter key on the PC (or about $10 credit) | 1 | [ROADMAP S table](ROADMAP.md#waiting-on-the-owner) | owner |
| BOT1-c | S16: try Joybot hands-free with his own voice, and with OpenAI | 1 | [ROADMAP S table](ROADMAP.md#waiting-on-the-owner) | owner |
| BOT2-a | Ask the 79 new / corrected help answers on a phone | 2 | [BOT-2](jobs/BOT-2_joybot_everywhere.md) | worker |
| BOT2-c | Each room's idea buttons on a phone | 2 | [BOT-2](jobs/BOT-2_joybot_everywhere.md) | worker |
| BOT2-d | Joybot buttons in the Avatar room, Capture and the Library: built and emulator-passed 12-10 (Library dock, Capture header; Avatar had one); phone look owed | 1 | [BOT-2](jobs/BOT-2_joybot_everywhere.md) | worker |
| BOT2-f | Mouse / S Pen hover look | 1 | [BOT-2](jobs/BOT-2_joybot_everywhere.md) | worker |
| BOT3-a | Live free-model benchmark | 2 | [BOT-3](jobs/BOT-3_joybot_trust.md) | worker |
| BOT3-b | Phone checks with a live model | 2 | [BOT-3](jobs/BOT-3_joybot_trust.md) | worker |
| BOT3-c | Revision guard for VisLab and JoyBrush (built 12-09 `RoomShape`; a live-model check owed) | 3 | [BOT-3](jobs/BOT-3_joybot_trust.md) | worker (Joybot lane) |
| BOT3-d | Read the request-size log | 1 | [BOT-3](jobs/BOT-3_joybot_trust.md) | worker |
| BOT4-a | Phone checks of the new reach still owed: the naming drawer (clip drawer did not open in 335/338), the Capture status answer (free model answered "On it..."), recipes row/chip. Routes proven 12-11 (Take me there lands on Smart Detection and Remote, entry 338) | 1 | [BOT-4](jobs/BOT-4_joybot_reach.md) | worker |
| BOT4-i | Real-phone look at Joybot's JoyBrush hands (recolour shows the new colour, trace, radial guide; the emulator's software GPU proved the rest) | 1 | [BOT-4](jobs/BOT-4_joybot_reach.md) | worker |
| BOT4-d | Placed reference pictures: the open drawing goes to the picture model, result on its own layer (built 12-10); a live-model check owed | 1 | [BOT-4](jobs/BOT-4_joybot_reach.md) | worker |
| BOT4-e | Sprite background bake and export: bake_sprite_sheet (SpriteLab's Bake) and sprite_to_gif both built and emulator-passed 12-10; phone check owed | 1 | [BOT-4](jobs/BOT-4_joybot_reach.md) | worker |
| BOT4-f | Avatar: Joybot's four room tools built 12-10 (characters, open, pose/head, mic; emulator 18 checks + fault): a real voice on his phone with avatar_mic, and the mic-refusal wording seen | 1 | [BOT-4](jobs/BOT-4_joybot_reach.md) | owner |
| BOT4-g | Naming: all built (12-04 b5ab52949, 6e4e02d1c: rename in every drawer, sprite bars use the sheet name, sounds their file, name chip on the main strip, named relink lists and care report); phone look of rename + name chip owed | 1 | [BOT-4](jobs/BOT-4_joybot_reach.md) | worker |
| BOT4-h | S15: confirm paid-picture defaults (Klein, always ask, read-aloud) | 1 | [ROADMAP S table](ROADMAP.md#waiting-on-the-owner) | owner |
| BOT5-a | Owner phone look at Joybot's character (flick, rest, pencil, options, pop-up flight, ring heat) | 1 | [BOT-5](jobs/BOT-5_joybot_character.md) | owner |
| BOT5-b | Sprite sheet v6 | 3 | [BOT-5](jobs/BOT-5_joybot_character.md) | worker |
| BOT5-c | Idle fix seen on a device | 1 | [BOT-5](jobs/BOT-5_joybot_character.md) | worker |
| BOT5-d | Fly to his corner and show-off moves: built to his picks 12-10, phone look owed | 2 | [BOT-5](jobs/BOT-5_joybot_character.md) | worker |
| BOT6-a | A real Claude Code / Codex / OpenCode / Hermes run with his own login | 1 | [BOT-6](jobs/BOT-6_bring_your_own_ai.md) | owner |
| BOT6-b | S17: ask Anthropic in writing about starting a person's Claude Code | 1 | [ROADMAP S table](ROADMAP.md#waiting-on-the-owner) | owner |
| BOT6-c | Door half on the phone | 2 | [BOT-6](jobs/BOT-6_bring_your_own_ai.md) | worker |
| BOT6-d | Claude Code and Codex talk half (after S17 / written terms) | 5 | [BOT-6](jobs/BOT-6_bring_your_own_ai.md) | worker |
| BOT7-a | Owner's OK on Joybot's lobby colours | 1 | [BOT-7](jobs/BOT-7_lobby_wizard_and_room_colours.md) | owner |
| BOT7-b | "Sprite (edit one)" landing, model-picked trick, connected-AI checks | 2 | [BOT-7](jobs/BOT-7_lobby_wizard_and_room_colours.md) | worker |
| FX1-a | Owner look at the carry-between-rooms show; his say on VisLab and TextLab routes | 1 | [FX-1](jobs/FX-1_joybot_carries_it_between_rooms.md) | owner |
| FX1-b | Carry show on tablet, landscape, unfolded Fold. **Emulator half done 12-11** (tablet33 both ways round, phone33 sideways; carry_show_wide): the question had two Joybots (the kit's PICK seats one on the card's last row beside the show's; with the show it is the kit's list without him) and the show's own Joybot was dimmed and frosted behind the kit's window (cleared after show); the card is measured inside the kit's full-screen window and lifted when he has no room. Left: the Fold unfolded on the device | 1 | [FX-1](jobs/FX-1_joybot_carries_it_between_rooms.md) | worker |
| CJ-8 | Phone check: Joybot re-reads when the project changed under it (cloud run 47243940307) | 1 | [ROADMAP cloud table](ROADMAP.md#stranded-cloud-job-work-from-12-03-landed-on-joy-creator-12-04-c4dc3ae23) | worker |
| DOC-1n | Help topics, hover labels, STATE rows. **12-11: help topics in 13 languages** (library_document, capture_prompter, studio_document, joybrush_document_board; run-language 4115/0), hover labels clear (UI gate), STATE rows name them. Left: one answer seen in Joybot's chat on a phone | 1 | [DOC-1](jobs/DOC-1_markdown_document_object.md) | worker |

## Lobby/first-run (19)

| ID | Item | Points | Source | Who |
|---|---|---|---|---|
| DR2-a | S18: pick front-door parts, or say "build the reels" | 1 | [ROADMAP S table](ROADMAP.md#waiting-on-the-owner) | owner |
| DR2-b | Lobby redesign / room reels built and phone-verified | 8 | [DOOR-2](jobs/DOOR-2_lobby_landing.md) | worker |
| DR2-c | Device rest: VisLab look card with a real folder | 1 | [DOOR-2](jobs/DOOR-2_lobby_landing.md) | worker |
| DR2-d | Device rest: wordmark reserve on the Fold cover (~411dp); Fold grey hero box gone | 1 | [DOOR-2](jobs/DOOR-2_lobby_landing.md) | worker |
| DR2-e | Nav spec rest: AI and transcribe live-strip pills seen running; palette and fan on a real phone (touch, hover labels, Frost); wide (tablet) lobby. **12-11 Frost half proven on the API 33 emulator (`phone33`, Frost turned ON; default is OFF):** the lobby behind the fan goes from sharp to blurred (Laplacian variance 298 -> 0.7) and behind the palette likewise (run 48757382090 vs 48755586675; shots in tasks/screens/dr2e-frost-20261211). **Wide lobby seen 12-11 on the tablet emulator (new `tablet33` profile, 2560x1800, API 33; runs 48758715084 Frost ON, 48758736547 OFF, 48758757976 API 29):** the fan opens and arcs correctly at width and Frost blurs the whole lobby behind it; the palette ran edge to edge across the full 2560 px; centred 640 dp column since 12-11 (TAB-e). Left: touch and hover labels on a real phone | 2 | [DOOR-2](jobs/DOOR-2_lobby_landing.md) | worker |
| DR3-a | S5: the intro text | 1 | [ROADMAP S table](ROADMAP.md#waiting-on-the-owner) | owner |
| DR3-c | Fresh-install pass on a real phone (second app id on the Note 9); STATE section 8 | 1 | [DOOR-3](jobs/DOOR-3_first_run.md) | worker |
| DR3-d | Joybot first-run guide and tours (the owner's own job) | 2 | [BOT-5](jobs/BOT-5_joybot_character.md) | owner |
| DR4-a | Paint on this frame: painted layer with a real pen; owner's tries incl. send-to-existing | 1 | [DOOR-4](jobs/DOOR-4_interwoven.md) | owner |
| DR4-c | Open a real shared drawing after share-in: **done 12-10** (emulator sharein_real_drawing: a drawing Joy Brush wrote, given a new id, shared in, filed by name, opened in Joy Brush as that drawing) | 0 | [DOOR-4](jobs/DOOR-4_interwoven.md) | worker |
| DR4-d | Export a picture-only project and check the file matches the preview shape: **done 12-10** (emulator nofilm_export: preview 1.600, export 1600x1000 from a 1600x1000 first photo) | 0 | [DOOR-4](jobs/DOOR-4_interwoven.md) | worker |
| HERO | Owner look at the sharp lobby hero clips on the Note 20 | 1 | [HERO-1](jobs/HERO-1_sharp_lobby_hero_clips.md) | owner |

## FadCam freedom (54)

| ID | Item | Points | Source | Who |
|---|---|---|---|---|
| FR1-f | Rebuild the remaining FadCam-derived screens (27.4% of app lines still the fork's; Home recorder first; cards: REB-CAM, REB-REC, REB-REMOTE; REB-TRASH store rewritten 12-10; Capture and the player landed 12-10; Note 9 looks owed; left: REB-REMOTE, engine split) | 6 | [FREE-1](jobs/FREE-1_fadcam_inventory.md) | worker |
| FR1-g | Licence position: letter to the FadCam author, trademark search | 2 | [ROADMAP top 25](ROADMAP.md#from-the-plans-ledger-the-top-25-given-homes-10-28) | owner |
| FR1-h | Classic Records / Trash / Studio list stay as FadCam-looking compare copies behind the Classic rows: restyle or retire them? | 1 | [FREE-1](jobs/FREE-1_fadcam_inventory.md) | owner |
| FR1-l | Icon pickers still offered two FadCam icons: Minimal (FadCam's red-eyed mascot, home-screen name "FadCam") and Alternative (FadCam's detective-camera logo); four launcher entries were named "FadCam" / "FadCam ++". Retired and renamed 12-09 (AppIconChoicesTest 23/23, fails on the old code); picker seen on a phone | 1 | [FREE-1](jobs/FREE-1_fadcam_inventory.md) | worker |
| FR1-lens | Capture lens row (owner 12-10): small camera icons beside flip, one per lens, active one in colour, marked front / wide / tele / ultra-wide, tap to switch; a shared view Remote reuses (with the record button) | 1 | [REB-CAM](jobs/REB-CAM_camera_recorder_rebuild.md) | free1-ui1 |
| FR1-lens2 | Open lenses that phones expose only under the main back camera (Camera2 physical ids, API 28+) in the recorder engine, so every lens in the row can switch; needs the Note 9 recording-safety test before and after. Until then those lenses show dimmed with the reason | 1 | [REB-CAM](jobs/REB-CAM_camera_recorder_rebuild.md) | free1-ui1 |
| REC-dbl | Recorder double start (owner Note 20 can hit it): while a take is STARTING, the camera-opened callback and a preview surface change each posted startRecording; two sessions, the second closed the first, every take on the Z Fold 4 came out 0.0 s (queue 287). Fix: TakeStartGate, once per take (claude/rec-double-start; JVM fail-first 1/6 -> 6/6); owed: emulator, Fold re-walk, Note 9 safety | 0 | [REB-CAM](jobs/REB-CAM_camera_recorder_rebuild.md) | free1-ui1 |
| REC-uw | Tab S8 Ultra-wide (direct camera id 2) takes fail: "Camera device error: 4" 1.2 s into a 1080p take, 0.0 s file left (queue 289). Find the cause (size/AF/stream combination), and on any camera error during a take's first seconds fail over instead of leaving an empty file | 1 | [REB-CAM](jobs/REB-CAM_camera_recorder_rebuild.md) | free1-ui1 |
| FR2-a | S1: confirm the permanent app id `cc.joycreator.app` | 1 | [ROADMAP S table](ROADMAP.md#waiting-on-the-owner) | owner |
| FR2-b | Remaining recording-fallback names; old-folder mover proven on the Play app | 3 | [FREE-2](jobs/FREE-2_names_and_ids.md) | worker |
| FR2-c | Watermark and package-name decisions | 1 | [FREE-2](jobs/FREE-2_names_and_ids.md) | owner |
| FLD-a | Note 9: motion-started take, Detect / loud marks, front and back as two files | 2 | [FOLD-1](jobs/FOLD-1_fold_fadcam_features_in.md) | worker |
| FLD-c | On sound learns the room (built 12-09, 27/27 host checks): Note 9 check that it pauses in a quiet room and starts on talk | 1 | [FOLD-1](jobs/FOLD-1_fold_fadcam_features_in.md) | worker |
| FLD-d | Story Board: build to the owner's picks (locked 12-10: L1 A3 B2 C2 D2 E2 F2 G2 H3-inverted I3 J2). **Built 12-10**: board screen (named boards, numbered cards, hold-to-drag, tags, search, note cards, story strip, Send to Studio with notes as marks, Library door; emulator storyboard_screen 19/19) and the Detect pass (Detect's Story Board button opens its own board; Pin to Story Board in Detect's batch sheet, Detect's labels as tags; snapshot cards with picture and name; Send sends each moment's recording with a mark at the moment; emulator storyboard_detect 13/13). Left: a Note 9 look of both | 1 | [FOLD-1](jobs/FOLD-1_fold_fadcam_features_in.md) | worker |
| FLD-d2 | Story Board top bar: **built 12-10** no ⋮; Search, Send to Studio, Joybot rightmost holding the old menu as buttons plus What is this? (emulator storyboard_screen) | 0 | [FOLD-1](jobs/FOLD-1_fold_fadcam_features_in.md) | worker |
| FLD-e | Multi-camera (a remote phone as a second camera): design page and build | 8 | [FOLD-1](jobs/FOLD-1_fold_fadcam_features_in.md) | worker |
| REM-fleet | Remote fleet view (owner 12-10, REB-REMOTE): several phones beside the one ring on the Remote screen (extra units pop up beside it, 2, 3, 4), each with its own battery/storage/memory arcs and camera row. NEW work, not built; shares the design with FLD-e (a remote phone as a second camera) | 5 | [REB-REMOTE](jobs/REB-REMOTE_remote_rebuild_smaller.md), [FLD-e](jobs/FOLD-1_fold_fadcam_features_in.md) | worker |
| REM-overlay | Screen-recorder floating helper overlay (fadrec `AnnotationService` bar and its webcam bubble; `FloatingControlsService` is never started) in the new style: camera-icons row for its webcam bubble and the shared record button (owner 12-10, REB-REMOTE). Built 12-10; seen on a cloud emulator and, 12-11, on the Note 9 (helper bar open: shared round record button idle, Webcam overlay row; entry 340); recording-state look and a real take (screen-capture consent, owner) owed | 2 | [REB-REMOTE](jobs/REB-REMOTE_remote_rebuild_smaller.md) | worker |
| REM-trust | Remote: "Trust this Wi-Fi" opt-in, settable on the PHONE ONLY (a browser can only see it; the server refuses /trust/* for browsers): OFF by default, tied to the network name (+ gateway when readable), plain-words warning that anyone on that Wi-Fi can watch, turns itself off on any other network; location permission asked only when it is switched on. Decision logic + browser refusal JVM-proven; the phone switch and permission ask are built (12-10, branch claude/reb-remote-phone, emulator-checked only); the phone + browser check is owed | 5 | [REB-REMOTE](jobs/REB-REMOTE_remote_rebuild_smaller.md) | worker |
| FLD-f | Annotation becomes a JoyBrush layer | 5 | [FOLD-1](jobs/FOLD-1_fold_fadcam_features_in.md) | worker |
| FLD-g | Dual-stream webcam file rolls over with the screen file: built 12-04 (9184f2980, run-dualstream 22/22 re-run 12-09); phone check with auto-split on a small size | 1 | [FOLD-1](jobs/FOLD-1_fold_fadcam_features_in.md) | worker |
| FLD-h | S9: the Camera label and Smart Detection chip colours | 1 | [ROADMAP S table](ROADMAP.md#waiting-on-the-owner) | owner |
| DOC-1d | Teleprompter overlay near the lens: reading line, size, margins, mirror, remembered place; never in the recording | 1 | [DOC-1](jobs/DOC-1_markdown_document_object.md) | worker |
| DOC-1e | Prompter scrolling: thumb, auto, speed scrubber, buttons, Bluetooth remote keys | 1 | [DOC-1](jobs/DOC-1_markdown_document_object.md) | worker |
| DOC-1f | Top ticker under the punch-hole (built, phone look owed) | 1 | [DOC-1](jobs/DOC-1_markdown_document_object.md) | worker |
| DOC-1g | Countdown, rehearse, Screen-mode hide or warn (built, phone look owed) | 1 | [DOC-1](jobs/DOC-1_markdown_document_object.md) | worker |
| DOC-1q | Capture: long-press-drag moves the speed bar anywhere; finger scrubs the prompter with momentum, the fling speed sets the bar (owner addition 12-10) | 1 | [DOC-1](jobs/DOC-1_markdown_document_object.md) | worker |

## Library/files/safety (26)

| ID | Item | Points | Source | Who |
|---|---|---|---|---|
| SAFE-a | One Note 9 sitting through the work-loss report's owed lists (SpriteLab, TextLab, VisLab, damaged drawing) | 3 | [SAFE-1](jobs/SAFE-1_work_loss.md) | worker |
| SAFE-b | J6: JoyBrush engine saves (wet paint owed at save time) | 5 | [SAFE-1](jobs/SAFE-1_work_loss.md) | worker |
| FILE-a | JoyBrush half of the Joy Creator folder: **built 12-11** (animation frame in the picture was done 12-09; "Use this view as the Library picture" built, jb-android 831/0; doc name on rename decided). Left: the Note 9 look of the new File-menu row and its picture | 1 | [FILE-1](jobs/FILE-1_folder_leftovers.md) | worker |
| FILE-b | Roots still outside the folder: old FadCam recordings bring-forward (owner call), JoyBrush working copies (engine team), Avatar scene drops, settings files; the two moved roots seen on a device | 3 | [FILE-1](jobs/FILE-1_folder_leftovers.md) | worker |
| FILE-c | Space batch fixes on a phone; Note 9 test leftovers cleaned | 2 | [FILE-1](jobs/FILE-1_folder_leftovers.md) | worker |
| PACK-a | Owner's first try of Joy packs | 1 | [PACK-1](jobs/PACK-1_joypacks.md) | owner |
| HYG1 | Land or record obsolete the tuft-tuning files and staged TWEEN review files | 2 | [HYG-1](jobs/HYG-1_main_folder_rescue.md) | worker |
| HYG3-a | Rule on the unlanded backup branches; remove landed branches and idle worktrees | 3 | [HYG-3](jobs/HYG-3_cleanup.md) | worker |
| HYG5-a | Whole-product STATE pass against the code. **12-10:** code pass done (84 old yellow/red rows: 62 hold, 6 corrected), sweep of features since 10-01 done (5 rows added). Left: the 16 rows code cannot settle (HYG-5 card) need a phone look | 1 | [HYG-5](jobs/HYG-5_state_sync.md) | worker |
| HYG5-b | Re-prove inherited "~" rows; fix stale rows. **12-10 desk pass done** (19 upgraded on code + tests, 3 corrected). Left: the 26 rows still marked "~" need a device look or a test each (listed in STATE with what is missing) | 1 | [HYG-5](jobs/HYG-5_state_sync.md) | worker |
| S3 | Rotate the old AI key and move `tasks/api.txt` out of the project | 1 | [ROADMAP S table](ROADMAP.md#waiting-on-the-owner) | owner |
| DOC-1c | Document object in the Library: **built 12-10** (card words, New document, share-in of files and words, plain editor that writes only on change; emulator all checks). Left: the rendered preview in the editor once DOC-1a/1b land (Note 9 queue 277/278 passed 12-10: card words clear of the mark, Open to the editor) | 1 | [DOC-1](jobs/DOC-1_markdown_document_object.md) | worker |
| LIB-trash | Library item sheet Move to Trash (armed, tapped again) closes the sheet and leaves a camera take where it was, on the new Trash code (Note 9 queue 344; no exception logged). Fix the cause, and any refusal tells the person why (toast or Joybot), never a sheet that just closes | 2 | [REB-TRASH](jobs/REB-TRASH_classic_trash_rewrite.md) | worker |

## App-wide UI (34)

| ID | Item | Points | Source | Who |
|---|---|---|---|---|
| DLG-a | Dialog kit: before/after shots per screen (12-10: every StudioDialog call names its kind, 228 calls incl. the Trash helper callers; tasks/audits/DLG_A_KINDS_20261210.md) | 1 | [UI-DIALOGS](jobs/UI-DIALOGS_joybot_dialogs.md) | worker |
| DLG-e | Owner's Note 9 look at the dialogs | 1 | [UI-DIALOGS](jobs/UI-DIALOGS_joybot_dialogs.md) | owner |
| TAB-a | VisLab moving look on a real tablet; two bottom panels on an upright tablet | 2 | [TAB-1](jobs/TAB-1_every_screen_size.md) | worker |
| TAB-b | Layer column floating anywhere: **built 12-11** (hold the grip, drag; docks near the right edge; jb-android 827/0). Left: a look on the test tablet | 1 | [TAB-1](jobs/TAB-1_every_screen_size.md) | worker |
| TAB-d | TextLab turns: unlock its portrait-only orientation and give it a sideways layout (found by TAB-c 12-11: it stays upright on a sideways phone or tablet) | 0 | [TAB-1](jobs/TAB-1_every_screen_size.md) | worker |
| TAB-e | Lobby search palette on a wide window: the card ran edge to edge across the 2560 px tablet (DR2-e wide shots, tasks/screens/dr2e-wide-20261211); keep it to the centred reading column Settings uses, phone upright unchanged. **Done 12-11:** `ContentColumn` on the palette; emulator palette_column tablet33 4/4 (48762629537), old build fails (48761211844), phone 3/3 (48760853555) | 0 | [TAB-1](jobs/TAB-1_every_screen_size.md) | worker |
| ICON-a | Wire icons into the remaining screens: JoyBrush brush settings (JoyBrush lane's files) and a Note 9 look of the 12-10 rest (floor fan, Settings Studio/Recording rows, Library Open in Studio; emulator run 48687530974 passed) | 1 | [ICON-1](jobs/ICON-1_icons_rooms_tools_boards.md) | worker |
| ICON-b | Draw the missing icons (Setup, Remote, Detect, Space, Recently deleted) | 3 | [ICON-1](jobs/ICON-1_icons_rooms_tools_boards.md) | worker |
| ICON-c | Owner look at the icons on a phone | 1 | [ICON-1](jobs/ICON-1_icons_rooms_tools_boards.md) | owner |
| UI1-a | Update sheets seen on a phone (mode popup passed on the Tab S8 12-09) | 1 | [UI-1](jobs/UI-1_app_ui_leftovers.md) | worker |
| UI1-d | About "View source" link call | 1 | [UI-1](jobs/UI-1_app_ui_leftovers.md) | owner |
| UI1-g | More German leftovers (Tab S8 12-09). Built 12-09 (e7997c5a9): Lobby pictures / Sharp / Hand-off rows translated in all 12 languages, French security strings, German Privacy Black Screen, Watermark preview date in the app's language. Still: the Security screen and Tab Lock sheet showed English on the tablet although German strings exist (does that screen ignore the app language?), and the theme name shows its raw id (`SettingsStatus.java:149`). Built 12-10 (61dd34047): cause found, the Tab Lock dialogs come from the bundled lock library whose 42 strings were English-only, now translated in all 12 languages; the Security screen's own 35 strings already had German; Settings names the theme in the app's language. Still: see German Security + Tab Lock on a device | 2 | [UI-1](jobs/UI-1_app_ui_leftovers.md) | worker |
| STY-a | Owner's call on the Joybot-thumb switch | 1 | [STYLE-1](jobs/STYLE-1_tickbox_and_palette.md) | owner |
| STY-b | JoyBrush board and selection colours; Avatar leftovers; Note 9 look | 3 | [STYLE-1](jobs/STYLE-1_tickbox_and_palette.md) | worker |
| HOV-a | Note 9 long-press label sample in each room; real mouse / S Pen hover | 2 | [HOVER-1](jobs/HOVER-1_hover_labels.md) | worker |
| HOV-b | Hover labels: custom-drawn canvas controls (JoyBrush engine views) and Avatar canvas handles; S Pen hover seen on a phone (12-10: pop-ups, overlays and 49 icon-glyph buttons done) | 1 | [HOVER-1](jobs/HOVER-1_hover_labels.md) | worker |
| PRV-a | Previews: Unibrush tips (JoyBrush lane) and a Note 9 look at the text-lane letters and VisLab look-strip stills (built 12-10) | 1 | [PREVIEW-1](jobs/PREVIEW-1_part_previews_everywhere.md) | worker |
| PERF-a | AUD-RAIN fix | 3 | [PERF-4](jobs/PERF-4_suite_audit.md) | worker |
| OWN-24 | The 24 owner decisions owed beyond S1-S20 (FUTURE_PLANS 2.12) | 3 | [ROADMAP top 25](ROADMAP.md#from-the-plans-ledger-the-top-25-given-homes-10-28) | owner |
| DOC-1b | Shared Android document drawer with strip cache (all hosts): Note 9 checks 79/80 pixel gates passed (strips = direct 0 px, same window twice, 16 strips for 3 screens); left: frame time measured on a real hardware-drawn view | 2 | [DOC-1](jobs/DOC-1_markdown_document_object.md) | worker |
| DOC-1l | Default document looks + Obsidian CSS subset (no remote loads): five looks seen on the Note 9 (check 79); left: a real Obsidian theme file as a test | 1 | [DOC-1](jobs/DOC-1_markdown_document_object.md) | worker |
| DOC-1p | Owner tries prompter, document board and Studio object | 2 | [DOC-1](jobs/DOC-1_markdown_document_object.md) | owner |
| DLG-f | Joybot sits slightly over the first word of the toast (banner) message, seen in emulator shot 03_gone_note (AvatarBackToDrawingTest): the words started 4 dp inside his body. Fixed 12-11 on branch worktree-agent-a02900ba7c49f9d95: the banner's margins now come from DialogGeometry (words start a 4 dp breath past his body); DialogKitJoybotClearTest fails first (121 banner checks) and passes (603/603; cloud tests run 48749715055 studio 354/0, build run 48750201267 ok); the other dialog types (corner, under, menu seats) had no overlap. Left: the owner's look at a toast with Joybot on the Note 9 (visual) | 1 | [UI-DIALOGS](jobs/UI-DIALOGS_joybot_dialogs.md) | owner |

## Play build (10)

| ID | Item | Points | Source | Who |
|---|---|---|---|---|
| SH1-a | Play smoke test of today's build, every wing | 2 | [SHOW-1](jobs/SHOW-1_play_build.md) | worker |
| SH1-b | Live person, speech and face tracking in the Play build | 2 | [SHOW-1](jobs/SHOW-1_play_build.md) | worker |
| SH1-c | Ship-time step: trim papers (S21) + move the extras into a downloadable pack; base under 200 MB (12-09: bundle measured 293.6 MB, papers 210.9 MB; owner ruling: all papers stay in until ship) | 3 | [SHOW-1](jobs/SHOW-1_play_build.md) | worker |
| SH1-d | Storage works without all-files access. **12-10 audited (TEXT-1):** one failure fixed (Joybot's B-roll bucket: Joy Creator folder pictures/videos + tags in app storage when there is no all-files access); left: one Play-build run | 1 | [SHOW-1](jobs/SHOW-1_play_build.md) | worker |
| S6 | Play developer account and 12 closed testers | 2 | [ROADMAP S table](ROADMAP.md#waiting-on-the-owner) | owner |

## Wave 1 (123)

The owner's picks from the after-ship list (12-09), moved to before launch. **Start these when the
current list runs low** (a worker with nothing left above, or the worker part of the current list under
about 100), so agents stay busy around the clock. When you start one, set its `status` to `underway` in
POSTSHIP_IDEAS.json (rebuild the owner's page with `python -B tools/picklist/build.py` and tell the
orchestrator to republish it); when it is proven, delete the row here, add a -N line, and set `status` to `done`.
Waves 2 to 4 come the same way from the owner's later picks.

| ID | Item | Points | Source | Who |
|---|---|---|---|---|
| W1-P100a | (parked by owner 12-10: build last) Light mode tokens and setting: Studio palette set at start from a Dark set (today, unchanged) and a Light set, moon/sun/phone switch + Paper white/Warm off-white in Settings, light twin of the XML theme, contrast host tests | 8 | [P100](jobs/P100_light_mode.md) | worker |
| W1-P100b | (parked: last) Light mode shared kit: sheets, dialogs, chips, toasts, white-frost drawers, hover labels, Joybot bubble | 5 | [P100](jobs/P100_light_mode.md) | worker |
| W1-P100c | (parked: last) Light mode sweep: lobby, Library, Settings, Space, Joybot chat (before/after shots) | 5 | [P100](jobs/P100_light_mode.md) | worker |
| W1-P100d | (parked: last) Light mode sweep: Studio (timeline, drawers, bars; the video picture never changes) | 8 | [P100](jobs/P100_light_mode.md) | worker |
| W1-P100e | (parked: last) Light mode sweep: JoyBrush (canvas and paper never change; JoyBrush lane agrees first) | 8 | [P100](jobs/P100_light_mode.md) | worker |
| W1-P100f | (parked: last) Light mode sweep: VisLab and TextLab (renders never change) | 5 | [P100](jobs/P100_light_mode.md) | worker |
| W1-P100g | (parked: last) Light mode sweep: Avatar and SpriteLab (stage and cells never change) | 5 | [P100](jobs/P100_light_mode.md) | worker |
| W1-P100h | (parked: last) Light mode sweep: Capture, Records/player, Recently deleted and the other inherited screens | 3 | [P100](jobs/P100_light_mode.md) | worker |
| W1-P100i | (parked: last) Light mode logo: a solid two-colour logo for white (visual-assets lane) | 2 | [P100](jobs/P100_light_mode.md) | worker |
| W1-P100j | (parked: last) Light mode guards: colour ratchet host check, emulator script shooting every room dark and light | 3 | [P100](jobs/P100_light_mode.md) | worker |
| W1-P003 | Studio: Automatic lip sync. A character's mouth moves to a voice track by itself. Built 12-09 (lips chip on a character: finds its voice, lips from that sound, keeps following it), cloud-tested; Note 9 check owed. | 1 | [POSTSHIP_IDEAS.json](POSTSHIP_IDEAS.json) P003 | worker |
| W1-P005 | Studio: Luma key. Cut out the bright or dark parts of a clip (like the green-screen tool, but by brightness). Built (Colour / Dark / Bright chips in the key tab, run-key.sh); Note 9 check owed. | 1 | [POSTSHIP_IDEAS.json](POSTSHIP_IDEAS.json) P005 | worker |
| W1-P007 | Studio: Any knob follows any object. Built 12-09 (adjustment-layer and title/picture FX sliders bake an object's across/up/size/turn into keys), cloud-tested; Note 9 check owed. Clip FX, PiP and VisLab not yet. | 1 | [POSTSHIP_IDEAS.json](POSTSHIP_IDEAS.json) P007 12-11: VisLab half built (visualizer Style tab, "A knob follows": its six knobs and the look's own follow a title, picture or sprite; host test run-visknobfollow.sh, emulator vislab_knobfollow 8/9 with the one miss a script step); clip FX and PiP still not 12-11 Note 9 queue 1019: the VisLab half seen on the phone GPU (Sound City's Density follows a moving object: 17% of pixels changed at 3-4 s, controls 0%, planted no-bake fault caught); the point stays for the Studio half's Note 9 check | worker |
| W1-P008 | Studio: One slider style everywhere. Built 12-09 (start ghost, magnets, fine drag in every drawer; FX icon column), cloud 196/196; Note 9 look owed. | 1 | [POSTSHIP_IDEAS.json](POSTSHIP_IDEAS.json) P008 | worker |
| W1-P009 | Studio: Double-tap closes any drawer. Built 12-09 (picture double-tap again closes it for image, text, sprite, visualiser, PiP, captions), cloud-tested; Note 9 check owed. | 1 | [POSTSHIP_IDEAS.json](POSTSHIP_IDEAS.json) P009 | worker |
| W1-P012 | Studio: Fade or trim many clips at once. Select several clips and fade or trim them together by the same amount, as one undo. Built 12-09 (Trim selected: start or end, to the playhead or by 0.25-2 s; Fade selected reaches every kind that fades), cloud-tested; Note 9 check owed. | 1 | [POSTSHIP_IDEAS.json](POSTSHIP_IDEAS.json) P012 | worker |
| W1-P013a | Studio: playhead rework, owed after the rush: Note 9 feel check (a bookmark catches the scrubbing playhead with one tick and lets go; the time chip grows while scrubbing; pinch, clip drag and pickup unaffected) | 2 | [W1-P013](jobs/W1-P013_playhead.md) | worker |
| W1-P014 | Studio: A serious audio editor. Start from sound alone: an audio spine, audio lanes in their own colour on the mini-map, tools for audio-first people. | 13 | [POSTSHIP_IDEAS.json](POSTSHIP_IDEAS.json) P014 | worker |
| W1-P015 | Studio: Picture-in-picture sound fixes. **Done in code 12-11:** every PiP on screen with its sound on is heard in the preview, not just two (sound-only players, PipSoundTierTest 22/22, Studio 354/354); PiPs have no loop setting so loops need nothing. Left: a real listen on a phone with three overlapping PiPs | 1 | [POSTSHIP_IDEAS.json](POSTSHIP_IDEAS.json) P015 | worker |
| W1-P016 | Studio: Rich text inside captions. Style single words inside a caption (bold reference, plain body). Built 12-09 (Edit word > Bold in captions; bold in preview, GPU captions and export), cloud-tested; Note 9 check owed. | 1 | [POSTSHIP_IDEAS.json](POSTSHIP_IDEAS.json) P016 | worker |
| W1-P011 | Studio: Move-in-time scrubber for every object. Built 12-03 by cloud job 20 (sprites, visualizers: object sheet; sound, picture-in-picture: Move tab); its test now runs in the studio suite (12-09); Note 9 check owed. | 1 | [POSTSHIP_IDEAS.json](POSTSHIP_IDEAS.json) P011 | worker |
| W1-P004 | Studio: Live-performance polish. Built 12-09 (118e62c9c: takes follow the picture, no old frames left by a slow frame, a pass ends when Studio stops, voice lands where the Mic began, a puppet take closes on leaving), cloud-tested; Note 9 check owed (feel). | 1 | [POSTSHIP_IDEAS.json](POSTSHIP_IDEAS.json) P004 | worker |
| W1-P019 | Studio: True surround sound export. Export 5.1 surround sound, not just stereo. (emulator proof done 12-10; Note 9 listen left, queue 67) | 1 | [POSTSHIP_IDEAS.json](POSTSHIP_IDEAS.json) P019 | worker |
| W1-P020 | Studio: Sound mixer: effects per object, routing, stems. Built: stems, groups engine, per-clip effect cards (AUD-1 Effects tab), groups UI (GROUP section on the Sound tab, 12-10); Note 9 check left | 1 | [POSTSHIP_IDEAS.json](POSTSHIP_IDEAS.json) P020 | worker |
| W1-P022 | Studio: Same landing feel for trims and moves. Built 12-09 (purple landing seam on reorder drops and clip/object trim edges), cloud-tested; Note 9 check owed. Lanes move by menu only. | 1 | [POSTSHIP_IDEAS.json](POSTSHIP_IDEAS.json) P022 | worker |
| W1-P023 | Studio: AI-made slide object. Built 12-09 (import sheet "Place it as" > object on top, validated EditScript, one undo); Note 9 check owed. SlideDeck spec not built. | 1 | [POSTSHIP_IDEAS.json](POSTSHIP_IDEAS.json) P023 | worker |
| W1-P024 | Studio: Media browser pin. Built 12-09 (folder star + chips, file pin badges sort first), cloud-tested; Note 9 check owed. | 1 | [POSTSHIP_IDEAS.json](POSTSHIP_IDEAS.json) P024 | worker |
| W1-P006 | Studio: AI suggestions for sound clips. Built 12-09 (narrative proposal recuts a sound clip via RECUT_AUDIO_CLIP), cloud-tested; a real-transcript try owed. | 1 | [POSTSHIP_IDEAS.json](POSTSHIP_IDEAS.json) P006 | worker |
| W1-P017 | Studio: Save as preset, everywhere. Built 12-09 (shared preset store + 'Saved looks' row; first on the text drawer's whole box look), cloud-tested; Note 9 check owed. Other drawers add theirs on the same row. | 1 | [POSTSHIP_IDEAS.json](POSTSHIP_IDEAS.json) P017 | worker |
| W1-P064 | JoyBrush: Joybot the brush maker. Built 12-10 (joybrush_brush_knobs / tune_brush / make_brush: tunes through the settings sheet's own sliders, makes new brushes into Supplies/Brushes, each tried with an offscreen trial stroke and refused if it draws nothing or breaks apart), cloud-tested; emulator joybot_jb_hands 83/0 (run 48484692134: tuned Ink, refused Flow 0, made and drew with a new brush); device check queued (pending-any 80). | 1 | [POSTSHIP_IDEAS.json](POSTSHIP_IDEAS.json) P064 | worker |
| AUD-1 | Studio: one sound drawer for every clip that makes sound. Built 12-10 (owner picks A1 B1 C1 D3 E1 F1 G1: Sound / Effects / Move tabs, clean-up cards, sectioned picker, video clip and PiP Sound tab + shelf door, channel chips + keyable pan, A/V Sync in settings, Hear dry; emulator walk run 48596534635); Note 9 check left | 1 | [card](jobs/AUD-1_sound_drawer.md) | worker |
| AUD-1b | Studio: pan + channel chips + pan keys for a video clip's and picture-in-picture's sound: built (b936da17b), Note 9 listen left | 1 | [card](jobs/AUD-1_sound_drawer.md) | worker |
| AUD-1c | Studio: clean-up copies (Studio Voice, Reduce noise, Fix audio, Normalize) for a video clip's and picture-in-picture's sound: **built 12-11** (one route for preview and export: the clip's item carries its copy, `audio/CleanSoundSource` plays the file's picture with the copy's sound; card On/Off/x/Undo as on sound clips; saved; ping-pong backward legs play the copy reversed). Emulator 48752991935: export On = copy, Off = video's own, picture identical, preview players read the copy. **Note 9 queue 1015 (12-11): ping-pong passes** (forward and backward legs: copy 1320 Hz -21 dB, video's own 440 Hz -89 to -93 dB; reversed copy made) | 0 | [card](jobs/AUD-1_sound_drawer.md) | worker |
| W1-P026 | JoyBrush: Puppet and character boards, what is left: a way back from the Avatar room's rig test to the same JoyBrush drawing (testing runs in the Avatar room on purpose: one solver), plus the Note 9 look of the character board (a board as mouth Aa / a face button, export, the voice picks the mouth). **12-11: the way back landed** (Menu › Back to the drawing; AvatarBackToDrawingTest on the emulator, fails without the drawing note): the Note 9 look is left | 1 | [POSTSHIP_IDEAS.json](POSTSHIP_IDEAS.json) P026 | worker |
| W1-P026c | Note 9 look: File menu, Pin parts for Avatar Studio, place and drag pins, Open in Avatar Studio lands in the Avatar room with the character pinned | 1 | [POSTSHIP_IDEAS.json](POSTSHIP_IDEAS.json) P026 | worker |
| W1-P027 | Note 9 look: a Studio picture layer's Paint tab opens it in JoyBrush; Back to Studio puts the painting in its place (same spot, size, blend; one undo step) | 1 | [POSTSHIP_IDEAS.json](POSTSHIP_IDEAS.json) P027 | worker |
| W1-P028 | JoyBrush: More export formats. Export drawings as JPEG or WebP too, and choose what goes to Studio. Built (JPEG/WebP chips, Send to Studio stays PNG). **12-10 the Export menu rows proven on the emulator** (jb_jpeg_webp 11/11, run 48718754773: Board 1.jpg and Board 1.webp written through the save screen, real JPEG / WebP by their first bytes, 1080x2220, opaque); left: the board export sheet's JPEG/WebP chips and a phone look. | 1 | [POSTSHIP_IDEAS.json](POSTSHIP_IDEAS.json) P028 | worker |
| W1-P029 | JoyBrush: Symmetry for every brush. Tapered and dashed strokes, tuft brushes and fill all mirror properly in symmetry. (12-09: Dry and picture tips now mirror too; left: the owner's look on the phone) | 1 | [POSTSHIP_IDEAS.json](POSTSHIP_IDEAS.json) P029 | worker |
| W1-P030 | JoyBrush: S Pen side button does brush tricks. Press the pen's button to switch a knife between laying and scraping, or load a new colour pair. | 2 | [POSTSHIP_IDEAS.json](POSTSHIP_IDEAS.json) P030 | built, cloud-green, pen check owed (12-09, Pen group in Joybot's menu; see [PEN_TRICKS_20261209](joybrush/PEN_TRICKS_20261209.md)) |
| W1-P031 | JoyBrush: Pen remote button and air gestures. Use the S Pen's remote button and air motions for undo, play the animation, or flip onion skin. | 3 | [POSTSHIP_IDEAS.json](POSTSHIP_IDEAS.json) P031 | built, cloud-green, pen check owed (12-09; plain key events only, no Samsung SDK air motions; see [PEN_TRICKS_20261209](joybrush/PEN_TRICKS_20261209.md)) |
| W1-P032 | JoyBrush: Quick sketch from the lock screen. Start a quick sketch straight from the lock screen with the pen. | 3 | [POSTSHIP_IDEAS.json](POSTSHIP_IDEAS.json) P032 | built, cloud-green, lock-screen pen check owed ([card](jobs/W1-P032_quick_sketch_lockscreen.md)) |
| JB-CONNECT | JoyBrush: Connected-line brushes. Webs and Chrome draw faint threads back to nearby earlier points of the same stroke, so going back over a stroke spins webby shading (Krita's Elemental webs and chrome sketching). Built 12-10 as an opt-in brush setting; fast as Sketchy on the Note 9; left: the threads' look on a stroke that doubles back, and the owner's look | 1 | [card](jobs/JB-CONNECT_connected_lines.md) | worker |
| W1-P048 | Avatar & puppets: Lip calibration. Say a few sounds (Ah, Eh, Ee...) so the mouth matches your voice better. Built 12-09 (Lip match chip: say Ah, Ee, Oo, Ss; e76d6cf28), cloud-tested; phone check owed: a real voice tried. | 1 | [POSTSHIP_IDEAS.json](POSTSHIP_IDEAS.json) P048 | worker |
| W1-P049 | Avatar & puppets: Behaviour buttons while recording. A row of quick buttons (wave, jump, laugh) to trigger while performing. Built 12-09 (Wave / Jump / Laugh under Buttons in Perform; 3766cf567), JVM-tested; phone check owed. | 1 | [POSTSHIP_IDEAS.json](POSTSHIP_IDEAS.json) P049 | worker |
| W1-P050 | Avatar & puppets: Mesh detail options. Choose how fine the bending mesh is per character. Built 12-09 (Coarse / Standard / Fine, settings.meshDetail; 3766cf567), solver parity tested; phone check owed. | 1 | [POSTSHIP_IDEAS.json](POSTSHIP_IDEAS.json) P050 | worker |
| W1-P051 | Avatar & puppets: Automatic cut-out of parts. The app cuts characters and parts out of a picture for you. | 5 | [POSTSHIP_IDEAS.json](POSTSHIP_IDEAS.json) P051 | worker (12-09: Cut out parts door built on `claude/w1-p051-cutout-20261209`, host-tested + cloud-green; points stay until the phone look; plain-background only, no MobileSAM) |
| W1-P053 | Avatar & puppets: Per-key easing override, built 12-09 (STATE; run-puppet.sh 16/16): the Note 9 look owed (ease picker stuck open after a pick fixed 12-10; AvatarWave1LookTest 14 shots) | 1 | [POSTSHIP_IDEAS.json](POSTSHIP_IDEAS.json) P053 | worker |
| W1-P054 | Avatar & puppets: Shareable character file. A character's sheet, data and rig in one file you can share or reuse. Built 12-09 (Share in the Menu and on a card, one file with pictures inside; e76d6cf28), cloud-tested; Note 9 check queued. | 1 | [POSTSHIP_IDEAS.json](POSTSHIP_IDEAS.json) P054 | worker |
| W1-P055 | Avatar & puppets: Live motion blur on puppets. Motion blur on puppets live in the Avatar room, only if it can be made cheap. | 5 | [POSTSHIP_IDEAS.json](POSTSHIP_IDEAS.json) P055 (12-09: built, off by default, on `claude/w1-p055-puppet-blur-20261209`; decision unit-tested; Note 9 frame numbers and the owner's look owed, points stay) | worker |
| W1-P062 | SpriteLab: Web SpriteLab on the website. Build sprite sheets on a big screen at joycreator.cc and pick them up on the phone. | 2 | [POSTSHIP_IDEAS.json](POSTSHIP_IDEAS.json) P062 (12-09: published as `docs/spritelab-app.html` + how-to `spritelab-web.html`, files proven to open through the phone's SpriteSheet parser; points left: the owner uses the downloaded pair on the Note 9 via Import .sprite.json, and the site goes live on joycreator.cc) | worker |
| W1-P071 | Joybot: Joybot sends and receives sound, video and files. The AI can hand you pictures, sound and files, and take in video, not just text and pictures. Left: attach a video and a sound in the chat on a phone (save/read/share files proven on the emulator). | 1 | [POSTSHIP_IDEAS.json](POSTSHIP_IDEAS.json) P071 | worker |
| W1-P072 | Joybot: Before and after pictures on results. Joybot's result cards show a small before and after picture. Left: a check with a live model. | 1 | [POSTSHIP_IDEAS.json](POSTSHIP_IDEAS.json) P072 | worker |
| W1-P056 | Avatar: old avatars come with their poses and pins (built 12-10: classic pose cells become stances with buttons, resting pins become bend pins, project characters in the room's Menu; RoomDoorTest), cloud-built; phone look owed: open a classic character with poses, press each stance | 1 | [POSTSHIP_IDEAS.json](POSTSHIP_IDEAS.json) P056 | worker |
| W1-P056b | Avatar: a classic character's talking mouth talks in the new room (built 12-10: one drawing per sound from the classic viseme map, voice-picked; SpriteLab's Build a rig now opens the new room; ClassicMouthTest), cloud-built; phone look owed: Build a rig from a sheet with mouths, record a voice take, the mouth moves | 1 | [POSTSHIP_IDEAS.json](POSTSHIP_IDEAS.json) P056 | worker |
| W1-P070 | Joybot: chat history kept with each project (built 12-10: the chat is saved in the project's folder when it is left and comes back when that project's chat opens, after an app restart too; ChatKeepTest), cloud-built; phone look owed: chat in a project, close the app fully, reopen that project's chat | 1 | [POSTSHIP_IDEAS.json](POSTSHIP_IDEAS.json) P070 | worker |

## Deferred (not counted)

- SHOW-2 store and legal: privacy policy hosting, README, listing, data-safety answers, closed-test submission, history scrub ([card](jobs/SHOW-2_store_and_legal.md))
- SHOW-3 website, screenshots, sizzle video, demo recordings, filming ([card](jobs/SHOW-3_website_and_demos.md))
- S4: contact email, README and privacy drafts, GitHub Pages switch, support-page link
- Release signing: sign the upload bundle, upload-key password for the tool, upload-key backup (SHOW-1 / S6)
- Store text refresh and store pictures
- Pack signing, shop and paywall (PACK-1 / T14: selling is later)
- VisLab D2 hour-long heat test (owner deferred it)
- Parked by the owner (not counted until he reopens them): Knife 3 by his rulings (OIL-KNIFE), WATER-CARRY
- After launch (ROADMAP "After launch"): video generation, sprite read-back chips and sheet library, semantic cells, theme packs and template gallery, automatic lip sync, lecture mode, supporter tier, F-Droid, Joybot the brush maker, community pack index, Studio app-module tests, AI tools for audio clips; HERO-1 Studio tiers b/c and JoyBrush time-lapse; full-body tracking (FACE-1); FILE-1 presets in the folder and version history; TextLab wish list (weld mode, per-letter motion to particles, vines and fur, materials from a photo); PERF-4 AUD-BAKE

## Changes

- 2026-12-08 ledger created: 754 points
- 2026-12-08 STU-5b transitions overlap switched on, landed, Note 9 agent pass: -5
- 2026-12-08 STU-4e wide screen with many tracks pushes the tool row off (found on the Note 9): +2
- 2026-12-08 STU-5h markers do not move with the overlap migration: +1
- 2026-12-08 DLG-d: the sideways transcript drawer half landed (Note 9 agent pass); row stays for the row 14 dead tap
- 2026-12-08 TX-a TEXT-1 finish landed after its Note 9 pass (lobby card, Studio Look row, pack count, Joybot by the menu): -2; TX-b wrong name on Save rechecked on the Note 9, the Library card part stays: -1
- 2026-12-08 DLG-d row 14 dead tap fixed (collapsed paragraph label opens its rename box), Note 9 proved: -2
- 2026-12-09 STU-7e true layer order per-piece transitions landed after its Note 9 pass (only the blend keeps the old order): -3
- 2026-12-09 STU-7a motion blur on characters: Note 9 pictures match the emulator 0.00%: -3
- 2026-12-09 STU-5i paused preview inside a dissolve differs from the export's blend frame (found by STU-7): +2
- 2026-12-09 STU-7 video trails (12-08) and sped spine clip in true order (12-08) landed earlier; neither had a row: 0
- 2026-12-09 FLD-b two-files encoder fix landed (emulator-proven: both files save; the Note 9 cannot run both cameras, it now says so plainly): -2; BOT2-e VisLab/TextLab Joybot wording fix landed (seen on screen; Note 9 greeting is the AI-connected one): -2
- 2026-12-09 STU-1a corner pin proven on the Note 9 (text, picture, flipped rotated sprite; one-frame export matches the preview): -3
- 2026-12-09 STU-1b ducking: the export follows the duck envelope to 0.1 dB (measured on the Note 9 export); fade readout explained: -2; STU-1f owner listen: +1
- 2026-12-09 STU-1g Neon flicker entrance differs between paused preview and export at the clip start: +1
- 2026-12-09 ART-b Unibrush shelf previews all draw on the Note 9 (blank only on the emulator's software GPU): -2
- 2026-12-09 Avatar parity pass 1 (Note 9 vs PILOT 02/04/05/06): +9 (AVA-n Arrange empty card, AVA-o, AVA-p, AVA-q); AVA-n fixed and proved on the Note 9 (Arrange starts on the body, shot check/44): -2, net +7
- 2026-12-09 FREE-1 camera Joybot (owner ask 12-08: replace FadCam's sleeping mascot): +3, built and Note 9 proved (sleeps, tap wakes him, hold opens the camera, fullscreen too): -3
- 2026-12-09 FR1-a Library sheet Save to gallery + Open in Studio, Note 9 proved: -1; FR1-c classic screens replaced by Library / Recently deleted (no route left to the old ones but the deliberate Classic rows): -8, owner call on the compare copies FR1-h: +1; UI1-b fullscreen preview (Joybot, hold works when zoomed in), Note 9 proved: -2
- 2026-12-09 CJ-1 trim selected (text titles now cut too), CJ-2 Baseline export (ffprobe), CJ-10 icon pickers proved on the Note 9; CJ-11 bars, CJ-12 drawer, CJ-13 puppet column proved on the cloud emulator: -6
- 2026-12-09 STU-7f sped PiP part landed after its Note 9 pass (its picture played at 1x over sped sound); row now two PiPs + loops: -1
- 2026-12-09 STU-7b Note 9 re-time done: -2; STU-7i the live preview misses the 5 ms gate (15-20 ms): +3
- 2026-12-09 STU-5j paused PiP preview shows the nearest keyframe (found by STU-7): +2
- 2026-12-09 CJ-3 stance pictures + A new stance (Sitting, Sitting 2, undo) and CJ-5 Show-off loop with its voice meter, Note 9 agent pass: -2
- 2026-12-09 TX-b the Library card's own Export (picture made, 0.8 s) and Rename (card and its moving preview follow the name) for a TextLab look, Note 9 agent pass: -1
- 2026-12-09 STU-1i Studio preview froze after adding a transition (or a delete/undo that ends gapless playback): found +2, fixed 919f80dfb and proven live on the Note 9 (blend and the clip after it draw, picture fills its frame): -2
- 2026-12-09 STU-1h built-in transition types draw their shader with every setting at 0; Fade Black never black (Note 9 pass found): +3
- 2026-12-09 TX-l TextLab speed re-measured on the Note 9: all 41 looks under 33 ms in the phone engine (slowest Water 31.7, Blaze 30.9; Diamond 25.1, was 40), frames back to back: -3
- 2026-12-09 Avatar parity pass 2: menu and Joybot sheet match the pilot; +3 (AVA-r scene frame, AVA-s export sheet); AVA-o Motion section shortcut chips landed, Note 9 proved (shot check/45): -3, net 0
- 2026-12-09 Wave 1: the owner moved 54 after-ship ideas to before launch: +240
- 2026-12-09 AVA-r re-read in code: the frame is pushed clear of the side buttons by design, only the left margin differs: 2 -> 1: -1
- 2026-12-09 UI1-a revoked-overlay Menu switch (Tab S8: shows OFF once the permission is gone) and German screens (Note 9 queue: translated, nothing clipped, back to English) proved: -1; UI1-e untranslated mode chips found in German: +1
- 2026-12-09 CJ-9 Models for each step (Planning, Quick steps, Looking) on the Note 9, routing host-tested: -1
- 2026-12-09 FR2-d watermark words in 12 languages (Tab S8: Watermark preview reads "Aufgenommen mit Joy Creator"): -2; UI1-e German mode chips and "Alle" fixed and seen on the Tab S8: -1; UI1-f German leftovers found: +1; UI1-a mode popup seen (update sheets still owed)
- 2026-12-09 FR1-b a job card per rebuild/replace verdict (REB-CAM, REB-REC, REB-REMOTE, REB-TRASH): -2
- 2026-12-09 FLD-c On sound learns the room instead of a fixed loudness line (the Note 9 field fault reproduced in a host test first); phone check left: -1
- 2026-12-09 FLD-g was already built 12-04 (stale row); host test re-run 22/22 on current code, phone check left: -2
- 2026-12-09 FR1-i Library had no app lock (found by the REB-REC parity list), fixed on the branch, phone check owed: +1; UI1-f German interval words + language sheet fixed on the branch, phone check owed (no change)
- 2026-12-09 FR1-i Library app lock seen on the Tab S8 (hidden behind the PIN, Cancel closes it, the PIN opens it; lock_9..11): -1, Recently deleted's own lock split out as FR1-j: +1; FR1-k FadCam FADSEC logo on the PIN dialog found: +2; UI1-f German interval words and the language sheet seen on the Tab S8 (ui1f_6, ui1f_7, ui1f_9): -1; UI1-g more German leftovers found: +2; UI1-h dim left after lock dialogs: +1
- 12-09 cloud-verify: CJ-4 (Avatar Turn right round slider) and CJ-7 (Library sprite clip loops on its card) proved on the test Fold, -2.
- 2026-12-09 STU-5i paused dissolve now mixed inside the GL chain, before the layers above (emulator 64.55% -> 1.24%), and STU-5j paused PiP shows its exact frame (18.31% -> 1.69%); Studio CI 184/184: -4
- 2026-12-09 STU-5k shader transitions likely skip the adjustment layers the same way (found by STU-5i): +2
- 12-09 cloud-verify: CJ-6 (SpriteLab key eyedropper after a swap) proved on the test Fold, -1.
- 2026-12-09 STU-1h built-in transition types (settings at 0, Fade Black/White dips) proved on the Note 9 (e1b227bf6): -3; STU-1c every transition type exported on the Note 9, 9 built-in + 36 shader: -2
- 2026-12-09 found on that pass and fixed, Note 9 proved: STU-1k Kaleidoscope export aborted the export process (byte-order mark in its shader; 4df1eebdd) +2 -2; STU-1l Push/Wipe Up and Down entered from the wrong edge (4df1eebdd) +1 -1
- 2026-12-09 STU-1j found on the Tab S8 and fixed: a drag trim never rippled (no Moved/Left line, Undo then shifted the text) (6491e3af2) +2 -2; STU-5a ripple line and picture-only length proved on the Tab S8: 2 -> 1: -1
- 2026-12-09 new: W1-P062 web SpriteLab picked (+5), built and file-proven same day (-3): +2 net, wave 1 and total up by 2; STU-1m owner pick, Push/Wipe squeeze or slide: +1; STU-1n a dead export process leaves "Exporting" up forever: +2; STU-1o editor total stale after removing a transition: +1
- 2026-12-09 W1-P106 label and word gate (tools/check_ui_gate.py, workflow ui-gate.yml) ran green on GitHub: -2
- 2026-12-09 STU-7i live preview blur runs a 16-tap program, Note 9 720p added 3.1-3.8 ms (was 5.4-6.9): -3
- 2026-12-09 STU-7j the chain renders at 1080p for phone video, past the gate's 720p (found by STU-7i): +2
- 2026-12-09 TEXT-1: TX-i = W1-P039 sparks off a picture (one item that had two rows) -16, W1-P040 letters arrive -3, W1-P041 word pace -1 (tablet queue 52), W1-P044 particles follow letters -5 (Note 9 queue 48), TX-k drawing as letters -5 (tablet 54), TX-m heat run (max 31.3 C, no throttling) -2; TX-n Water 50 ms on the Note 9 found by the heat run: +2; P043 weld mode built (not counted)
- 2026-12-09 FR1-l two FadCam icons still in the pickers and four "FadCam" launcher names found and fixed, phone look owed: +1
- 2026-12-09 UI1-c pills/start button/title fit built, UI1-g translations built (phone looks owed, no change)
- 2026-12-09 AVA-r measured (Note 9 shot PHONE_12: 12 px at 1.5 px/dp = 8 dp; pilot PILOT_12: 16 px at 2 px/dp = 8 dp, identical), no fault in the room; the 8 dp is pinned by SceneTest check AVA-r with a planted fault: -1. AVA-p stage column matched where the phone has no reason to differ (Flip added, selection tools hidden in Motion/Perform), mesh button left as the 1 point: net 0
- 12-09 W1-P018 (Send a problem report from the phone: Send button on the export-failure details, share sheet, nothing uploaded), -3. Built and landed a64973415, Play bundle compiles in the cloud; phone check of the dialog owed after the rush (needs a failing export).
- 2026-12-09 TWN-b tick box on the frame menu row (shared kit, emulator check), TWN-c Play-all export carries tweens (cloud green), TWN-d agent proof: -7
- 2026-12-09 FACE1-b one-sided smile, FACE1-c From video on the face stage, FACE1-d Studio Record in passes: built and PC-proven (checks + plants + pilot parity), phone check left on each: 3 -> 1 each, -6; SHR-b one-ear tilt cause fixed (failing-first plant), real shrug left: 3 -> 1, -2
- 2026-12-09 FACE2-b face mask made on the phone (MaskModel/MaskPoses ported with pilot parity, Face mask screen on the head's card, AvatarFaceMaskTest 12/12 on the cloud emulator): 8 -> 1, -7; FACE2-c poses/Adjust/Test screens on the phone split out: +3
- 2026-12-09 FR1-k PIN dialog in the Joy Creator look seen on the Tab S8 (queue 40-free1ui1, 05_library_pin_dialog): -2; UI1-c first fit broke words mid-word in the tablet's narrow card (Alw/ays), pills now stack (5af68bd72), re-queued with FR1-j (the first run tapped the sort button, not Recently deleted)
- 2026-12-09 STU-7j a playing blurred frame works at the gate's 720p size (emulator all, Studio CI 190/190): -2
- 2026-12-09 STU-7k Note 9 playing timing for STU-7j, owed after the rush: +1
- 2026-12-09 STU-7f two PiPs and normal loops draw in true order (emulator, each failed first; PC lane; Studio CI 191/191): -2
- 2026-12-09 STU-7l Note 9 look for STU-7f plus ping-pong/still loops, owed after the rush: +1
- 2026-12-09 ANI-e Studio Add asset's Sprite row opens the Sprites palette (test Fold, today's main): -2; Wave 1 subtotal re-added by script (rows sum 238, the table said 240; total unchanged)
- 2026-12-09 W1-P092 pack manager (cover, contents, size, Update from a file, empty state) -5, PACK-c help topic in on-screen words and "Brushes: 1" confirmed -1, W1-P091 storage ring in palette colours with spoken numbers -2: cloud emulator run 48385039485 + host tests (not phone-seen); HYG3-b tracked debug logs removed, two root pictures moved to tasks/archive/root-pictures/: -1
- 2026-12-09 W1-P082 project tags (hold a project > Add tags; tag chips filter the Library; Tags.json at the top of the folder, hand-editable): cloud emulator runs 48398312771 + 48401662614 seen, 69 host checks with six planted faults: -3. W1-P085 presets shelf built on the same branch, not yet seen on a screen: stays open
- 2026-12-09 UI1-c sideways Capture on the Tab S8 (queue 41-free1ui1, 11_capture_landscape): When-to-record pills stacked as whole words, start button whole: -3; UI1-h grey dim not seen in two queue runs after unlocking (Library top-strip 7 and 14.8 of 255, the dim read 43): -1
- 2026-12-09 Studio wave 1 UI built and landed (51d571cd2), cloud studio suite 196/196, each row left at 1 for its Note 9 check: W1-P008 5 -> 1, W1-P009 2 -> 1, W1-P023 5 -> 1, W1-P024 2 -> 1: -10; W1-P025 closed as superseded (VisLab parts build visualisers; web-code slides now drop on as objects via P023): -3; W1-P006 picked from the unwaved Studio ideas, built, a real-transcript try owed: +1
- 2026-12-09 Studio wave 1 W1-P007 (knob follows an object) and W1-P022 (landing seam for trims and reorders) built, cloud studio suite 206/206, each left at 1 for its Note 9 check: P007 8 -> 1, P022 5 -> 1: -11
- 2026-12-09 P017 save as preset built (shared store + Saved looks row, text box looks first), cloud studio suite 220/221 (the one failure is avatar-face's FaceMaskLayer grey lint, not this), left at 1 for its Note 9 check: +1; AUD-1 sound drawer design written (spec + options page, owner picks pending), build sized: +13
- 2026-12-09 JB paint engine: ATL-c atlas memory admission counts real sizes (d0462c628): -3; ATL-g ledger C2 Undo/Redo off when the sheet let go (1566577de): -1; OIL-c 33-brush heap window check passed on the Note 9, hover outline left to the owner's pen: -1; L3 blank pencil preview was fixed 11-14 (ledger F1, Note 9 picture): -2; new ATL-i catchUp probe mismatch: +2; found and fixed the same day: Scraper's empty drawer preview (ee011cf9f) +1 -1
- 2026-12-09 STU-4e wide screen with many tracks keeps the tool row (FitBelowSiblingsLayout + weighted timeline; emulator stu4e_wide_tracks: tool row 0 px -> whole row on screen; c6820a7e6): -2; STU-5h marks follow the overlap migration (MarkerClockShift, harness 21/0, cloud 191/0; 8d80c56cf; Note 9 look owed after the rush): -1; W1-P015 PiP fade handles fade its sound in the export (harness 26/0; 20b9072da): 3 -> 2: -1
- 2026-12-09 W1-P021 cleaned-up audio keeps cuts lined up: Reduce noise / Fix audio played every word and cut 25 ms late (afftdn's 1200-sample delay never taken out; Studio Voice already did); BakedAudioCache aligns it, bake version bumped; real FFmpeg bakes 16/30 fail -> 32/32, worst 0.13 ms; Undo/Revert were already exact (9cc2af388; phone check owed after the rush; projects cleaned before keep their old file until cleaned again): -3
- 2026-12-09 W1-P057 Send as GIF added beside the big clip preview (cloud emulator 7/7: 240 px, loops, ping-pong holds as frame delays); points stay for the Note 9 look of the preview: 0
- 2026-12-09 DR2-e search palette (swipe down or magnifier: rooms, settings, your work, actions) and hold-to-fan floor words landed, live strip now hears AI and transcribe: cloud emulator runs 48389485659 + 48412910091 (palette rows readable over a dimmed lobby), 57 host checks with planted faults: -6; 2 left for the strip pills and a real phone
- 2026-12-09 STU-1n a dead export process now reads "did not finish" with Retry in the editor and on the Library pill (ExportDeathTest, fails first): -2; STU-1o transition add/remove/change and undo/redo refresh the editor's total (TransitionTotalTest, fails first): -1; STU-1p their Note 9 look, owed after the rush: +1
- 2026-12-09 STU-7g part: titles with an outline, glow or shadow draw in true order (emulator failed first, Studio CI 195/195); row re-scored for the rest: -1
- 2026-12-09 W1-P104 memory freed on switching away, measured on the Z Fold 4 (347 -> 253 MB total after Home; the trim ran at level 20; most of the drop is the system releasing the screen surface, our caches held little on the home screen): -3
- 2026-12-09 VL-b Note 9 before/after of the GPU export of looks (V2): 56.5 s and 57.1 s against 68 s on the 11-01 old route, every frame on the GPU route: -2. (Play build re-added by script: SH1-c is open and has no closing bar, so a script that skipped it showed 7; the rows sum 10.)
- 2026-12-09 W1-P015 preview sound follows each PiP's volume keys and fade handles (pipsound 13/15 fail -> 15/15; b51f480ad); export applied a PiP's first volume key twice (50% played 25%, 0% dropped the sound; pipkeytwice 2/11 fail -> 11/11, cloud 205/0; c4fc87dc4): stays 2 (PiPs past the two live players still silent in preview). P014/P019/P020 marked underway in POSTSHIP_IDEAS; P021 done
- 2026-12-09 STU-1g both surfaces drew the same entrance; the export's GL text route darkened the faint letters and glow (premultiplied colour mixed in twice), fixed (72f3f67d8): emulator preview vs export 8-12% -> 0.7-2.1% (TextEntranceParityTest, fails first), motion emulator 20/20, Studio CI 190/190; Note 9 look not taken: -1
- 2026-12-09 TX-g, TX-h, W1-P047 were already done: the owner said yes on 11-14 and five open-licence display faces (Pacifico, Bebas Neue, Cinzel, Racing Sans One, Orbitron) are bundled with their OFL texts in `assets/textlab/fonts/`, registered in `TlFonts` and worn by built-in looks seen on the Note 9 and tablet shelves: -4
- 2026-12-09 FILE-e Library > Paste a picture: copied picture filed by name in the Joy Creator folder on the test Fold (phone queue 101, "Saved ... TEST_clip_door.png"): -3
- 2026-12-09 DR4-b every hand-off row checked against the code (DOOR-4 card table); a sprite board sent twice no longer piles on a second sheet and layer (BoardAttachPlan.onSend, 21 host checks, failed first): -1, 1 left for plain picture boards
- 2026-12-09 DR4-c share-in of drawings, looks, grades and packs (cloud emulator run 48418482916: saved by name, Library lists them, Open in VisLab works, PDF refused plainly): -2, 1 left to open a real shared drawing
- 2026-12-09 DR4-d a picture-only project now exports in the picture's shape like the preview (NoFilmCanvas.fitPicture, 37 host checks; build 48424993651): -1, 1 left for an exported file checked
- 2026-12-09 BOT4-b deeper JoyBrush landed (undo/redo, guides incl. radial symmetry, paper, Select move/scale/rotate/recolour/group/delete, trace to editable lines, Send to Studio; plus cut_out_picture): cloud emulator bridge check 38/38 in the real app: -5; BOT4-i real-phone look at it: +1
- 2026-12-10 Joybot lane: W1-P067 AI-app buttons (3) and W1-P068 ready-made prompts (2) picked up; built and proven (AiAppsTest 36/0, emulator 71/0 opens ChatGPT's site with the prompt copied): P068 done, P067 left at 1 for a phone look: net +1.
- 2026-12-09 Joybot lane landed: W1-P065 cell words in Joybot's sprite tools (harness 30/0, bench 73/73): -5; W1-P071 save_file/read_file/share_item + chat attach video/sound (emulator 68/0): -4; W1-P072 before/after pictures: -1 (live-model check left); BOT4-c joybrush_send_board + region to picture to layer: -3; BOT4-d design_picture (SVG drawn by the app, no picture model): -2; BOT4-c VisLab look on a Studio visualizer built (tests green, phone check left): -1.
- 2026-12-09 BOT2-b landed (Joybot sends only the help that fits the question: about 4,000 characters a request instead of 56,749; `help_topic` reads one topic in full): HelpPickTest 32 + 7, bench 71/71 in cloud run 48418209149. -3.
- 12-09 W1-P028 JPEG and WebP chips beside PNG in the board export sheet (image board and a single animation frame; flattened on white, greyed with a plain reason elsewhere; Send to Studio stays PNG), built and cloud-green; phone check owed, so the 2 points stay: 0
- 12-09 DOOR-2/3 landed (project lead): DR2-c new row Drawing + Music viz, recent work one per kind (setting keeps Newest ten), look cards get a stand-in picture; DR2-d tablet lobby (16:9 upright hero, no dead band, 560dp column, capped chips), picture-only project cover (skips the auto black gap); DR3-b onboarding + What's New in the theme, promise rows aligned; DR3-c fresh install walked on phone + tablet emulators. Emulator 48443145960, 48443972560, 48447518963; Studio suite 217/0 (48446114200). DR2-c 3->1, DR2-d 2->1, DR3-b -3, DR3-c 2->1: -7.
- 12-09 (project lead) W1-P086 look pictures travel: kept beside the look in Supplies/Looks/<Look> pictures/, brought back into the app on a new phone (LookPictures, 21 host checks, debug build 48455894298), 3->1 owed a real reinstall; FILE-d project sizes in the Library list and, under Biggest first, on grid cards (emulator 48456677944), -2; DR4-b plain pictures: a re-sent JoyBrush picture lands on the layer already holding it (SamePicture, 7 host checks, build 48456520971), -1, phone check owed after the rush; DR2-c chip label fixed (emulator 48452486064), row now the look card only. -5.
- 2026-12-09 STU-5k landed: under an adjustment layer a wipe, push, radial... is painted by the editor's own transition painter into a layer the GL chain lays over the picture (emulator: wipe 1.25% = the no-layer editor); shader transitions run the export's shader in the chain: -2
- 2026-12-09 STU-5l shader transitions far from the export even without a layer (found by STU-5k): +2
- 2026-12-09 W1-P085 Supplies and presets shelf in the Library (Brushes, Papers, Palettes, Grades, Packs; pack presets marked "in <pack>", their sheet says which pack): cloud emulator run 48426412185 seen: -2. Look note: the chosen Supplies chip is grey where other kinds wear their colour
- 2026-12-09 W1-P013 playhead rework built (the July 10-point checklist all in code; bookmarks catch a scrubbing playhead; the time chip grows while scrubbing again; cloud Studio tests green), phone feel check left as W1-P013a: -3
- 2026-12-09 FR1-j Recently deleted opened straight after the Library unlock with no second PIN on the Tab S8 (queue 42-free1ui1, 07_recently_deleted): -1; FR1-r new owner row, the four Remote keep/cut questions: +1
- 2026-12-09 FILE-b every storage root inventoried (FILE-1 card table); TextLab exports stranded while the folder was away and saved caption styles now copy into the folder (copy forward, old copy kept): host tests 13 + 20, cloud build of the landing branch green: -2, 3 left
- 2026-12-09 W1-P042 recorder visualiser uses VisLab looks and VL-e sprite particles, both proved on the Note 9 GPU (RecorderLookBenchActivity, queue 74): -10; W1-P038 and VL-j (the same work, counted twice) element packs landed, emulator-proved (run 48426251176): -13; VL-k Note 9 run of a pack element's turn-on test: +1
- 2026-12-09 Studio wave 1 built and landed (01ddb2e61), cloud studio suite green, each row left at 1 for its Note 9 check: W1-P003 8 -> 1, W1-P005 3 -> 1, W1-P012 3 -> 1, W1-P016 3 -> 1: -13 (Wave 1 re-added by script: 161 -> 148)
- 2026-12-09 STU-1e mesh warp (Bend) is shown: live on pictures, text and sprites (setBendAvailable true; top-right switch and ring slot), off on PiP/spine/visualizers on purpose (STU-G6); source check, card note: -1
- 2026-12-09 STU-4c OverlayNavUtil.dismiss confirmed fixed in source (7ffd27e4b, 10-16): a child overlay pops back to its parent, only the last overlay hides the container (OverlayNavUtil.java:44); card ticked: -1
- 2026-12-09 ANI-b timeline grab bar (finish ledger C1): already seen working on the test Fold and tablet on 11-15 (7b9f28227, 8befa6335; PUPPET_FINISH_LEDGER.md, device_checks_20261115.md); the 12-08 row was stale: -2
- 2026-12-09 SH1-c row given its closing bar, so every re-total script counts it (Play build is 10, not 7): 0
- 2026-12-09 re-total corrected: my script had skipped rows whose Who column has words in brackets (BOT3-c, W1-P030, W1-P031), so my landings today showed Joybot and Wave 1 too low; true totals restored (764): 0
- 2026-12-09 JB paint engine (2): ATL-i explained (coarse water's terrain per job; probe compares catchUp with full-resolution water only, Note 9 PASS): -2; MED-d wet sheet prewarm (first wash 1.26 s -> 17-23 ms after a few idle seconds): -2; W1-P029 Dry and picture-tip brushes mirror under symmetry (Note 9 queue 105): -4; W1-P033 six wish-list brushes: -3
- 2026-12-09 STU-1q the transform box's Bend and Done pills were painted only, so a screen reader could not find them (found by the STU-1e emulator check): +1, fixed the same day (virtual nodes; emulator run 48447099290 3/3): -1
- 2026-12-09 SHELL-20 the export pill never showed a percent and the lobby hairline never moved (the progress extra is a float, read as an int): +1, fixed the same day (LiveJobsTest, fails first 2): -1
- 2026-12-09 the export sheet closed the editor when FFmpeg's native library is missing (found on the x86 cloud emulator; loudness is now skipped): +1, fixed the same day: -1
- 2026-12-09 ANI-c finish ledger C5 holes / C6 slivers: seen on the cloud emulator (run 48451284861, puppet_donut.sh): the ring's hole stays empty with Mesh on, the thin arm's triangles are even; code and JVM tests were in since 11-13: -3
- 2026-12-09 W1-P019 5.1 surround export built (397bad0b3: tick box, SurroundUpmix, encoder probe + stereo fallback; SurroundTest 212/0): 8 -> 2 (emulator ffprobe + Note 9 listen left); W1-P020 slice 1 export stems (c26de5740: one file per heard lane + Film sound, full length, sums to the mix; StemsTest 25/0, cloud 219/1 avatar-face only): 8 -> 5 (groups/routing and per-object effects wait for the audio drawer plan). Also: a merge had left `surround` after the playheadcatch line's comment in run-studio-all.sh, so it never ran; fixed in c26de5740
- 2026-12-09 new rows W1-P011 (move-in-time, built 12-03 by job 20, test now runs) and W1-P004 (live-performance polish built and landed 118e62c9c; cloud studio 219 pass, the 1 fail is FACE-2's palette lint in FaceMaskLayer), unpicked ideas taken on by the orchestrator, each only its Note 9 check: +2 (Wave 1 re-added by script: 136 -> 138)
- 2026-12-09 W1-P027 a Studio picture layer's Paint tab opens it in JoyBrush and Back to Studio puts the painting in its place (one undo step; a deleted picture comes back as a new layer; BoardReturnTest, cloud compile + suites): 8 -> 1 (Note 9 look), -7; W1-P026 pins + Open in Avatar Studio + receiver built (JoyBrushDoorTest 20/20 fails first, PuppetPinsTest in jb-core): 13 -> 6 + W1-P026c Note 9 look 1, -6
- 2026-12-09 STU-7c help topic, Joybot tip and STATE row for motion blur are already live (launch hide list empty), card ticked: 3 -> 1 (the blind A/B is left)
- 2026-12-10 P107 Studio JVM suite runs on every Studio push and pull request (new workflow studio-tests.yml): 310 suites green on the cloud (97 never-run suites added, 33 compiled red from stub drift, fixed); a deliberate break was caught by exportrange; two Avatar suites it found red are left out: new row AVA-t +2
- 2026-12-10 STU-2 proven on the emulator (StudioUndoPreviewTest: slide undo/redo, volume and colour undo keep the playhead; both cases fail first on the old code): -1
- 2026-12-10 STU-2a Note 9 look owed after the rush: +1
- 2026-12-10 STU-7g part: sprites playing a frame preset draw in true order (landed d4b1f8f47; emulator failed first run 48610041989, passes run 48610049741: 14.06% vs old order, preview 0.0%; PC lane negative control): -1; STU-7m now also covers them: 0
- 2026-12-10 STU-5n classic visualizer on a silent clip shows in the editor but not the export (found by STU-7g): +1
- 2026-12-10 STU-7g last part: visualizers draw in true order, at the bottom of the stack (emulator failed first run 48623779117, passes run 48679796131: 35.98% vs old order, preview within 6% at quarter size; PC lane negative control; Studio CI 340/0): -1
- 2026-12-10 STU-5n classic visualizer on a silent clip: editor and export both draw its silent frame (failed first run 48673819631, passes run 48679796131): -1
- 2026-12-10 STU-7n ping-pong and still loops fall back to the old order (left over from STU-7f; claimed by stu7-trails): +1
- 2026-12-10 STU-7n part: still loops draw in true order (emulator failed first run 48690048089, passes run 48695883802: 9.0% vs old order, preview 0.78%); the row stays for ping-pong, which waits on STU-5o: 0
- 2026-12-10 STU-5o paused preview in a ping-pong repeat shows the last frame, the export plays it backwards (found by STU-7n): +1
- 2026-12-11 STU-5o paused preview in a ping-pong repeat shows the backward frame (landed 5382cb941; Note 9 failed first entry 130: 6.23%, passes entries 170 and 180: preview vs export 0.0%; emulators cannot bake): -1
- 2026-12-11 STU-7n ping-pong loops draw in true order (landed 5382cb941 with STU-5o; Note 9 failed first entries 120-150: 0.0%, passes: 9.0% vs old order, preview 0.0%); STU-7m now also covers a ping-pong repeat: -1
12-11 jb-tools: DOC-1n 2 -> 1: Joybot help for the document in all four rooms, 13 languages (a875c8858; cloud joybot suite green), hover labels (UI gate clear) and STATE rows done; left: an answer seen on a phone. Also translated joybrush_oil, which had landed English-only and failed JoybotWordsTest: -1
12-11 jb-tools: W1-P037 3 -> 0, row closed: hand-drawn ink as letters (Select paint > Text look… dresses the selection in a TextLab look, ONE undo; 3fa922981 + 445bfa2b3) passed on the Note 9 (queue 109: dressed in Titan over the marks, one Undo back, a second Undo clean; 108 found the too-large refusal, fixed by keeping only what lies near the marks).: -3
12-11 jb-tools: ledger fix while re-totalling: the JoyBrush heading read 160 but its rows sum to 157, FadCam freedom 55 but 54 (headings left stale by earlier landings); now 579 -> 573 in all (-3 for W1-P037, -3 stale)
12-11 jb-tools: DOC-1h 8 -> 3 (Note 9 runs 105/107: document board made, its page shows the file's words, short page pans, reopens after save; found and fixed the reopen bug on the way, fd5f4e6a1, fail-first a3363d6b8): -5
12-11 jb-tools: W1-P037 device check passed on the Note 9 (queue 99: Place lands the words in the Select box, one Undo removes them; run 97 on the tablet was a false pass, the script tapped beside the pop-up) 4 -> 3: -1
12-10 jb-tools: JB-POPBACK closed: tablet queue 95 passed (Android 16: Back closes Joybot's panel, then the Layers menu, JoyBrush stays; with nothing open Back leaves): -1
12-10 jb-tools: new JB-POPBACK, Back with a JoyBrush menu open on Android 13+ ended JoyBrush (+3); fixed and cloud-tested (PopoversBackTest failed first on 9ad27e10d, jb-android 817/0 on e9760ad24), tablet check left (-2): +1 net
12-10 jb-tools: JBR-d closed: Joybot's chat inside JoyBrush seen on the Note 9 (90: upright keeps his screen, Back to the drawing) and the tablet (93: panel inside JoyBrush, Back closes it, after the Android 13 back fix) -1
12-10 jb-tools: W1-P037 8 -> 4 (look pictures in the chooser: the JB-TEXT Text tool has them; Joybot's Words row now opens it, the duplicate list removed) -4
12-10 jb-tools: W1-P074 closed (Note 9 89: the AI answered German in German) -1; JBR-d built and cloud-tested, 3 -> 1 (device check, queue 90/91) -2
12-10 jb-tools: W1-P074 slice 3 (offline help answers in 12 languages, joybot 4055/0 on the cloud): -1 (re-totalled by script)
12-10 jb-tools: W1-P074 slice 2 (Joybot's own words in 12 languages): -2
12-10 jb-tools: W1-P034-35 water/oil tick boxes built and tested (jb-android 813/0): -2
12-10 jb-tools: +4 W1-P074 (Joybot chat language built; app's own Joybot words and device check left)
12-09 jb-tools: +3 W1-P036 (palettes built; device check and pack papers left); W1-P037 first slice built
12-09 jb-tools: DRG-b answered (refused, not slow) -2; DRG-e +5 engine row
12-09 jb-tools: -16 SEL-f, SEL-g, SEL-h, JBR-e, L4a, FILL proven (Note 9 queue 72 all PASS; L4a host)
- 2026-12-10 STU-5c D9 (a split of a sped clip keeps its length, SplitPointTest) and D11 (saved clip end held to its film on load, as the export does): 3 -> 1 (E5 left). STU-4b audit fixes 6-8 built: 3 -> 1 (Note 9 look). STU-2 code was already done: 2 -> 1 (Note 9 check queued). Cloud Studio 228/0: -5
- 2026-12-10 Echo and Reverb sound effect cards engine landed (56d5d04dd: per-clip ordered stack on audio and video clips, preview + export, AudioFxCardsTest 50/50, cloud 227/0; no UI until the audio drawer pick): W1-P020 5 -> 4
- 2026-12-10 JB paint engine (3): W1-P033 Palette roller and four Unibrush pens (Note 9 queue 107): -2; P034 oil picks up the colour underneath and P035 keeps its water landed in the engine (queue 107); new row W1-P034-35 for their screen controls: +2
- 2026-12-10 P056 old avatars keep poses and pins, project characters in the Avatar Menu: built and cloud-built, phone look owed: +1 (W1-P056). Totals re-added by script.
2026-12-10 AVA-c (mouth shapes, PARITY row 4) is built and picture-checked since 12-05 (AvatarCardsTest step parity-04-mouth, row marked done; its phone look is inside AVA-b): -3. AVA-d (further body angles by picture) built (file/BodyViews, BodyViewsTest 45 checks, 17 planted faults caught, cloud Studio 322/0); its look on a screen stays: 3 -> 2, -1. AVA-e, AVA-i, AVA-j, AVA-k checked against the code: still open, unchanged
- 2026-12-10 W1-P064 Joybot the brush maker built (three JoyBrush actions, trial stroke before hand-over, JoybotBrushMakerTest; cloud jb-android 807/0, joybot green but helppick, which P107 broke): new row at 1: +1
- 2026-12-10 W1-P036 pack papers built (PaperFiles/PaperExtras/SuppliesPapers: own Supplies/Papers then packs, after the shipped papers; jb-core PaperFilesTest proven by a deliberate break; emulator run 48486889466 shows a pack's flat and pictured paper in the sheet and on the drawing) and palettes in the shared colour picker (PaletteFile, 28 host checks): -2; PACK-b closed as the same work counted twice (W1-P036): -5
- 2026-12-10 JB paint rows side session: SET-b Sponge, the first brush with a loaded texture (jb-core 3205/0, jb-androidkit 1511/0, jb-android 811/0): 3 -> 1 (Note 9 84 kept it as pixels under a tilting pen: its v6 depth curve; fixed 999f05983 with a fail-first test, Note 9 queue 86 owed); DRG-e huge line edits drawn in tile batches: 5 -> 1 (Note 9 queue 83 owed; BUI-c probe rides in it). Totals re-added by script.
- 2026-12-10 P070 Joybot chat kept with each project: built and cloud-built, phone look owed: +1 (W1-P070). Totals re-added by script.
- 2026-12-10 W1-P026 character board built (a drawing's other boards become the character's 14 mouth sounds and face buttons; JoyBrushDoorTest 43/0 with two planted faults, PuppetBoardsTest; cloud 45683725d all suites pass but P107's helppick stub): 6 -> 2, -4; FACE2-c poses screens (Poses tab, Adjust turn, rename point, Test with your face; MaskModelTest 35/0, pilot parity 28 edits, AvatarFaceMaskTest 22 steps on the cloud emulator run 48488566664): 3 -> 1 (real-face Note 9 check), -2
- 2026-12-10 Classic mouths talk in the new Avatar room; job 20's Build a rig opens the new room: built and cloud-built, phone look owed: +1 (W1-P056b). Totals re-added by script.
- 2026-12-10 JB paint engine (4): W1-P033 batch 3, eight wish-list brushes (Thick paint, Thick dry, Wet bristles rough, Wet paint plus, Rock, Impressionism, Wet textured soft, Shaded; phone queue 108): -1
- 2026-12-10 STU-5c E5: the piece of a clip under a transition (and the sound-only pass of a long export) gets the clip's effect cards and voice chain too, through one helper (export/ClipPieceSound); cloud Studio 321/0. Code done; the row stays 1 for its Note 9 listen: -0
- 2026-12-10 HYG5-b desk pass of STATE's inherited ~ rows (front door + files): 19 rows upgraded on code + named tests, Word-level retiming corrected to Word Sync, the two Vosk rows back to yellow (not re-proven since the upgrade): -2
- 2026-12-10 BOT2-d Joybot orbs in the Library dock and Capture header landed, emulator 4/4 (Avatar already had one); phone look owed: -2
- 2026-12-10 BOT5-e closed as already done: AvatarToggleView retired 11-13 (28da8b869 JoybotSwitch on every screen, ca3b84e5c removed; STATE "JoyBot switch" row), the Capture mascot replaced by CameraJoybot 12-08 (FREE-1); the last leftover id (watch_avatar_toggle) is a JoybotSwitch: -3
- 2026-12-10 STU-TAB-PREVIEW: tablet landscape Studio shows no picture preview after 30 s (queue 226): +2. Totals re-added by script.
- 2026-12-10 BOT4-g checked against the code: every PC item on the card is built (12-04 b5ab52949, 6e4e02d1c); long-press "Rename…" not built on purpose (holding a bar picks it up to move, bars have no long-press menu; rename opens from every drawer header); phone look owed: -1
- 2026-12-10 JB paint engine (5): W1-P033 batch 4, Unibrush Square, Dodge and Creases (phone queue 109): -1
- 2026-12-10 Avatar wave 1 P048, P049, P050, P053, P054 were built and tested on 12-09 (STATE rows 355-357, 473-474) but their rows still had full size: each now 1 (phone check owed): -10. Totals re-added by script.
- 2026-12-10 Sound groups (buses) engine landed (group volume/mute/effect cards, group = one stem; clip order voice clean-up -> cards -> volume per the audio drawer spec; AudioBusesTest 76/76, cloud 325/0; no UI until the drawer pick; group effects export-only): W1-P020 4 -> 2
- 2026-12-10 AVA-t avatar-face, avatar-doors, bakedparse (now reads committed ffmpeg fixtures) and exportsafe (fetches its jars) back on run-studio-all.sh; cloud Studio 328/0 (run 48501392907): -2
- 2026-12-10 W1-P036 real devices: the Fold read a pack's two papers ("papers: 2 added") and showed its palette row in the full colour picker (queue 224); the Note 9 opened the Joy packs sheet with an installed pack (queue 223, re-run of 222 whose front-app check missed Android 10's line; W1-P092 was already counted): -1. Not seen on a device: the Paper sheet itself (seen on the cloud emulator, run 48486889466)
- 2026-12-10 AVA-r re-measure queued as entry 140-ava-r-scene-margin (any device; scans the scene thumbnail left margin in a 1:1 shot, writes LOOK left-margin-dp, pilot 8 dp); AVA-q queued as entry 141-ava-q-side-by-side; no points moved, the owner judges
- 2026-12-10 BOT4-e bake_sprite_sheet built (SpriteLab's own Bake into a new sheet, original untouched, animations carried) and emulator-passed with sprite_to_gif, 12/12 (run 48505581059); phone check owed: -2
- 2026-12-10 W1-P067 phone look done on the Note 9 (queue run p067-joybot-ai-apps-look-2: the AI apps sheet lists ChatGPT, Gemini, Claude, OpenArt, Copilot, Add your own): -1
- 2026-12-10 W1-P045 growing things (toadstools, grass, frost along the letters) proven on the tablet (queue 71: Wildwood grass and leaves, Hoarfrost crystals, Overgrown still draws, no shader error): -5. Totals re-added by script.
- 2026-12-10 TX-n edge table: same picture on the Fold, Water 31.3 ms a frame there (queue 72); the row stays until the Note 9 run (74).
- 2026-12-10 STU-TAB-PREVIEW fixed facf8e496 (cover out of the editor column; picture first clip opens as a picture; any player error drops the cover); tablet re-check queued: 2 -> 1
- 2026-12-10 FLD-d pick-free parts (front door + files): Story Board data model and store (StoryBoardTests 78; 5 fail with fingerprint relink broken) and Pin to Story Board from the Library with the card pin (emulator run 48511601194, 10/10 checks): -2
- 2026-12-10 stale rows: W1-P048 lip calibration, W1-P049 quick moves, W1-P050 mesh detail and W1-P053 easing override were built and cloud-tested 12-09 (STATE rows) but still counted in full; re-run here (LipCalibrationTest 18/0, BehavioursTest 28/0, run-puppet 16/16), each now its Note 9 look at 1: 10 -> 4, -6
- 2026-12-10 FR1-e: the 8 uncalled FadCam classes and 3 unused drawables are gone (build + Studio 333/0 green; `tools/check_dead_fadcam.py` in the UI gate failed first on the old tree and on a planted reference); FR1-d (owner OK) closed with it, the yes is the ROADMAP S10 row: -2
- 2026-12-10 W1-P019 emulator proof (run 48514386087, script `surround_stems`): the 5.1 export of a stereo sound is a 6-channel AAC file (its mp4a box reads channels=6), and Audio only + Stems wrote one file for the one sound lane: 2 -> 1 (the Note 9 listen is queued, 67): -1
- 2026-12-10 JB paint engine (6): OIL-b Impasto flat heaps ahead (coat 1.1 mm, was 1.3; lab oil_heap_check 1.09 -> 1.27; phone queue 111): -3
- 2026-12-10 FLD-d: StoryBoardPins (pin by link for the player / Joybot, one-step undo) landed for free1-screens; 93 host checks, studio 334 pass: 0 (part of the same 8-point row)
- 2026-12-10 PERF-b closed by code read: AV-SAVE fixed in the pilot (a failed write sets dirty again and shows "failed", al-app.js autosave) and already right in the phone room (unsaved cleared only for a returned path with an unchanged editStamp); AV-IDLE stays in the pilot only, which does not ship, and the phone room draws every frame on purpose (the character breathes at rest): -2. Totals re-added by script.
- 2026-12-10 AVA-f: AvatarSceneTakeTest steady: 3/3 emulator passes on the fix (runs 48513977887, 48515969275, 48518059013; room 48519709733) after 0/2 on joy-creator. One real bug (a scene's Record before the character reached the hand dropped the pass silently: now it says so and waits) and three stale test steps (off-screen cards tapped; a new scene already carries the hand's character). Phone look at the new Record message owed after the rush: -3. Totals re-added by script.
- 2026-12-10 PERF-c (AUD-LAYOUT) closed: covered by W1-P019 (397bad0b3). The 5.1 export keeps each source channel in place (5.1 stays 5.1, `export/SurroundUpmix`), the preview stays a stereo monitor, and the export falls back to stereo when the encoder refuses six channels; emulator run 48514386087 read channels=6. The Note 9 listen stays on the W1-P019 row: -3
- 2026-12-10 (tween-finish lane) the same four stale rows were caught here at the same time as the line above; tests re-run (LipCalibrationTest 18/0, BehavioursTest 28/0, run-puppet 16/16). No further change: the -10 above already covers them.
- 2026-12-10 AVA-g X6 leftovers closed: C11 GL character export now tested (AvatarStudioGlExportTest, faults glskip/eglleak caught), C12 Send to Studio tested wide (AvatarSendToStudioCarryTest 18 checks, fault novoice caught), M12 found fixed by W1-P004 (118e62c9c): -3
- 2026-12-10 BOT5-d swoop + show-off moves built to the owner's picks (harness 3006 checks): -1; phone look owed
- 2026-12-10 BOT6-e pairing screen + plug badge built to the picks (bridge tests pass): 0; phone look owed
- 2026-12-10 FX1-c VisLab/TextLab Send to Studio built (beat ball / banner tow; hand-off harness 408062 checks; room-send emulator pass): -1; phone check owed
- 2026-12-10 HYG5-a code pass (front door + files): every yellow/red STATE row older than 10-27 checked against the code (62 hold, 6 corrected), header dated: -3
- 2026-12-10 STU-TAB-PREVIEW proven on the tablet (queue 32: picture 618 px tall above the grab bar at 6/15/30 s, cover gone, no player errors): -1, row closed
- 2026-12-10 STU-5e/STU-6a Note 9 timing numbers in (queues 30/31): rows rewritten with the numbers, points unchanged
- 2026-12-10 HYG5-a sweep of features since 10-01 (front door + files): 5 STATE rows added (STU-1n Retry, pen buttons, Quick sketch, Select brush swap, Joybot chat kept): -1
- 2026-12-10 STU-7g part: titles with a letter animation draw in true order (emulator failed first run 48523438278, passes run 48527389127; PC lane negative control): -1; the rest (waveforms need a visualizer binding in both hosts, sprites with frame presets) re-scored: +1; STU-7m Note 9 look at styled and letter titles, owed after the rush: +1
- 2026-12-15 STU-5m: paused editor wipe shows no wipe at 1700 ms, export right (13% off), found by stu7-trails: +2
- 2026-12-10 DOC-1 card (owner's Markdown document idea: Capture teleprompter, JoyBrush document board + hidden-UI taps, Studio doc object, looks/CSS): +72 (69 worker, 3 owner).
- 2026-12-10 Ledger fix (front door + files): 8efcc6cf3 (STU-5m) wrote stale headers over correct rows (Avatar 45, Joybot 58, Wave 1 87, total 601; the rows were 50, 61, 100, total 620 in its parent 1faadd7ee). No row changed; headers and table re-totalled from the rows by script: +0 points, total now matches the rows
- 2026-12-15 STU-6a fixed 2ed2ff14c (effect chain no longer drawn twice per video frame during playback); Note 9 re-time queued (33): 3 -> 1
- 2026-12-10 PRV-a: Studio text lanes show the title's first letters in its font, VisLab look strip cards show a still of each look (emulator run 48612557738; first run 48606686261 caught a crash, fixed), Avatar stage tabs found already done; Unibrush tips + Note 9 look left: 3 -> 1. Re-total also corrected section headers other lanes left stale (rows added without the header).
- 2026-12-15 STU-5e: export writes straight into the Joy Creator folder, no copy after (9aa824612); one-pass GPU stage dropped by the numbers (layers cost 1.4 s/min; the encoder sets the pace); Note 9 re-time queued (34): 8 -> 5
- 2026-12-10 DOC-1o owner picks locked on the DOC-1 card (A2 B3 C1-C5 D1 E1 F2 G1 H2, plus his Capture/JoyBrush/Studio additions): -1
- 2026-12-10 DOC-1q/r/s added (owner's additions with his DOC-1 picks: Capture speed-bar drag + momentum scrub, JoyBrush Lock/Collapse, Studio Outline + progress keys): +6
- 2026-12-10 BOT4-d drawing as picture reference + starting-revision guard built (PictureRefsTest 34; joybot_jb_hands emulator 86 pass): -2; live-model check owed
- 2026-12-10 BOT4-f built (Joybot's Avatar room tools: avatar_characters, avatar_open, avatar_pose, avatar_mic; AvatarJoybotReachTest 18/0, fault reach caught; JoybotReachTest 33): 5 -> 1 (owner's real voice). P053: the ease picker never closed after a pick (dismiss posted on a rebuilt row), fixed; no point change.
- 2026-12-10 FR1-r owner answered the REB-REMOTE keep/cut questions (picks on the card: mixed, A1 B1 C2 D2 E1 F2 G2 H2 I1 J2 K1): -1; REM-fleet (fleet view, links FLD-e): +5; REM-overlay (floating helper overlay in the new style): +3
- 2026-12-10 Avatar decisions from the owner (AVA-i door C + path B, AVA-j keys B + looks A, AVA-s centred card with picture chips): AVA-i2 starter bodies and faces added (+3), AVA-s 1 -> 2 (picture chips, +1); no owner rows for these were on the list.
- 2026-12-10 FLD-d owner picks locked on FOLD-1 (L1 A3 B2 C2 D2 E2 F2 G2 H3-inverted I3 J2; there was no separate owner row, FLD-d's text updated); FLD-d1 pinboard look as default (+3) and FLD-d2 top bar Joybot / Send to Studio / Search (+3): +6
- 2026-12-10 P100 light mode card (owner picks A2, own three-way B, C1, D1, E3, F1, G1, H2): ten wave-1 rows W1-P100a..j: +52
- 2026-12-10 JB paint rows side session: DRG-c fill pen lines landed e70c54a43: 5 -> 1; BUI-c wet oil on the stage landed fb9e03dcb: 3 -> 1 (Note 9 queues 86 Sponge, 87 BUI-c, 88 DRG-c owed; DRG-e stays 1 on the Note 9 alias fault)
- 2026-12-10 AUD-1 sound drawer built from the owner's picks (A1 B1 C1 D3 E1 F1 G1 + empty list shows the picker): 13 -> 1 (Note 9 check), new AUD-1b +3 (pan/channel and clean-up copies for video and PiP sound); W1-P020 groups UI on the Sound tab: 2 -> 1 (Note 9). Proof: SoundDrawerTest 40/40 (fail-first), cloud Studio 341/0 (run 48622102923), emulator walk run 48596534635: -10
- 2026-12-10 Ledger fix: the table's Total row read 749 while the header and every section summed to 744 (stale after another landing); set to 744 before the AUD-1 change above.
- 2026-12-10 JB paint engine (7): W1-P033's last item (Elemental webs, chrome sketching) became its own job JB-CONNECT: -1; JB-CONNECT new row: +3; connected lines built (brush v19, Webs and Chrome, identity and fail-first tests, cloud green, Note 9 queues 115 and 117, speed on par with Sketchy): -2; OIL-e oil Covers / Carries / Leans receipts, each off then on with symmetry off (Note 9 queue 117, pictures in tasks/screens/oil-receipts-20261210): -2
- 2026-12-10 Joybot animation blocks idle/accessibility snapshots on the Library (uiautomator dump empty, phone queue 240; Avatar room dumps fine): +2 (BOT2-e). Total +2 by hand (no totals script found).
- 2026-12-10 DOC-1a Markdown engine built (pure Java in studiokit/markdoc: parse, layout through a measurer, scroll math; MarkdocTest 60/0, three planted faults caught, cloud Studio 340/1 with only a Maven 429 elsewhere): -8
- 2026-12-10 DOC-1c built (front door + files): card words, New document, share-in of documents and words, plain editor writing only on change (46 DocTextTests, emulator library_doc all checks); left: rendered preview after DOC-1a/1b, Note 9 look: -3
- 2026-12-10 REB-REMOTE owner additions: REM-pass (password stays, link on the sign-in page, set in Joybot's panel): +3; REM-trust (Trust this Wi-Fi, phone-only opt-in): +5
- 2026-12-10 TX-n closed (-2): fair Note 9 A/B (queue 77, cooldown, alternating): with frames overlapping as in the room (no glFinish, timer off) the shade-split build draws Water in 19.7 ms a frame (old 26.0) in both pairs, under the 33 ms target; the 50-56 ms timed numbers were the bench making CPU and GPU take turns.
- 2026-12-10 FR1-f: REB-TRASH TrashManager rewritten small over TrashStore (same files, crash-safe moves, old code selectable; JVM 48/0, emulator 14/14 old and new): -2
- 2026-12-15 STU-5l fixed 1d926e424 (adopted 88aa78394 + b1dee24cc, finished: one-frame export clock and paused GL letterbox; paused vs export 52% -> 0.35%): 2 -> 1
- 2026-12-10 AVA-s Export picture chips landed (176158b6a), emulator-proven with two planted faults: -2
- 2026-12-10 W1-P057 clip previews move, seen on the Note 9 (queue 1005: chips and big preview change 56-60% between shots 0.3 s apart, still controls 0%): -2; W1-P063 SpriteLab reload after a Joybot job keeps your edits, seen on the Note 9 (queue 1006, both planted faults caught) and the sheet-name-not-saved bug it found fixed: -3
- 2026-12-10 STU-UNDO-a one Undo press emptied a whole project (queue 251): +2. Totals +2 by hand (no totals script).
- 2026-12-15 STU-UNDO-REOPEN: undo after reopen empties the project and saves it (Note 9 251/252): +3
- 2026-12-15 STU-UNDO-REOPEN removed: duplicate of STU-UNDO-a (same Note 9 251/252 work-loss undo); stu4 fixing it under STU-UNDO-a: -3
- 2026-12-15 STU-5m fixed (editor wipe drew the wrong side; now the export's band everywhere, incl. the icon and drawer cards): 2 -> 1
- 2026-12-10 HOV-b: red hover gate fixed; 49 unnamed icon-glyph buttons named (drawing toolbar, webcam, panels) and the check now catches them; overlay windows and pop-ups watched: -2
- 2026-12-10 ICON-a: search palette rooms/actions and Library room kinds wear the ICON-1 art (emulator seen): -2
- 2026-12-10 AUD-1b split: pan, channel chips and pan keys for video/PiP sound built (model, save/load, export pieces/repeats/PiP, film + PiP preview, Sound tab; also fixed that tab's undo, which restored the edit it undid): 3 -> 1 (Note 9 listen); clean-up copies for video/PiP sound are the new AUD-1c +2. Proof: ClipPanTest 13/13 (7 FAIL on joy-creator), SoundDrawerTest 44/44, cloud Studio 346/0 (run 48647505222): 0
- 2026-12-10 VL-c V3 and V4 on the Note 9: one video at 1x and 2x settles on 3 decoders in 300 frames (old reader 58 rebuilds in 60, queue 78r2); a sprite at 1.5x/0.7x/per beat/per kick shows the export's frame after 80 seeks, 0 mismatches, planted old clock 57-74 (queue 79); V1 was re-proved 12-09: -2
- 2026-12-10 FR1-lens Capture lens row asked by the owner (shared with Remote): +2
- 2026-12-10 FR1-lens2 physical-lens opening in the recorder engine (Remote rebuild follow-up): +3
- 2026-12-10 AVA-i first-run door + Joybot's walk-through and AVA-j pose keys + saved looks landed, emulator-proven with planted faults: -10; new AVA-j2 look cards without colour sets (+2), AVA-i3 unused walk-through pictures (+1), AVA-ij-ph phone looks (+1), AVA-u blank built-in Topps card in the Menu (+1)
- 2026-12-15 STU-UNDO-a: no clip was lost (project was empty before the text); real bug Redo not saved across reopen, fixed 0797d110928; Note 9 check queued (36): 2 -> 1
- 2026-12-10 AVA-u Menu card pictures off the file queue, AVA-j2 look cards show colour sets, AVA-i3 unused walk-through pictures left out at save: landed, emulator-proven (look-card check fails first): -4
- 2026-12-10 ATL-d water too far from the pen for one page table runs block by block from the park instead of refusing the stroke (MediaAtlasPlacement.waterFitsWhole, core test; cloud jb-core 3223, jb-android 817; Note 9 queue 122 every media brush, 48 strokes, 0 refused): -3
- 2026-12-10 DOC-1d/e/q Capture teleprompter landed 3f7c8984c (column near the lens, five looks, size/width/mirror, remembered place; speed strip, auto, buttons, keys; momentum scrub, strip moves; emulator capture_prompter 28 PASS, no prompter pixels in the recording; capture-tests 166/166): 5+5+2 -> 1+1+1 (phone look owed): -9
- 2026-12-10 REM-pass (Use password instead link, password set from Joybot panel, password sign-in, lock-out shared) seen working against the real server on a cloud emulator with a real Chrome (run 48674407616, 19 PASS, shots tasks/screens/remote/real_server_page_*): -3
- 2026-12-10 DOC-1f/g Capture teleprompter on claude/doc1-prompter-fg (top ticker keeping the word, 3-2-1, Rehearse, H2 Screen card, strip anywhere; emulator capture_prompter 48685007469 44 PASS 0 FAIL; capture-tests 200/200): 3+2 -> 1+1 (phone look owed): -3
- 2026-12-10 DLG-a 226 StudioDialog calls in 63 files name their dialog kind (Studio 353/353); before/after shots and the 4 helper callers left: -2
- 2026-12-10 FR1-f: Capture rebuild (camera/screen/audio in one, voice record + playback + guarded overwrite; emulator 13/13, 24 PASS; landed 1f3ef5422..57b226e02) -3 and the Joy Creator player (REB-REC; emulator 17/17; 552485cc7) -2, phone looks owed: 11 -> 6; FR1-lens lens row + Lenses API (lens 51/51, landed 1f3ef5422), phone look owed: 2 -> 1: -6
- 2026-12-10 FLD-d board screen + FLD-d1 pinboard look + FLD-d2 top bar (front door + files): emulator storyboard_screen 19/19 (run 48689602721), StoryBoardSendTests 21; FLD-d 6 -> 2 (Detect door/board/moments left), d1 3 -> 1 (Note 9 look), d2 3 -> 0: -9
- 2026-12-10 DOC-1c Note 9 look passed (queue 277/278: card words clear of the mark, Open to the editor); left: rendered preview: -1
- 2026-12-10 DOC-1j/k/s Studio document object built (branch claude/doc1-studio-20261210: Add > Document, Document + Outline tabs, keyed Scroll/Zoom/Aspect, five looks, background on/off; DocObjectTest 28/0, cloud Studio 354/0, emulator doc_studio 48691722086 13 UI checks + 13 parity checks, preview = export 0.00 mean diff at 0/2.5/5 s, planted wrong-moment fault caught): 8+3+2 -> 1+1+1 (Note 9 look owed): -10; DOC-1t keys on the timeline tape: +1. Totals re-added by script.
- 2026-12-10 TX-j closed as the same item as W1-P037 (the JoyBrush text tool, built by the JoyBrush tools lane; its own row keeps what is left: ink as letters, device check): -8
- 2026-12-10 FLD-d second pass (front door + files): Detect's door and own board, Pin to Story Board from Detect with labels as tags, snapshot cards, moments sent as marks (emulator storyboard_detect 13/13); FLD-d 2 -> 1 (Note 9 look): -1
- 2026-12-10 FR1-lens2 physical sub-camera lenses open in the recorder (logical parent + setPhysicalCameraId, one fallback that dims a refusing lens), landed 204a9321d; jb-android 817/817, emulator 24 PASS, Note 9 queue 286 safety r2 + lens walk green (the Note 9 has no physical ids, so seeing one on a phone that has them is owed): 3 -> 1: -2
- 2026-12-10 DR4-c real shared drawing opens in Joy Brush (emulator sharein_real_drawing) and DR4-d picture-only export matches the preview shape (emulator nofilm_export: 1.600 / 1600x1000) (front door + files): -2
- 2026-12-10 VL-d on the Note 9 (queue 80, debug LookKnobAvatarBenchActivity through StudioVis.renderBlocking): Sound City's four own knobs at 188% each change the picture (Density 16%, Swell 16%, Height 11%, Flow 2.5% of pixels) while the look drawn twice and an ignored knob change 0; Density 188% costs 26 ms a frame vs 24.6 as made; Trap Halo's picture layer shows the Topps avatar (15% of pixels differ from the layer's own picture) and a performing take differs from a still one (3.6%) while both agree at the same take moment: -2
- 2026-12-10 VL-g: R16's backdrop seen on a real phone (queue 81r2, the Fold upright): Studio's art repeats behind the shrunk picture with no seam; the Joybot bloom half was done 10-28 on the Note 9 (BOT-1: Record Hop bloom 0.60 -> 'set the bloom to 1.5' -> 1.50 -> one undo -> 0.60): -1
- 2026-12-10 ANI-a: the wide-window drawer fix landed; take and moved-pin replay pass on the Tab S8 (queue 1008); stays open for tape drags and bone tap (3 points kept)
- 2026-12-10 W1-P086 look pictures back after a reinstall, proven on the emulator (look_pictures_reinstall 6/6); VL-i closed as the same work (front door + files): -4
- 2026-12-10 REC-dbl recorder double start found on the Z Fold 4 (queue 287, every take 0.0 s; FadCam code, also on the owner's Note 20 build): +2; REC-uw Tab S8 ultra-wide camera error 4 during a take (queue 289): +3
- 2026-12-10 REC-dbl proven: Fold walk 305 every lens records (29 s takes, were 0.0 s), Note 9 safety 310 back 624.8 s of 628 s and lens takes green (front 90 s take 97.5 s of 102.8 s, 1.3 s past the 4 s tolerance; the gate cannot delay a first start), emulator 24 + jb-android 817/817 (recorder): -2
- 2026-12-10 REC-uw cause fixed: a take's zoom now stays in the open camera's range (Tab S8 ultra-wide camera 2 got 0.5 on a 1.0-8.0 lens: error 4, empty take); tablet walk 307 ultra-wide 14.9 s (was 0.0 s), ZoomClamp fail-first 5/7 -> 7/7, jb-android 817/817 on the merge; 1 kept for failing over on any early camera error instead of a 0.0 s file (recorder): -2
- 2026-12-10 DOC-1t a Studio document's keys are diamonds on its timeline bar (draw, drag, one Undo; emulator doc_tape_keys 6/6) (front door + files): -1
- 2026-12-10 PRV-b: Note 9 looks at part previews seen (VisLab look strip, TextLab look chips, Avatar part chips + layer rows, JoyBrush layer column; entry 301); Studio room look still owed: -1. BOT4-a not subtracted: the Joybot "Take me there" tap hit the older button and landed in the Library, naming needs a TEST project.
- 2026-12-15 STU-5e Note 9 re-time (queue 34 r3): in-place write cuts the finish step ~0.5-1.2 s; layered exports stay encoder-bound: 5 -> 3
- 2026-12-15 STU-6a round 2 (glFinish) measured no better (queue 35), not landed; effect chain is GPU-bound (~21 ms/draw); round 3 started: 1 -> 3
- 2026-12-10 AVA-ij-ph closed: Note 9 queue 278 PASS 15/15 (door, walk-through, pose chips, looks, export chips; TEST scene trashed), pictures looked at: -1
- 2026-12-10 FACE2-b closed: Note 9 queue 108 AvatarFaceMaskTest PASS 13/13 by real taps, mask drawn on Topps on the real GPU, pictures looked at: -1
- 2026-12-11 W1-P028 JoyBrush Export as JPEG / WebP proven on the emulator (jb_jpeg_webp 11/11); the board sheet's chips and a phone look left (front door + files): -1
- 2026-12-11 AVA-e the dive into a character in a scene built (two taps or Open; the chair tab or Perform brings the scene back with the changes), emulator 21/21, fails first on the old room; the Note 9 look stays: -2
- 2026-12-11 AVA-e closed: queue 284 on a device PASS 44/44 (dive, chair tab back, changed built-in kept as yours, Perform whole scene, path tabs), 7 pictures looked at: -1
- 2026-12-11 TAB-c done: every room at four sizes on the cloud emulator (36/36, tasks/screens/sizes-20261210), STATE §10.6 sizes per wing: -3; found TAB-d TextLab locked upright: +2
- 2026-12-11 DLG-b resting heat shimmer built (RestingHaze + view, JVM 10239/10239, emulator dialog_haze 48725536639); device cost check left: -2
- 2026-12-11 W1-P015 the preview sounds every PiP the export mixes (sound-only tier; PiP loops do not exist), a phone listen left: -1
- 2026-12-11 DLG-b closed: shimmer kept, queue 1021 on the test tablet costs no frame time (p90 18-21 ms on vs 20-21 off) or heat: -1
- 2026-12-11 Joybot lane, Note 9 queue bot2e-proof-note9 16/16 on aad41f76e: BOT2-e Joybot no longer floods accessibility (his parts' moves stop at JoybotView), `uiautomator dump` reads the Library (112 labels): -2; FX1-c VisLab and TextLab Send to Studio each answered New project, landed in Studio with the look / title / song in the project file: -2; BOT6-e pairing screen opens with code, tabs, copy line and QR and Stop closes it: -2
- 2026-12-11 BOT4-c a VisLab look drawn on a Studio visualizer seen on the Note 9 (bot2e-proof-note9 vislab_5_landed.png: "Record Hop" look on the VIZ layer over its song); Joybot's set_visualizer_look vislabLook sets the same `setVisLook` the send uses (VisualizerActions:138, RoomLanding:93), its parsing tested: -1
- 2026-12-11 TAB-d done: TextLab turns (manifest no longer pins portrait; sideways the picture and its rows sit left, the sliders right, rearranged in place). Proof: emulator textlab_turn 13/13 on phone (48734001895) and tablet (48731327312), turn mid-edit keeps words, slider, open tab, Undo and the same room; also TextLab sliders in columns on wide panels (TAB-c finding, 48720361074) and a still that runs out of memory no longer kills the room: -2
- 2026-12-11 STU-UNDO-a proven on the Note 9 (queue 38, own TEST project): opening records no step, one Undo takes only the text and keeps the clip, Redo survives reopening and brings the text back, clip and text both there after a third reopen: 1 -> 0. New STU-UNDO-b (undo badge read 0 right after adding a text): +1
- 2026-12-11 STU-UNDO-b by design, no change: a new text's undo step is recorded when the text drawer closes (folding its style edits into one step, W5-2); queue 38's shot was taken with the drawer open: 1 -> 0
- 2026-12-11 AUD-1c re-estimated 2 -> 5 (a video's or PiP's clean copy must replace the file's own sound in export and preview; handed to the Studio Voice session): +3
- 2026-12-11 AVA-l closed: queue 1021 on the Fold (cover screen) PASS: a layered file through the room's door, the clipped layer cut to the one under it, the unclipped one whole; picture looked at: -1
- 2026-12-11 JB paint rows side session (rechecks): WC-b proven (queue 92: kill check, probe and break test PASS): -1; DRG-c proven (queue 95: lines on, off, mirror, fillBench PASS): -1; BUI-c proven (queue 96: thinner 0-3 idle in 1.6-5.8 s with the whole wet curve, b1b9e85bd): -1.
- 2026-12-11 JB paint rows side session: L1 closed, 5fd1b277e (T1-T5 failures injected on the host; each test fails with its fix undone, 12 failures, and passes with it): -3; WC-b landed e0f99f161: 2 -> 1; L2 landed f63ebcf24: 3 -> 1 (queues 90, 91 owed)
- 2026-12-11 TAB-b the layer column floats anywhere on a wide window (built, cloud-tested), a tablet look left: -2
- 2026-12-11 IMP-a Krita speed confirmed in source + replayed fast-stroke test (fail-first), a phone draw left: -2
- 2026-12-11 JB paint engine (9): OIL-d Note 9 films, each oil switch off then on (Passage, Wet paint, Thick paint, Hairs; queues 298-299, tasks/screens/oil-films-20261211), STATE row, help joybrush_oil: -2. phone.ps1 now quotes # ; ' & values for the device shell (queue 297 proof). Totals re-added by script.
- 2026-12-11 W1-P026 way back landed: Avatar room Menu › Back to the drawing reopens the JoyBrush drawing a character was pinned from (emulator AvatarBackToDrawingTest pass, nodrawing fault fails; JoyBrushDoorTest 56/0): -1
- 2026-12-11 AVA-v added (orchestrator, from lobby-library-build): a second send of the same drawing to Avatar must update its character, not make a new one: +3
- 2026-12-11 AVA-v built and emulator-proven (fail-first, then 17/17); only its device run is left: 3 -> 1, -2
- 2026-12-11 AVA-w (Scene group, 13 classes) and AVA-x (9 other classes) added: Avatar emulator classes the old 6-class "all" never ran, failing in the new every-class run: +10
- 2026-12-11 AVA-v closed (device run ava-dhv-device on the Fold: every check PASS): -1. AVA-d closed (same run: every AVA-d check PASS, pictures saved): -2. AVA-y added (emulator video export coverage; KeyVideo skipped on x86): +1
- 2026-12-11 AVA-z added (room garbage while walking in a scene, orchestrator: profile and cut): +2
- 2026-12-11 FILE-a cover picker built + doc-name decision (frames done 12-09), a Note 9 look left: -4
- 2026-12-11 DOC-1m VisLab look as a document page background landed (emulator 48751490841 every check PASS, DocVisBackTest PASS on the Pixel 4), a Note 9 look left: -1
- 2026-12-11 ANI-a: bone tap fixed and passed on the Note 9 (queue 1013); tape drags left: 3 -> 2
- 2026-12-11 SpriteLab P058 onion pin, P060 pane swipe and P061 undo after reopen proven on the Note 9 (queue 1012, each with a failing control); P061 needed a fix (every open wiped the saved undo): no rows, 0
- 2026-12-11 DLG-f toast: Joybot sits over the first word of a banner message (found in the emulator shot 03_gone_note): +2 (fix + jvm test written same day; row stays 2 until cloud run + owner look)
- 2026-12-11 DLG-f toast Joybot-over-word fix proven by DialogKitJoybotClearTest (failed first, cloud studio 354/0 run 48749715055, build 48750201267): -1; the owner's Note 9 look stays (1)
- 2026-12-11 DLG-c glass look and Joybot at 104 dp proven on the new API 33 emulator profile (phone33: blurred picture behind a see-through card vs solid on API 29, same APK, runs 48746281133 / 48749149577; Joybot view 205 px = 104.1 dp at density 315): -2
- 2026-12-11 VL-i and W1-P086 rows removed: both done 12-10 at 0 points
- 2026-12-11 W1-P007: the VisLab half built and emulator-checked (the visualizer's knobs follow an object); the row keeps its 1 point for the Note 9 check: 0
- 2026-12-11 TAB-e added: the lobby search palette spans the whole 2560 px tablet (found in the DR2-e wide shots): +1
- 2026-12-11 AUD-1c built and landed: clean-up copies replace a video clip's / PiP's own sound in export and preview (CleanSoundSource media source for the export loader, gapless playlist, single-clip and PiP players; CleanUpTarget gives the drawer one card for sound and video clips; Studio Voice on video clips; ping-pong legs via a reversed copy). Proof: CleanSoundTest 22/0 (does not build on joy-creator), SoundDrawerTest 44/0, cloud Studio 355/0 (cc36ffb7c), emulator aud1c_clean_video 48752991935 (export On 1320 Hz -21 dB vs 440 Hz -109 dB, Off the reverse, 120 frames identical, preview probe 8/8). Ping-pong needs ffmpeg (arm only): Note 9 queue 1015: 5 -> 1
- 2026-12-11 AUD-1c Note 9 ping-pong (queue 1015): backward legs play the clean copy reversed, forward and loop legs clean (1320 Hz -21 dB over 440 Hz -89 dB): 1 -> 0
- 2026-12-11 STU-5e encoder hint landed (ExportManager: operating rate 240, priority 0 by default): Note 9 queue 1016 new 28.6/21.8 s vs old 29.7/29.6 s, 64.2 vs 64.1 MB, SSIM 0.9961 both pairs (1013: 22.0 s vs 29-33 s); left a second phone's encoder: 3 -> 1; totals re-added by script (Wave 1 rows sum 123, the table said 111)
- 2026-12-11 STU-1d C6 rest on the emulator (stu1d_c6_rest 48790651369, 8/8): bent-sprite pin link, Follow what? map and list, visualiser two columns; new bug found and fixed in the same change (Follow what? empty since 12-04: JoyDialog.setView; DialogKitRoutingTest 48/48, 47/48 before; cloud Studio 358/0): 2 -> 1 (Note 9 look of the picker)
- 2026-12-11 TAB-e done: the lobby search palette keeps to Settings' centred 640 dp column on a wide window (emulator palette_column tablet33 4/4 run 48762629537, build without it fails 48761211844, phone 3/3 48760853555): -1
- 2026-12-11 JB paint engine: MED-d done, shader programs saved as the driver's binaries in the app's own folder: the first wash after an app update waits 88 ms, not 1.45 s (Note 9 queues 342, 343; cloud jb-androidkit + jb-core PASS): -1. Totals re-added by script.
- 2026-12-11 Note 9 looks read: PRV-b done (Studio transition picker shows a picture per transition, entry 339): -1 (row removed); BOT4-a routes proven (entry 338): -1; REM-overlay idle helper bar seen on the Note 9 (entry 340): -1
- 2026-12-11 FLD-d1 Story Board pinboard look (Note 9 queue 328, picture looked at: warm ground, paper cards, tape, tilt, numbers and names readable; drag then one Undo put the order back): -1
- 2026-12-11 STU-6a round 3 landed e2d6a5862 (effect chain at the shown size during playback; export and paused frames unchanged); Note 9 A/B queue 40: Steamed and Stained Glass janky halved, plain unchanged; Caustics still ~40%: 3 -> 1
- 2026-12-11 ANI-a tape slide proven on the Note 9 (1017) after two fixes: a default swing thinned to loose keys (no bar), and a bar's middle could not be grabbed at ordinary zoom; the stretch is left (a stretched bar falls apart): -1
- 2026-12-11 DOC-1j, DOC-1k, DOC-1s Studio document on the Note 9 (queue 1017, build 801599ec7, pictures looked at: page drawn with sharp words, Document tab rows with diamonds, Outline tap puts Part 3 at the top as a Scroll key, Undo takes it back; preview = export 0.00 mean diff at 0/2.5/5 s, planted fault caught): -3
- 2026-12-11 LIB-trash found: Library sheet Move to Trash leaves a camera take in place and closes silently (Note 9 queue 344; diagnostic 346 queued): +2
- 2026-12-11 ANI-a closed: the puppet tape's stretch keeps a take one bar (it fills the gaps it opens from the motion), and Note 9 queue 1018 passed the live take, tape slide, tape stretch, bone tap and moved-pin replay (scripted finger; owner feel-check stays on the card): -1
- 2026-12-11 W1-P007 VisLab half proven on the Note 9 (1019, LookKnobAvatarBenchActivity -e mode follow); the row keeps its 1 point for the Studio half's phone check: 0
- 2026-12-11 UI-TOPBAR side drawers proven on the tablet33 emulator both ways round and phone33 sideways (topbar_drawer, runs 48790246338 and 48791579812; a planted overlap is caught): -1
- 2026-12-11 FX1-b carry show on wide screens (front door + files): tablet33 both ways round and phone33 sideways pass carry_show_wide (question rows clear, one bright Joybot by it; old builds fail); fixes: kit's own Joybot off the question with the show, kit dim/blur cleared after show, kit card measured and lifted; FX1-b 2 -> 1 (Fold unfolded left): -1
