# HYG-5: Make STATE.md true

**Milestone:** M0 (and the last step of every other job)  ·  **State:** 🟡 help mapping done 12-05; whole-product pass open  ·  **Owner:** open  ·  **Checked:** 2026-12-05

## Why it matters
STATE.md is the catalogue Joybot's in-app help and every advertised feature are built from. If a
feature is missing there, users cannot ask Joybot about it and the owner will not advertise it. If a row
is stale, Joybot gives wrong help and the store listing lies.

## Done when
- [ ] Every user-visible feature built since 2026-10-01 has a STATE row: what the user gets, where they find
      it, proof level (🟢 only for phone-proven), and its help mapping.
- [ ] Every 🔴 and 🟡 row in STATE has been re-checked against the current code since 10-27, and fixed.
- [ ] STATE's header says the date of the last full pass.

## Where it stands (10-27 spot checks, not a full audit)
STATE was last fully passed on 2026-09-09; sections have had scoped refreshes since (JoyBrush 10-26,
VisLab 10-27, Joybot 10-24). Spot checks found:
- **Missing:** timeline bookmarks and regions (not committed yet: STU-3). No row for Library v2, Settings hub,
  Recently Deleted v2 or the Home recorder restyle (built and phone-verified 10-16 to 10-20 by the UI sessions).
- **Probably stale:** §9 #8 "remove_silence is report-only" (Joybot's plan says it really cuts since 10-14);
  §9 #10 "No automated tests at all" (there are 66 JVM harness scripts under `tools/jvm-harness/`);
  §9 #11–12 "sprite animations and cell names are write-only" (Joybot names cells since 10-15; check);
  §8 "New intro copy 🔵" (never saved: S5); §7.5 "Object drawer header 🟡" (check).
- §1 recording rows marked "~" are inherited claims from August, never re-verified.

## What is left
- [ ] List every commit on `origin/joy-creator` since 10-01 whose subject names a user-facing feature;
      check each has a STATE row. Add missing rows at the honest proof level.
- [ ] Re-check every 🔴 and 🟡 row against the code; fix or upgrade with evidence.
- [ ] Re-check the "~" rows in §1–§4 (inherited claims).
- [ ] Ask the Joybot and VisLab leads to confirm their sections (BOARD message), and the JoyBrush lead §5.6.
- [ ] Add the help mapping wherever it is missing.

## Files and traps
- STATE is shared by every lane: edit rows, never paste a whole old copy over it.
- Proof levels: 🟢 means the owner, or an agent on the phone, actually used it. Compiling is 🟡.

## Progress

**2026-10-27 first pass (session "Joybrush roadmap task", account C, fork of the R8 session):**
- [x] STATE section 7.6 added: Library v2, Settings hub v2, Recently Deleted v2, Home recorder / Remote / Smart Detection, About, JoyBot switch, sub-screens, lobby truth pass, slanted chips. All 🟡 (agent-checked on the Note 9, owner has not accepted).
- [x] STATE section 9 rows 8, 10, 11, 12 corrected against the code (remove_silence cuts video but refuses audio; tests exist; sprite animation chips exist since 09-13; cell names are read and written; `Cell.tags` still unwritten in `ai/`).
- [x] Checked and found already covered, no change: Joybot (section 6, 8 rows), Joy Creator folder / Space / Copy-Move-Leave (7), Studio effects and Echo Trails (5.5), timeline marks (STU-3 owns that row).
- [ ] **Still missing a row** (the lane owner should add it, I did not touch these sections): JoyBrush layer operations (Lock row, Merge Down, Flatten, Freeze), export of the whole drawing or one board, "Tilt with phone keeps the screen from turning" (JoyBrush lead, section 5.6); Joybot Director mode, recipes and hands-free (Joybot lane, section 6); sprite pin links (Studio, section 5).
- [ ] Re-check every 🟡 and 🔴 row in sections 1 to 6; re-check the "~" rows in sections 1 to 4; ask the VisLab lead to confirm section 5.5 (its R8 to R14 rows are ahead of the roadmap row).

