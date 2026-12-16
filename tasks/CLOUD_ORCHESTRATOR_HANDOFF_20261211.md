# Cloud orchestrator handoff (2026-12-11 evening)

The local orchestrator and its 16 worker lanes ran out of weekly usage and wound down. This page is for a
**cloud** orchestrator (a Claude Code cloud session on this repo) that picks up what can move without the
three phones plugged into the owner's PC. Read this page, then `tasks/AGENT_START.md`, then `tasks/POINTS.md`.

## The situation in five lines

- **Countdown:** `tasks/POINTS.md` says **486 open points** at `3708d13ad` (86 of them need the owner). Today
  went 640 -> 486. Zero = ship. Close a row only with proof; recount with the script, never by hand.
- **Everything finished today is landed on `joy-creator`.** Unlanded work is listed below by branch; some of
  it must never land.
- **You cannot reach the phones.** The phone queue (`C:\Temp\phone-queue`, three runners driving a Note 9,
  a Galaxy Tab S8 and a Fold over adb) exists only on the owner's PC. It keeps running overnight without
  usage. You can commit entry scripts, but results stay on that PC until a local session reads them.
- **You can use GitHub's cloud emulators** (`emulator.yml`, `avatar-emulator.yml`, `stu7-motion-emulator.yml`),
  the JVM test suites (`build.yml`), and cloud jobs (`claude-job.yml`).
- **The owner is a non-technical artist** (JoyRaptor). Report in plain words. Make engineering calls yourself;
  ask him only design picks and hands-on steps.

## Rules that bit us today (do not repeat)

