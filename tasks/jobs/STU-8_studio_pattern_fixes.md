# STU-8: Studio's repeating bugs fixed at the root

**Milestone:** M3  ·  **State:** 🔨  ·  **Owner:** Studio pattern review session (`claude/studio-patterns-9bd7ed`)  ·  **Checked:** 2026-12-15 against `34fcd22c8`

## Why it matters (for the user)
The same kinds of Studio bug keep coming back: stale settings on a newly tapped object, pause that does not stop,
cuts and trims that keep the wrong side, preview and export disagreeing. They share four causes. Fixing the causes
stops the next twenty reports, not only the last ten.

## Done when
- [ ] Every row STU-8a to STU-8x in [POINTS](../POINTS.md) is closed with its proof.
- [ ] The owner's 31 Studio items in [the review](../studio/STUDIO_PATTERN_REVIEW_20261215.md) section 1 are each
      fixed and seen on a phone, or named as waiting on him.
- [ ] STATE.md rows for what changed for the user (cut/trim of PiP and sound, frame step, export report).

## Where it stands
2026-12-15, three landings (see [the review](../studio/STUDIO_PATTERN_REVIEW_20261215.md) sections 6, 7 and 8 for the
tables). First: C-1 cut and trim, C-2 lane rule, A-1 the "edited" pulse, and five small fixes. Second: A-2 (the tool
tiles and the open drawer follow what is selected), the rest of A-1, two parts of B-2 (a paused picture-in-picture
follows small moves; the preview returns to the playhead after an export), D-1 (the finished screen lists what the
export left out), names findable, new objects go to the lane touched last, blocked lane chips greyed. Third: step 1
of the play/pause owner (a pause tap while play is still starting pauses; no restart after the user's pause; an export
never comes back playing).
Each has a test that failed on the old code first; the Studio suites and a full compile ran on the cloud, and four
emulator checks drive the real editor (`stu8_pip_cut`, `stu8_drawer_follow`, `stu8_export_return`,
`stu5e_direct_equality`).
**Nothing here has been seen on a phone yet** (the three queue phones were offline all day). 22 of the owner's 31
Studio items are now built and waiting for a phone look, 6 are partly fixed, 3 are open.

The 12-13 spot fixes (`74be638c6`, `d637db279`, `397360013`, `7fe489a95`, `d385fa768`, `7c8da1e4e`, `d679bb6cc`,
`ab7e3e003`, `9409e5aa0`) are on `joy-creator` with no phone proof (STU-8w/x).

## What is left
Order. Each lands only with a fail-first test and green Studio suites.
- [x] STU-8f C-1 `model/ItemOps`: PiP and sound cut, front trim, end trim (built `36e061a90`; phone look owed)
- [x] STU-8g C-2 `model/LaneRules`: lane buttons refuse an overlap (built `dda86f259`; the Lanes tab's chips
      greyed `e450cbc46`; phone look owed)
- [x] STU-8a A-1 one "edited" pulse (built `77b91369e` for the picture, `bc629bd03` + `2ade1213a` for the tiles
      and the open drawer's numbers; phone look owed)
- [x] STU-8b A-2 one selection funnel: one `refreshToolRow()` for the seven tiles (`bc629bd03`), the open drawer
      follows the film, "nothing" and a replaced project (`6c475f466`, `tools/DrawerOwner`). Owed: the small Loop
      and Opacity drawers, phone look
- [x] STU-8c B-2 one "show this frame": built so far, a paused PiP follows small moves (`e5909b7ce`), the
      preview returns to the playhead's frame after an export (`372b9333f`), and a paused film rests on the frame
      on screen, which is the frame a one-frame export gives (`18fd14d7d`, `player/PausedFrame`), and a scrubbing
      finger is shown the exact frame (`855ae5fb7`, `c77b5bdd1`, `player/ScrubSeek`). Split, Remove
      section and Paint this frame while playing use the frame on screen (12-22); frames are found by deep zoom
- [ ] STU-8d B-1 transport (staged): step 1 built (`e8017713b`, `9129ad306`, `player/PlayIntent`): a pause tap while
      play is still starting pauses; no restart after the user's pause; an export never comes back playing.
      A pause inside a transition built (`65aa5d828`, `7b7040c9d`, `player/BlendRest`, `player/FramePump`): a shader
      transition follows the film's own clock and rests with the film. The engine switch landed 12-16 (`4f12092ba`,
      `player/EngineHandover`; Note 9 1125 passed, control 1126 failed). Open: finger checks on a phone