**2026-11-04 second pass (agent, against `joy-creator` 63c054ac6; STATE header says the same):**
- [x] 1224 commits since 10-01 grouped (143 touch `app/src/main`, ~595 touch JoyBrush/other code, the rest are docs/tasks). STATE sections 1 to 3, 5.5, 6, 7 and 8 were already current to 10-28 from the lane owners' own updates; only gaps were filled.
- [x] Rows added: sprite pin links; rotation-fold fix (D.02a); drawer toggles one undo step; Studio drawer polish; image overlay effects in the paused preview; hover-label sweep + Add asset Sprite row; audio fade sliders (+ blank audio project names); floating visualiser safety; recorder mode-switch stuck picture; Joybot jobs outliving the chat / On top / Show me; Joybot chat colours + offline message; Space multi-select to Trash; README and PRIVACY drafts. All 🟡, none claims more than the commit or handoff says.
- [x] Rows corrected: section 5 "Bend on sprites: Not built" (it is built, section 2 says 🟢); Luma key (a luma matte exists in model, preview, export; no luma key found); B-roll "fails on audio" (fixed, section 9 #2); disguise icons (S19 removed the build flavours, the 30 manifest aliases are still there); "16 of 2,820 strings say FadCam" now 19 of 2,844; section 9 #10 harness count 65 to 69; privacy-policy line in section 10; duplicate plugin row in 5.5 dropped.
- [ ] **Left for the JoyBrush lead (section 5.6, not edited):** no row for layer operations (Flatten Lower e98547c75, Lock, Merge Down, Freeze), scoped selection rows in the layer panel (7f779fd54), the Select swap list in the brush drawer (388c1ab7c, D25), line clipboard Copy/Paste hardening (many LEAD PATCH commits 10-24/25), brush settings live preview specimen sheet (64ffc8b2d), Knife 2 (02fde3cf0, 8b08a1509), Oil Leans Covers/Carries (4a9c8f0d1, 7e92d951c: row 352 mentions them only as "isolated / audit needed"), the Joybot button in JoyBrush's top bar (147c19c00, dc029acbb), whole-drawing / board export, "Tilt with phone keeps the screen from turning" (not found by me in any commit subject). Row 352 and the "Water speed"/default-on-24-tile-water-park commits (c6f062e8e) should be reconciled by the lead.
- [ ] **Not done:** the inherited "~" rows in sections 1 to 4 were not re-proved (only checked for contradicting code); 🟡 rows in section 5 (avatar/puppet), 7.5 Object drawer header and section 8 "New intro copy" were not re-checked; the VisLab and Joybot leads have not confirmed their sections (BOARD message not sent).

**2026-11-23 third pass (build queue job 4, Sonnet; 312 commits on `joy-creator` since 11-17, 113 of them STU-7, AVA-1 and FACE-1):**
- Grouped: Avatar Studio web pilot (rounds 3 to 21c, scenes, stances, walking) and the FACE-1 / SHRUG-1 face and shoulder capture; AVA-1 phone slice 1 and the shared file format; STU-7 motion blur C1 to C3 (Codex); Codex audit round 4 fixes; BOT-5 / BOT-7 Joybot moves and tricks; HOVER-1; STYLE-1; JBX-35 picture tiles; papers; the Codex-held rest; docs and website.
- Already had a true row, checked against the code: FACE-1, face pins, SHRUG-1, the AVA-1 pilot, Scenes, the phone spec, BOT-7 do_trick, FX-1 hand-off, Open as it is read, paper fibres, motion blur (hidden: `hidden_features.json` lists `studio_motion_blur`, `FaditorToolRegistry` honours it).
- Rows added: AVA-1 phone slice 1 (room skeleton, reachable from the lobby and **not hidden**), HOVER-1, STYLE-1, the round 4 hardening. Header dated 11-23.
- Fixed: the Joybot `avatar` help topic said the room "needs a project" (stale since SHELL-04); now says it opens on its own.
- Found: the lobby Avatar door's New now opens a skeleton that does nothing yet. Owner or lead to decide: hide it (one line in `hidden_features.json`) or keep it for testers.
- **Help owed (not added; each needs a real topic, not a small text change):** the new Avatar room (wait until it does something); face pins and shoulder shrugs (web pilot only on the PC, so no phone help yet); hover labels (none needed); tick boxes (none needed); motion blur (hidden; C7). The Joybot `avatar` topic still describes the older Avatar Studio.
- Not done: the inherited "~" rows in sections 1 to 4 were not re-proved; the JoyBrush section 5.6 rows were not re-checked against 11-17 to 11-23 (few JoyBrush commits besides the engine round 4 items); VisLab and Joybot leads have not confirmed their sections. Card stays open.
- `python -B tools/check_joybrush_docs.py`: run below.

**11-23 night, job 14 (help):** seven topics added to `HelpBook` (`joybrush_import`, `joybrush_guides`, `joybrush_fibres`, `send_to_studio`, `studio_title_sliders`, `joybot_tricks`, `joybot_report`), STATE rows now name them, ten natural-question cases added to `IdeaEngineTest` (1311 pass, 0 fail, run locally; the cloud `joybot` suite also passes: flights 88, bench, bridge 26). Still no help, on purpose: the new Avatar room, face pins and shoulder shrugs (PC pilot only), motion blur (hidden), hover labels, tick boxes and part previews (not features to ask about). Not done: sprite pin links, audio fade sliders.

## 12-05: roadmap reconcile (Claude Sonnet 5.5, docs only)
Every ROADMAP job row re-checked against `joy-creator`, the cards and the BOARD; rows added for cards that had none.
STATE.md: Avatar phone room and scenes rows replace the false "skeleton" row; STU-6, Studio Voice, PiP sound, section 9
row 15 and other stale lines corrected; rows added for true layer order, sprite effects, preview timing and snapping,
"What can I do here?" and large-drawing opening. The gap check read commit subjects since 11-25, not every diff.
Still open: the whole-product pass, inherited "~" rows, and the many "Help: pending" rows.

**2026-12-05 help sweep (Claude Sonnet 5.5, "Help sweep"; with [BOT-2](BOT-2_joybot_everywhere.md)):**
- [x] Help mapping: all 72 STATE rows that said help was pending, owed or partly pending now say where it stands:
      65 name Joybot topics, 3 need none (a fix, new icons, an automatic card preview), 4 are not in the phone app
      (three about the PC web pilot, one the written avatar spec).
- [ ] Still open from this card: the whole-product pass, the inherited "~" rows, re-checking 🔴 / 🟡 rows.
- Stale STATE wording seen while reading the code, rows not rewritten: Avatar characters in Studio are said to be
  standing pictures only (the code now uses the real solver by default); the live pill is said to be in every room
  (it is attached to the main screens only); "low-bandwidth export" is the Draft (fast) chip or Quality Low;
  motion detect Sensitivity and Post-roll are on the Motion Lab screen. Not checked on a device.

**2026-12-06 pass (Claude Opus 5.5, thread "Refresh feature list and store assets", docs only, no phone):**
- [x] Commits of 12-05 evening and 12-06 read (Avatar ship checklist lanes C to P, HERO-1, TWEEN-LIVE, Smart Detection, hover sweep, lobby idle): STATE already had rows for all but the Avatar checklist; `avatar.room` now records 42 of 43 ticked on the Note 9 by the checker, the new Use it / Export / Sprite sheet / Layers tree / tips / frost, and item 43 still open.
- [x] The four stale wordings from the 12-05 help sweep fixed, each checked in the code: Avatar characters in Studio move (`CharacterPosers` defaults to `SolverPoser`); the small-file export is Quality Low or the Draft chip (`ExportProfilePlan`); the live pill is attached in `MainActivity` only; motion Sensitivity and Post-roll are in Settings › Motion Lab. TextLab's last row no longer says the room is planned.
- [ ] Still open: the whole-product pass, the inherited "~" rows, re-checking every 🔴 / 🟡 row.

**2026-12-10 HYG5-b desk pass (front door + files lane):**
- [x] Every "~" row in STATE checked against today's code and tests (a read-only subagent listed code, reachability and evidence per row; I spot-checked the tests and the three corrections). 19 rows upgraded, 3 corrected (Word Sync; the Vosk pair stale since 0.3.75), 26 keep the "~" with a dated note on what proof is missing.
- Found: `WordScrubView` is dead code (nothing references it); the "auto-hiding recorder controls" are really only the webcam bubble's controls (FloatingControlsService has no auto-hide).
- [ ] Left: the 26 remaining "~" rows want a device look or a test each; the whole-product pass (HYG5-a) is still open.

**2026-12-11 HYG5-b tests (front door + files lane, branch `claude/happy-pike-hyg5b`):**
- [x] Fonts kept in the project: `run-fontconsolidate.sh` 13/0 (title font + a word's own font copied, same-named fonts kept apart, survive the originals); break-tested.
- [x] Zip export / import: `run-bundle.sh` 18/0 (refused until consolidated, contents, import as a new project with the same bytes, path escape refused); break-tested. `AssetResolver.isInsideProject` now compares File paths (identical on a phone) so the host test runs on Windows.
- [x] Relink: `run-siblingrelink.sh` 9/0. **Bug found and fixed:** the "hash" step matched the picked file against itself, so one relink pointed every other missing clip with no name match at the pick. Name matching moved to `project/SiblingRelink`; the STATE row no longer claims a content hash (clips store none).
- [x] Loudness: `run-loudness.sh` 9/0 runs the app's own ffmpeg command lines on desktop ffmpeg (stubs-ffmpeg). **Two bugs fixed:** Clean Audio exports measured the raw sound but applied gain after the Clean chain (-25.9 for -14, now -14.7); silence measured -70 instead of null. Break-tested without `-f mp4`.
- [x] Headless apply over adb: emulator `apply_edits_adb.sh` 9/0 on phone33 (run 48801528057): seeded TEST project, two ops applied and read back, a bad script and a missing project change nothing.
- Rows left "~" need a device or owner look: the recorder/capture rows, clock widget, QR, luma key, waveforms device proof, the Vosk/whisper speech rows, dope sheet, avatar rigs/bake/point-at-video/puppet, the AI chat rows (need a model), asset browser (needs the system folder picker).

**2026-12-10 HYG5-a code pass (front door + files lane):**
- [x] Every 🟡 / 🔴 STATE row last dated before 10-27 or undated (84 of 458) checked against the code by four read-only auditors (by section); I spot-checked each correction. 62 hold; 6 corrected in STATE (Smart Detection name and entry, rotation keeps full turns, AnimationBoardOps.combine, Recipe triggers, no privacy link on purpose, 79 music knobs); none describe removed code. STATE header records the pass.
- [ ] 16 rows can't be settled from code (phone-only claims or wiring not traced): Drawer toggles and drawer edits are one undo step each 🟡 10-16; Puppet pins on a ROTATED picture; Parts shelf: save a layer as a part, reuse it in a; Place Spin: a layer keeps turning, speeds up smoot; Watercolor editable lines with frozen wash coordin; Duplicate an animation frame without losing editab; Smudge only the touched piece of a line; Oil stroke ends, colour loading and dirty brush; Overlapping clips show both outlines; finger taps; Same drawing reused in two clips stays one drawing; Named hover labels on the runner/Combine controls;; Joybot's requests outlive the chat; In line or On; Joybot honesty: "done" is checked per item; Records: dead "coming soon" rows removed; Cloud job 20 runs landed by job 99 (sixth pass); Cloud job 20 runs landed by job 99 (seventh pass).
- Rows dated since 10-27 (374) were taken as checked when written; the "Done when" item about features built since 10-01 having rows is not re-swept here.
- [x] 12-10 later: sweep for features built since 10-01 with no STATE row (a read-only agent over the joy-creator log; about 140 user-visible features grouped, each grepped in STATE; I confirmed the five gaps in code): rows added for a dead export's Retry (STU-1n), pen side button tricks (W1-P030/31), Quick sketch from the lock screen (W1-P032), Select's brush swap (D25), and Joybot's chat kept with each project (P070). All 🟡, written from the code.

**2026-12-11 HYG5-a probes (front door + files lane, branch `claude/happy-pike-hyg5a-probes`):**
- [x] Drawer toggles: emulator test `motion/emu/StudioDrawerToggleUndoTest` (real editor, TEST project; the sound drawer's Mute and Lock tapped: one undo step each, Undo/Redo flip them). Pass on 81ae0360b; fail-first on the fault branch `claude/happy-pike-hyg5a-fault` (undo record removed: "Mute: one undo step per tap expected 1 but was 0"). STATE row closed; the drawer EDITS (Mask/Chroma/Blend, slider drag) split into their own row, still owed.
- [ ] Puppet pins on a rotated picture: debug probe `PuppetFingerProbe` gains `seed -e rot` and `mark` (unit points through the pin surface's own px/py vs the picture view's real transform); Note 9 queue 358 at 35 and 200 degrees, plus a fault APK (`claude/happy-pike-hyg5a-fault-puppet`, rotation ignored) that must fail first.
- [x] Job-99 batches split per feature in STATE (sixth pass: 9 rows; seventh pass: 2 rows, the strings ratchet closed by its lint). Scripted: queues 356 (luma), 357 (Mic chip, dead rows), 359 (trash Undo, Settings, About, Recently Deleted). The rest stay owed with their reason.

**2026-12-22 (front door + files):**
- [x] Library: Undo after a project goes to Trash (was missing for projects; fixed, `edges_undo` 4/4 on 51188086594).
- [x] "~" rows seen on the cloud emulator (`hyg5b_rows`): QR scanner from a picture, clock widget (stood still; fixed), slide prompt and paste-back, dope sheet opens. 16 "~" rows are left.

**2026-12-23 (front door + files):**
- [x] Seven more "~" rows settled: waveforms, puppet dangle (`hyg5b_looks` 51257216022), proposal cards, vision, b-roll, background AI jobs (`hyg5b_ai` 51264362632, 13 of 13), Vosk small (Note 9, 12-22). The auto-hide row now says what is true (the webcam bubble's controls only).
- Faults fixed on the way, each with a check that fails without the fix: a new order with a part left out was refused (`ClipOrderOps`), "move this clip later" landed one place short, Dangle was not baked after a drag and an old swing could mix into a take.
- [x] The gap closed the same day: a clip made longer swings on through the added time (`lfb_dangle` 51294469168). Swing keys of your own are left as they are.
- [x] The two larger speech models, Balanced and Best wording: Note 9, queue 1362, both 7 of 7 words.
- [ ] Left: generated slides (queue 1311), avatar rigs and the puppet tape (owner's feel), the bake row, point-at-video (needs a real face), the bubble's fade.

**2026-12-24 (front door + files): the row is closed.**
- [x] Webcam bubble's buttons fade, the Screenshot shortcut saves one picture: `hyg5b_rest` 6/6 (51561717611).
- [x] Generated slides: `OutsideWorldTest` 16/16 on 93928f9b9, `run-slideoffline.sh` 128/128. Bake and puppet tape: `run-bakepop.sh`, `run-puppet.sh`, Note 9 queue 1018.
- Two rows keep "~", for the owner only: Avatar rigs (needs the owner's own try) and Point-at-video (needs a real face).

**2026-12-24 (menus lane): rows walked on the cloud emulator** (`app/src/androidTest/java/com/fadcam/looks/*StateRows*`, all pass, pictures read):
- [x] Name an item in its drawer; Sprite Lab zoom, key picker, cell names; Avatar "What is this?" and "Pin it again": STATE rows now green.
- [x] Partly: title bend and chapters (of the sixth-pass Studio row), Avatars shelf, Joybot picture card In line / On top.
- [x] Fault fixed: Sprite Lab's zoom buttons were cut off below the preview on an upright phone.
- [ ] Open: animation-clip edge drag (finger), hover labels on a phone, Joybot "Show me what it added", per-item "done" on a device (needs a model), library tiles and B-roll index, SVG export and pack manager re-run, paint bucket under a mask.