1. **Publish only with** `git pull --rebase origin joy-creator && git push origin HEAD:joy-creator`.
   **Never `--force` or `--force-with-lease` on joy-creator.** A lease on a moving ref dropped another lane's
   commit today (restored as `c21f21c56`). The branch has no server-side force-push protection yet (owner's call).
2. **Never land before tests are green; fail-first where you can** (the test must fail on the old code).
3. **Never put the owner's real name, email, phone serials or any API key in a tracked file.** Hooks block them.
4. **Preview and export must agree** (Studio). Prove both when you touch one.
5. **Changes to `.github/workflows/**` or `tools/cloud/**` need a green branch dispatch before landing.**
6. Never tap system prompts (the "open with" chooser, screen-capture consent, account dialogs) in any test.
7. Fold taps must go to display 0: `phone.ps1` now sends `input -d 0` (`9c24cbb22`). Raw `adb shell input tap`
   on the Fold never reaches the app. About 20 Fold "failures" before 17:30 today were this, not app bugs.

## How CI works (from the build lane)

- `.github/workflows/build.yml`: `workflow_dispatch` with `ref`, `variant` (`defaultDebug` | `tests` |
  `*Release`) and `suites`. Builds the APK/AAB or runs the JVM suites (jb-core, jb-androidkit, jb-android,
  studio, joybot ...).
- `emulator.yml`: dispatch with a script name from `tools/cloud/emulator/scripts`, profile
  `phone` | `tablet` | `phone33` | `tablet33`, and `apk_run`.
- `avatar-emulator.yml` and `stu7-motion-emulator.yml`: run on push to joy-creator; dispatch by hand for a branch.
- `claude-job.yml`: write a brief `tasks/cloud-jobs/NN-name.md` (see `tasks/cloud-jobs/README.md`), push it, then
  run `gh workflow run claude-job.yml -f job=NN-name`. It runs on API credits and pushes branch
  `cloud-job/<job>-<run>` for review; nothing lands on joy-creator by itself, so you review and land it.
- Trigger with the GitHub API (`POST /repos/JoyRaptor/JoyCreator/actions/workflows/<file>/dispatches`) or
  `tools/cloud-build.ps1`. All Gradle goes through `tools/cloud/gradlew-retry.sh` (retries; a Maven 429 waits longer).
- Known red: the JVM harness suites `avatar-look` and `avatar-frost` do not compile: `RoomLook.java:51`
  (`app/src/main/java/cc/joycreator/avatar/ui/RoomLook.java`) uses `com.fadcam.ui.faditor.SheetKit`, which
  `tools/jvm-harness/run-studio-all.sh` does not build. **Fix this first** (row C1 below).
- Known red: `joybot-language` has 60 failures: JoyBrush help topics `joybrush_quick_sketch`,
  `joybrush_screen_on`, `joybrush_select_swap` are untranslated in fr/id/it/ps/ru and others.

## Work a cloud worker can do now (no phones)

Ordered by value. Each row: what, where, how to prove it.

**Unblockers**
- **C1. JVM harness compile** (above). Add SheetKit to the harness build or use a constant in RoomLook. Proof:
  `run-studio-all.sh` green including avatar-look/avatar-frost.
- **C2. Joybot rooms break the screen read.** On the phones, `uiautomator dump` returns empty whenever Joybot's
  animated surface is on screen, so a dozen Joybot device checks proved nothing today. Find a fix that keeps
  Joybot animating for users (owner rule: Joybot always animates), for example a debug-only flag that pauses
  the surface during a dump, or reading the chat text through the app's debug probe. Reproduce on an emulator
  first. Files: Joybot room chat (`app/.../joybot`), `C:\Temp\phone-queue\lib\mine-lib.ps1` `Get-Nodes` (PC only).
  **12-16 DUMP-1:** the room that failed was the lobby, and it was not Joybot (BOT2-e had quietened him): the lobby hero's drift reported an accessibility change every 100 ms. Fixed (`QuietMotion`), Note 9 queue 1113 against control 1112. Joybot's chat in the editor reads on both builds. The Studio editor's separate, occasional "null root node" is POINTS DUMP-1a (not reproduced on demand; cure: a window coming and going).
- **C3. Edge-to-edge emulator.** Add an API 35+ image option to `avatar-emulator.yml` (and `emulator.yml`),
  so status-bar bugs show in the cloud (the Avatar cutter's one was only caught on the Fold).
- **C4. Watch for emulator flakes in Studio's order suite.** `MotionOrderParityTest` once failed 15 of 17
  ("preview vs export 99.86%") at `857f26631`. A four-commit bisect all passed and a later run didn't repeat it,
  so it was a one-off on the emulator, not a code fault. If it recurs, capture the screenshots before blaming a commit.

**Bugs with a clear trail**
- **AVA-x (1).** Studio's character Perform: Play never rolls, Take back leaves the pass, one pass adds 3 undo
  steps instead of 1. Add per-tap undo count and `undoManager.getHistoryVersion()` logging to
  `AvatarX6PopupTest`; read `avatar/studio/PerformPopup.java` (~254-315: toggleRecord/endPass/takeBack) and
  `FaditorEditorActivity` openCharacterPerform/recordCharacterPass/takeBackPass (~49123-49210).
- **AVA-d2 (1).** On a tablet the body card doesn't offer "Give the body its own angles". Run
  `AvatarBodyAngleClipTest` at tablet size; suspects `ui/CardColumns` and `ui/CardFolds` (`Emu.openFoldAround`).
- **AvatarSceneVoiceTest** fails on the Note 9 at "Meadow" (e1ad4c6cb). Rerun on the emulator at the tip.
- **Library on wide screens.** `library-new` / `open_overlay=library` leaves the lobby in front on a tablet, so
  Trash Undo (359-r3p) could not reach the item menu. Fail-first on `tablet33`:
  `app/src/debug/java/com/fadcam/ui/RoomDoorActivity.java`, `LibraryFragment.finishDoor`.
- **STU-7o (1).** A ping-pong backward leg gets no footage blur. `MotionBlindClipTest` "ping-pong" case
  (`app/src/androidTest/java/com/fadcam/ui/faditor/motion/emu/MotionBlindClipTest.java`) shows studio vs sharp
  0.00%. Fail-first by asserting > 0.3%; arm64 emulator.
- **STU-5q (2).** Playing through a picture-to-picture blend draws no transition (the paused case is fixed,
  `e4509edd1`). The legacy picture timer in `FaditorEditorActivity` (the `clip.isImageClip() && imagePlaybackActive`
  branch, ~line 13883) never calls `renderTransitionPreview`. Fail-first emulator test modelled on
  `MotionOrderParityTest.aPausedBlendOutOfAPictureDrawsTheExportsTransition` (helpers `pictures()`,
  `pausedPictureBox`), capturing while playing.
- **STU-5l residual.** Paused Defocus out of a picture is 4.65% off the export (limit 6%). Look at the GL branch
  of `renderTransitionPreview` (`glTransitionFrameDims` vs the image_preview box); tighten the limit to 3% when fixed.
- **Flaky test:** `MotionOrderParityTest.aStillLoopDrawsTrueOrderInItsRepeat` (8.4% off, fails now and then).
- **Black app icon has no label** in the icon picker: `AppearanceSettingsFragment`, `APP_ICON_BLACK` OptionItem
  label "".
- **"This drawing didn't open"** showed once right after a force-stop on the Note 9; the drawing was fine later.
  Try to reproduce on an emulator (force-stop, reopen at once).

**FadCam folder rename (FR2-d) - careful, this touches the owner's real recordings**
- Step 1 landed (`5af041acc`): new takes go to `files/Joy Creator`, every reader also lists the old
  `files/FadCam`, nothing is moved. Emulator 3/3 PASS, fail-first done. Its phone check
  `1063-roomsweep-fr2d-two-folders-any` is queued on the PC.
- **Step 3, the in-place move, must wait for that phone pass**, and must never lose a take on the owner's
  Note 20. Plan in the FR2-d row of `tasks/POINTS.md`. Code: `utils/RecordingStoragePaths.java`,
  `joyfolder/studio/FadCamFolderMove.java` + studiokit `LegacyFolderMove` (reuse its log and plan-first start).
  Prove on an emulator built on `tools/cloud/emulator/scripts/capture_two_folders.sh`: seed a take and a project
  linking it, kill the move partway, show nothing is lost and the project still opens it.
- Leftovers: Forensics snapshots still write `files/FadCam/Forensics/Snapshots`
  (`forensics/service/DigitalForensicsEventRecorder.java:430`); check whether `RECORDING_DIRECTORY_FADREC`
  (`Constants.java:275`) needs the same read-both rule.

**JoyBrush engine (PC/JVM/emulator)**
- **L2 watercolour parity.** `wc-round-coarse` differs on 65 tiles with 13 parked and 61 evictions, so it is not
  residency. Compare what `mediaAtlasLedgerProbe`'s squeezed config changes besides slots (budget charging block
  vs band, water step schedule, tile visit order). Fail-first JVM test, then fix. Files: androidkit
  `gl/media/MediaAtlas.kt`, `MediaAtlasWater*`, `MediaAtlasLedgerPlan.kt`, the probe (grep `roomyAgain`).
  **Do not land** `claude/jb-l2-b2` (8722fbdad); it measured, it did not fix.
- **Flux dropped** when the park is full and a tile goes to the stores (169k warnings; the stores have no flux plane).
- **SEL-i small-atlas gap.** Shorten the wet stroke in `androidkit/gl/media/MediaClipProbe.kt` for small grids;
  run bench `mediaClipProbe --ez jb_wet_sheet false` on an emulator (pass = 0 px outside, 0 tiles differ after undo).
- **MED-c (2).** Knife/oil step cost, prototyped on the PC media lab render (OIL-KNIFE/MEDIA-SPEED card).

**JoyBrush Select tool**
- **SEL-e G15 (1).** With a finger resting, the pen's count scrub swapped lines instead of adding (tablet run 126).
  Check with a Robolectric test whether the bench's injected finger reaches `RestingFingers`: `JoyBrushActivity`
  root `dispatchTouchEvent` (~line 735), `select/RestingFingers.kt`, `SelectController.CountChoices.begin`,
  `bench/SelectGestures.restAndStroke`.
- **SEL-b (5).** Paint crossing editable lines. Realistic-paint data must move with the paint or be dropped; read the
  `writableMediaTiles` guard first. Files: `core/select/PaintFloat.kt`, `GlPaintEngine.beginPaintLift/writePaintMove`,
  `SelectTool.refusePixelMask`.
- Idea, no row yet: Bend for paint (the ring's Bend slot is grey on paint); reuse `core/select/LineBend.kt`.

**Tests and coverage**
- **KBD-r2.** 7 keyboard routes not reached: ids in the POINTS row; `tools/cloud/emulator/scripts/kbd_shell_*`,
  helper `tools/cloud/emulator/kbd_overlap.py`.
- **AVA-m.** One versioned rig through Studio import, save/reopen, preview and export, as an androidTest in
  `app/src/androidTest/java/cc/joycreator/avatar/emu/` (card `tasks/jobs/AVA-1A_avatar_round10_review.md`).
- **BOT4-a.** Emulator test: ask "is Capture running" through the chat door; expect "Not recording." at once
  (`CaptureRules.asksRecordingStatus`).
- **DLG-a follow-ups.** Sideways / Android 10 solid look of the dialog kit via `DialogBenchActivity`
  (scripts `dialog_kit_all_a..d`).
- **Audit** the other `clipUnderPlayhead()` callers in `FaditorEditorActivity` for overlap after `ce9f93791`.
- **System-bar insets sweep** of other `addContentView` overlays (after C3).
- **DR2-d last point:** run `dr2d_cover_width.sh` at Fold dimensions.
- **FR1-f:** remaining FadCam-derived screens (`tasks/jobs/FREE-1_fadcam_inventory.md`, `tools/check_dead_fadcam.py`).
- **HYG-3 rest:** 83 worktrees and ~1,000 local branches need lane rulings (`tasks/jobs/HYG-3_cleanup.md`).
  Inventory only; never delete unique work.

## Unlanded branches

| Branch | SHA | What | Status |
|---|---|---|---|
| `claude/stu4-looks` | a8d3622f1 | Studio debug `seed_kind` + scripts | Needs phone runs (blocked on the tap-guard shim) |
| `claude/stu3a-marks` | 67efcc6c9 | Studio debug `seed_ms` | Needs the marks run (blocked on the shim) |
| `claude/stu-undo-reopen-2` | 4d7961157 | Emulator script only | Optional |
| `claude/stu6a-jank2` | e8805b96b | glFinish round, no gain | Drop |
| `claude/jb-l2-b2` | 8722fbdad | L2 water meter | **Never land** |
| `claude/kbd-r-failfirst-20261211` | | Planted-fault build | **Never land** |
| `claude/w1-p055-old` | | Fail-first code | **Never land** |

## Phone results read at the end of 12-11 (the queue is empty now)

Closed by these: **W1-P051** (Fold fail-first clean; `claude/p051-inset` landed as `4bd6fda63`/`608a524a7`) and
**STU-5p** (run 48-r2 all PASS; STU-5a's last point is now the owner's snapping feel). POINTS **486**.

Not proven, needs a fixed script or a rerun:
- `351-jbpaint-note9-drge-v6` (DRG-e): no errno 35 (good), but both bench cases were "refused at pen-down",
  so nothing was drawn. Find why the bench's line is refused (editable lines on, `keptAsLine:false`) before rerunning.
- `47-stu4-looks-4a-tablet-r2` (STU-4a): "no Lanes tab / no Above pill" on the tablet in landscape. Look at
  `02_duplicated.txt` and `lanes_tabs_swiped.png`: script or real.
- `1063-roomsweep-fr2d-two-folders-any` (FR2-d step 1, Note 9): the Library search never opened (the dump shows the
  lobby), so "listed" is unproven either way; FR2-d step 3 stays blocked. The delete guard also refused to remove
  the seeded clip because its name has no TEST: `files/FadCam/FR2d-old-take.mp4` (39 KB) is left on the Note 9.
  Name seeded files with TEST next time; the leftover needs the owner or a TEST-named rerun to clear.
- `1063-wide-wing-walk-any`, `362-wide-wing-walk-tablet-r2`: label misses and "empty UI dump" (see C2). Pictures
  are in their results folders on the PC.
- `366-free1ui1-fold-lens-back`: PASS (housekeeping).

Ready but not queued (saved on the PC in `C:\Temp\phone-queue\handoff-scripts`): `356-seli-selectpaint.ps1`
(also runnable on a cloud emulator), `stu3a_marks_fold.ps1`, `stu4looks_note9.ps1` (both wait for the shim).

Owed on any phone: rerun the portable `stu5lm-look` entry on a build with `e4509edd1`; the paused preview at
00:02 should show the wipe and the blur.

To be redone with fixed scripts: `28-l12-exp-refused-export-any` and `29-l12-plain-words-any` (regex for the
"Whole drawing" label: read `ui-05_whole.xml`), `354-bot4a-capture-status-look` (the question was typed, never
sent), and every Joybot check that hit "empty UI dump" (after C2).

## Waiting on the owner (do not decide these)

- **Turn on "block force pushes"** for `joy-creator` on GitHub (only that rule; nothing that requires PRs or checks).
- **QSHIM-a:** deploy the fixed adb tap-guard shim (`53f2bac2a`) into the phone queue. Several Studio checks wait on it.
- **Rate the motion-blur blind packet** (STU-7c, on his PC, his own footage).
- **Looks on a phone:** W1-P055 puppet motion blur (on by default), SEL-i painting inside a selection, Select's
  Dim the rest and Bend on the ring (long-press a box corner, Bend, drag a dot), the paused Studio picture blend, DLG-e
  dialogs and DLG-f toast with Joybot on the Note 9, BOT2-g how-to buttons, BOT5-d Joybot moving, the system file
  picker once, a copied classic character arriving with parts side by side (design: assemble later).
- **Hands only:** DOC-1g Screen-mode card and REM-overlay recording (screen-capture consent), BOT2-f hover with
  a mouse or S Pen, BOT3-d connect a free AI model, AUD-RAIN listening test.
- **Picks:** AUD-1 audio drawer, STU-5d, VL-a looks sign-off, VL-h (sprite pictures in the folder?), FR1-h,
  UI1-d, Stained 3.67 parity diff acceptable?, the snapping feel.
- **Hardware:** USB cables for the Fold and tablet (wireless drops); a Note 20 install of today's build.

## Where the details live

- Per-lane reports: each lane's job card and its BOARD row; resume notes named on BOARD
  (`front-door-files-RESUME.md`, `vislab-spritelab-resume-20261210.md`, `stu7-lane-resume-20261209.md`).
- `tasks/STATE.md` for what is proven, `tasks/ROADMAP.md` for the jobs, `tasks/joybrush/ROADMAP.md` for JoyBrush.