- [x] STU-8y a plain dissolve is drawn too dark while it plays (built `9c3bbbef1`; emulator 241 against 183, Note 9 248)
- [x] STU-8z a blank moment at a pause inside a shader transition; a hole in the window around the picture on Android
      before 12 (both built `9c3bbbef1`, `1ccec131e`; both proven against the app from before on the emulator, runs
      49668759668 / 49674520827 against 49668843407 / 49674605316; Note 9 runs 1066-1068)
- [ ] STU-8e B-3 units through `PreviewClock`, lint
      (12-16: sped loops' playhead, clock, stored time and layer-move resume in film time; ratchet lint `tools/check_speed_maths.py`,
      113 lines left to move; STU-8af loop pass span; a 2x one-frame export still 2 film frames early)
      (12-17: all moved onto PreviewClock / SpeedSpan, lint at 0; a transition's second player plays through
      playerManager.playAlongside. STU-8e closed.)
- [x] STU-8h C-3 one edit bracket (built 12-16 `554cec040`, `db26608ee`, `0f7a22f70`; JVM 5040 with four planted faults,
      emulator `StudioEditBracketTest` against the app from before; Note 9 queue 1090 passed; review section 15)
- [x] STU-8i D-1 the finished screen lists what the export left out (`53a26541e`, `b2ac36429`; phone look owed)
- [ ] STU-8aa a shader transition starts drawing late (found by `stu8_blend_pause`, 12-15)
- [x] STU-8n D-6 a visualiser is an ordinary lane, and masked/blended PiPs in true order (recovered and landed 12-15,
      `b6f5f1731`, `917268dd9`, `8e99e718c`, `5df664c2a`; emulator run 49690169079; Note 9 queue 1106 passed 12-16;
      review sections 12 and 17)
- [ ] STU-8ab a still loop's paused hold shows the clip's first frame; its exported hold is lighter (found 12-15)
- [x] STU-8m D-5 VisLab looks repeatable (built 12-16 `01f71550b`, `e6072643e`, `a91216032`; JVM `run-tickplan.sh`,
      film-export emulator 5/5 run 49766752855 against 0.00% on the app before, Note 9 queue 1097; 12-16 cloud emulator
      on SwANGLE: scrub 2.03%, play 7.67%, two clips 1.14%, under a PiP 3.25% off the export, run 49825979280;
      review section 16)
- [x] STU-8o D-7 the parity test widened: four VisLab cases (fail first 3 of 4, run 49737796706; pass run 49825979280);
      the TextLab title case passes once STU-8ag is fixed (run 49852359489, preview vs export 0.84%)
- [x] STU-8ag a TextLab-look title plus an adjustment layer exported the film white under the Invert layer on the
      emulator (older route, forced by the look; the Surface-drawn title left an external texture bound on units 0/1 and
      the next frame's Invert pass read its input as empty). Fixed e90e3f90e: `PipGl.unbindExternal()` after the
      external draw, a new external texture and a Surface latch. Note 9 never showed it (queue 1170 before, 1171 after,
      `stu8ag-look-invert-note9.ps1`)
- [x] STU-8ad a ping-pong loop's reversed copy made in pieces (landed 12-16, `ReversePieces`; Note 9 540p 347 MB against
      1591 MB on the old code, 1080p60 made at 545 MB with no crash); STU-8ae the copy cache knows the file (size and date)
- [x] STU-8ac the emulator's GL dies in some Lyric Flight one-frame exports: the emulator host's SwiftShader GL renderer
      segfaults in its own generated code (qemu RenderThread core, gdb); `vislook` boots on SwANGLE (`+swangle` for any
      case) and passes 4/4 (run 49825979280)
- [x] STU-8j D-2, STU-8k D-3 (built `1cde2da5d`, `7b8b0acac`; the chunked route `10ad7d3f3`, Note 9 queue 1104; a look
      at the named steps owed), STU-8l D-4 (`d2bd0f5ce`; first showing `e60123034`; review section 17)
- [x] 12-16 proofs: STU-8j staged on the cloud emulator (debug door `spoil_snapshot`, a TEST project): "could not read
      your project", Details names `SNAPSHOT_UNREADABLE`, Retry offered, snapshot kept (run 49839352443); STU-8l Note 9
      screen recording: queue 1168 caught 2 plain-word frames while playing, fixed (`b32e95483`), queue 1169 0 of 650
- [ ] STU-8d the buffering blip: measured, not a fault (emulator run 49675701105, Note 9 queue 1069); the engine
      switch landed 12-16 (`4f12092ba`; Note 9 queue 1125 passed 6 of 6, control 1126 failed 4)
- [ ] STU-8p E-1 speed on a sound clip (it follows what the film clip's own sound does at speed); start from the
      unfinished `ccbe43951` on `claude/audio-clip-speed-wip-20261213`
- [x] STU-8q O-1, STU-8r O-2 (built `ea7de468c`; phone look owed)
- [x] STU-8s names findable (`673f42093`), STU-8t the touched lane (`bbf75f011`); phone look owed
- [x] STU-8u, STU-8v the merged Move drawer (landed 12-18, seen on the emulator 12-22)
  - 12-16 options page for the pick: `tasks/design/UI-Studio-Move-drawer-options.html` (artifact "Studio Move drawer options"): four directions at Note 9 size, parts A-J swappable, working mini timeline, copy-picks line. Build target: one `ObjectDrawer.Tab` replacing Lanes + Move-in-time, on `LaneRules`/`ItemOpsBind`; align to another object is new
  - Owner 12-18 (comment on the page): "If multiple items are selected this aligns them to each other". Rule: several selected = align to each other, no target; the first selected stays put (my call, asked him).
  - Owner 12-18 (comment on C4): the arrows are for people who struggle with touch; usually they mean 'in front', so a blocked arrow should hop past to the next free lane (a lane is made if none), and a new lane beside it should be a separate choice. Added option C5 (arrows jump past, + twins put it in a new lane right beside it); my pick, awaiting his.
  - Owner 12-18 (comment on F): flags on a video vs trim, what Full means for a video vs a title, what align-to-playhead does when blocked; asked for an architectural principle. Proposed on the page ("One rule for every button"): each button keeps one thing fixed. Line up = move, keep length (targets: Playhead, an object, each other). Flags = move that edge to the playhead, trim or stretch (a video is capped by its footage; stops at a lane neighbour). Full = grow until stopped (a gap fill), second tap = free lane in front + whole film (for a video: all footage). A taken spot never refuses: it hops in front to the nearest free lane or a new top lane, one Undo. Awaiting his answer on the second tap of Full (my pick: 1).
  - **LOCKED 12-18, owner in chat:** "Move drawer picks: A3 B2 C5 D2 E1 F1 G3 H1 I2 J1" = one strip (slides sideways), arrow-only square buttons, arrows hop past a blocker (+ twins for a new lane beside it), faint + offer when blocked, his flag icons, all three flags, align target = nearest by name (tap to cycle; several selected = align to each other), new time-edge align icons, small headers, tab called Move with the lanes icon.
  - Owner 12-18 in chat: "I thought that's what the checkered flags did" (align to the playhead). So the flags move the object to the playhead (same length); the separate Playhead chip is gone from the page. Then he raised that an image could stretch but a video can't, so the same flag would do different things by type, and asked for a simple, elegant resolution. (Superseded by the next line.)
  - **Owner 12-18 in chat (the flag rule):** "In every case except for video, flags stretch out towards the destination ... The only one that doesn't do it is video and audio clips because they cannot stretch without changing their time ... for those two types of objects, we have a different set of icons that is similar, but slightly different". Rule: picture/title/sticker/sprite/text = the flag sends that edge to the playhead (stretch or pull; stops at a lane neighbour); video/audio = the flag slides the clip, same length, so its start/end lands on the playhead (a taken spot hops in front); Full on a clip = all its footage, up to neighbours. Clip flags = his flags drawn smaller over a two-way slide arrow (rough; for Fable after 12-22).
  - Owner 12-18: the lane buttons need icons that tell 'hop over to a free spot above' from 'insert a new lane between'. Fable hit its limit (resets 12-22), so the page has rough Opus takes as part K (K2 Around it, K3 Through it; source `tasks/design/move-drawer-lane-icons.js`). Final icons: a Fable art card after 12-22.
  - Owner 12-18 sketch (chat image): new lane = lane dots at each end, two lanes on the left become three on the right, the ribbon bends from the bottom lane into the new middle one; bright dots = the lane it leaves and the lane it lands in, the rest dark; below = flipped vertically. Drawn as K4 "Your drawing" (`tasks/design/move-drawer-lane-icons-own.js`), with the hop drawn the same way (my extension: it arcs over the middle lane's object). That sketch is the brief for Fable.
  - Owner 12-18 sketch (chat image): time-row icons as 'a bar stretching out until it can't anymore': an arrow over the ribbon toward a playhead line drawn in the playhead's colour (left = Start here, right = End here), both-way arrows and no playhead for Full length. Drawn as E4 "Stretch bars"; for a clip the bar is shown moved, with an outline where it was. Full length rule as agreed: grow both ends until a lane neighbour, the film's start/end or (clips) the end of the footage stops it; a side with room keeps growing when the other is blocked.
  - **FINAL PICKS, owner 12-18 in chat:** "let's go through it because it has a very clear up and down arrow. But when adding a lane, let's do some sort of hybrid of through it and what I drew ... for music and videos, your icons of my drawings are perfect". So: `A3 B2 C5 D2 E4 F1 G3 H1 I2 J1 K5`. K5 = hop arrows from Through it, new-lane arrows = Through it's bold arrow bending from its lane into a new lane between two (`tasks/design/move-drawer-lane-icons-final.js`); E4 stretch bars, with the moved-bar version for video/audio. The second tap of Full length was not answered; building my pick (a free lane in front, whole film), listed for him to check on the phone.
  - **12-18 BUILT and landed (STU-8v):** spec `tasks/design/STU-8v_move_tab_build_spec.md`; `model/MovePlan` (+ `tools/jvm-harness/MovePlanTest`, 63/0 after 16/47 on a stub), `move/MoveSubject`, `tools/MoveTab`, 12 `ic_move_*` drawables, `colors_move_tab.xml` (green lane colour resource), `strings_move_tab.xml`; wired into the text, image, document, proxy, sprite, PiP (video and still) and sound drawers; several selected = batch menu Line up starts/centres/ends. Builder's own calls: a PiP move does not shift its motion keys (as a drag); a slide stops at 0 only; a locked object's buttons refuse with a toast; the multi-select anchor is the first object the marquee hands over. Emulator: lane buttons + undo proven; time and line-up still owe a device pass (POINTS STU-8v 2).
  - Owner 12-18: "make the things that are not the arrow multicolor" so the bars read as separate things. K5 lane bars are green (the lane/blocker), the arrow keeps the ink colour; pink is the playhead's, so not used for lanes. On the phone: a palette colour resource, never a hex in the drawable.
- [ ] STU-8w/x phone look at the 12-13 fixes

## Specs, handoffs and evidence
- [Studio pattern review 2026-12-15](../studio/STUDIO_PATTERN_REVIEW_20261215.md): the families, the lines, the fixes.
- [Owner's list](../OWNER_GRIPES_20261215.md).

## Files and traps
- `app/src/main/java/com/fadcam/ui/faditor/FaditorEditorActivity.java` (56,000 lines): every fix touches it. One
  writer at a time; helpers work in their own worktrees on other files where possible.
- `layers/LayerGestureController.java`, `timeline/EditorTimelineView.java`, `player/FaditorPlayerManager.java`,
  `export/ExportService.java`, `export/ExportManager.java`, `overlay/TextBoxView.java`.
- The activity cannot run on the JVM. Put the logic in small pure classes under `model/` and test those; prove the
  wiring on the cloud emulator.
- Preview and export must agree: C-1 changes only how in/out/start are written, never how they are read.
- Emulator check for the PiP cut: `tools/cloud/emulator/scripts/stu8_pip_cut.sh` (seeds a project, cuts, reads the
  saved project back, one Undo). Until the script is on `joy-creator`, run it with
  `$env:CLOUD_BUILD_WORKFLOW_REF = "<your pushed branch>"` so the cloud takes the scripts from your branch.
- Keys on a clip (volume, opacity, pan) are on the clip's own clock; a PiP's place and size keys are on the project
  clock. A cut or a front trim must shift the first kind and leave the second alone (`ItemOpsBind`).
- 12-15 eighth landing: STU-8p, a sound clip's own speed (4a583c6ad, 8e8b6a5fa). Review section 13. Left: a phone listen.
- 12-15 ninth landing: STU-8c frames by deep zoom (c55ef1747, d5fcea30a, 2fa35d01b, 8914d2b44, e4552e258). Review section 14. Frame-step buttons dropped by
  the owner. Left: a phone look.
- 12-22 emulator pass over the rows that owed a look (the project lead accepts emulator proof for flow and layout): STU-8c, 8g,
  8v closed. Found and fixed on the way: no Move tab on a visualiser or an adjustment layer; Split while playing cut another
  frame than the one shown; a PiP or sprite's selection box stayed behind its slider; small panels lay over the open drawer;
  the Move tool's arrows acted on the film clip with a title selected; a quick double-tap on the picture was lost when the
  app was busy. Open: STU-8ah (a pale box left inside the frame after a PiP is slid past the edge). STU-8w stays (touch feel).
