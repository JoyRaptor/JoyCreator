# Cloud-job verify, 2026-12-08/09: the 17 rows of the 12-03 table

The 17 cloud-job features were already on `joy-creator` since 12-04 (squash `c4dc3ae23`, merge log
[20-integration-20261203](20-integration-20261203.md)). This pass read every one again as it stands
today, fixed what was wrong, ran the cloud tests, and checked them on the Note 9 or the cloud emulator.
Branch `claude/cloud-verify-20261208`.

## Faults found and fixed

| Feature | What was wrong | Fix | Test |
|---|---|---|---|
| JoyBrush: symmetry line is one Undo step (JBX-04) | Two undo histories recorded each drag (the activity's from 12-03 and a canvas copy from the squash), and the copy logged a fake drawing step: Undo flipped the line back and forth before it reached the stroke | Canvas copy and `core/guide/GuideHistory` removed; the activity history (which also covers sliders and toggles) stays | jb-android `GuideHistoryTest`; Note 9 below |
| Joybot: a model for each kind of step (BOT-4) | The agent never made a Planning step, so the "Planning" pick was never used and the first step ran on the Quick model | `StepRouter.stepOf` decides each round's kind; the agent asks it | `StepRouterTest` failed first (2 of 6 new checks, [20-bot4-plan-fail-first.txt](20-bot4-plan-fail-first.txt)), then 35/35 |
| Joybot: stops when the project changed (BOT-3) | The check only started after the first step, so a move made while Joybot was thinking was never caught, and an edit the model had already been shown was refused | `context()` records what it shows the model | compiled, joybot bench 71/71; no host test of the agent loop (a live-AI timing check is still owed) |
| Studio: trim selected at the playhead (STU-F4) | (a) an object already shorter than 0.1 s could be stretched past its own edges; (b) Note 9: five selected, three cut: text titles were silently skipped | (a) a cut never moves an edge outward; (b) text titles are trimmed like pictures (the timeline edge drag uses the same call) | `BatchTrimTest` failed first (2 new checks, [20-batchtrim-short-fail-first.txt](20-batchtrim-short-fail-first.txt)), then 16/16 |
| Live pill (SHELL-20) | A running pill swallowed taps under it (a hover label makes a view take touches); a screen recording never showed (FadRec sends locally only); the docs said "every room" but it is the main shell's screens only | Hover label only on the finished pill; also listen locally; docs corrected | compiled; Note 9 below |
| Library: sprite clip loops on its card | The still image could finish loading after the loop and cover it | The still's load is cancelled when the loop swaps in | compiled |
| Icon pickers | The blank disguise icon had an empty label and looked broken (Note 9) | Labelled "Blank" | Note 9 below |
| Docs | Comments named a "Low bandwidth" chip that does not exist (it is Draft / Quality: Low); PARITY.md had stale duplicate rows 35 and 36 | Corrected | n/a |

Minor findings left as they are (no user harm, noted for later): PSD export renders every layer at full size at
once, so a huge many-layer drawing says "too little memory" where ORA succeeds; `KeyPickMap.sourcePoint` is an unused
copy of `SpritePick.artPoint`; turn pads skip the first turn set by position; the Show-off loop is not recorded when
recording over an existing take; Joybot step picks are not tied to the AI service.

## Proof

- Cloud tests on the branch: all suites pass (jb-core 3131, jb-androidkit 1491, jb-android 755, Studio harness 181,
  every Joybot suite incl. bench 71/71).
- Cloud emulator run 48231881567 (`cloudjobs_layout`, phone + tablet profiles): bars keep their insets sideways and
  upright again (job 19); the puppet drawer opens short in a side column in landscape; on the tablet profile the object
  drawer sits in the column beside the picture.
- Note 9, 12-09 (agent, build `6ecf4d165`): app icon picker shows only Legacy, Minimal, Camera, Notes, Calculator,
  Clock, Weather and the blank one; Draft export of a 1:14 project came out **H.264 Baseline** 720x1280 (ffprobe); the
  live pill read "Exporting" on Home while the export ran and cleared when it finished; trim selected at the playhead
  cut both pictures and the sprite and one Undo put all of them back.

## Note 9 pass 2 (build `45272e864`)

| Job | Result |
|---|---|
| CJ-1 trim selected (47244480322) | pass: playhead 1.923 s, marquee over IMG, IMG, FONT TEST, Starguy, hello 2; "Trim selected at playhead > Cut the end" cut all 5; one Undo restored all 5 (undo count 50 back to 49) |
| CJ-2 Baseline (47245324580) | pass (pass 1): Draft export, ffprobe profile=Baseline 720x1280 |
| CJ-10 icons (47245909617) | pass (pass 1); blank icon label "Blank" added in 5d53f1384 |
| CJ-11/12/13 bars, drawer, puppet | pass on the cloud emulator, run 48231881567 |

Landed and subtracted: CJ-1, CJ-2, CJ-10, CJ-11, CJ-12, CJ-13 (-6 in POINTS). Still owed on the Note 9: CJ-3/4/5
(Avatar), CJ-6/7 (SpriteLab, Library), CJ-8/9 (Joybot; CJ-8 needs a connected AI), symmetry undo, brush import,
PSD export, live pill tap-through and screen-recording pill.

## Note 9 pass 3 (12-09, build 45272e864) and resume note

- CJ-3 stances: pass (Standing / All fours pictures; + > Sitting, then Sitting 2, each with a picture; two Undos restore).
- CJ-5 Show-off loop: pass (meter fill 500, 478, 0 px across frames; gesture dot moves; mouth opens). Switched back off.
- CJ-4 turn slider: not testable on Topps (no part has a round shape set to turn right round); needs such a character.
- CJ-7 clip loop: no picture-sequence sprite sheet exists on the Note 9; needs one made first.
- JBX-04 symmetry undo: inconclusive. Finger swipes drew nothing (pen only?) and one drag sent the line to the right edge;
  Undo looked greyed and did not move it back. Re-check with the S Pen before calling it passed or failed.
- Side findings (other lanes): Avatar lobby "Open" on the "Avatar" character says it is not a character; opening Topps
  from the lobby added "Topps 7" to the Library.
- Not started: CJ-6 eyedropper, CJ-8/9 Joybot, brush import, PSD export, live pill tap-through and screen-recording pill.
- Rows CJ-3 and CJ-5 are proven but not yet subtracted in POINTS (do it next: -2).

## Note 9 pass 4 (12-09 10:25-10:40, build 45272e864)

| Check | Result |
|---|---|
| JBX-04 symmetry undo (47167592379) | PASS. Line move alone: 534 > 650 px, Undo 534, Redo 650. In order: add layer (2/40), move line (654), add layer (3/40); Undo 1: 2 layers, line 654; Undo 2: line 534; Undo 3: 1 layer; Redo x3: 2 layers / line 654 / 3 layers. Finger and injected-stylus swipes draw nothing on this canvas (zero pressure), so layers stand in for strokes |
| CJ-9 models per step (47164196223) | PASS. Model chip > Find and star more models > Models for each step: Planning, Quick steps, Looking, each "Same as mine"; round routing is StepRouterTest (failed first, then 35/35) |
| Brush import (47241152686) | PASS. Brush drawer > Import... > Files (Just once) > image.png: "image" isn't a brush file JoyBrush can read. It takes Photoshop, Procreate, Krita and MyPaint brushes. |
| PSD export (47190667556) | PASS. Files > Export... > Export as Photoshop (PSD) > cvtest.psd: 15,769,869 bytes, 8BPS v1, RGB 8-bit 1080x2220, 4 layer records (3 layers + transparency). Test file deleted |
| CJ-8 BOT-3 | Owed: needs a live AI run with a change made under it |
| CJ-4, CJ-6, CJ-7, live pill tap-through, screen-recording pill | Owed. Screen recording starts with Android's own capture prompt, which agents may not tap: owner check |

Phone temperature 32.9 C at start and end.

## Test Fold pass 5 (12-09 10:20-10:45, build 45272e864)

Driven by adb on the test Fold (cover screen, 904x2316). Screens in [fold-20261209/](fold-20261209/).

| Job | Verdict | What was seen |
|---|---|---|
| CJ-4 Turn right round (47245440438) | PASS | Topps > Set up > Body > Round shape: ticked "It turns like a round thing" and "It can be turned right round". Perform then shows "Turn right round" (absent before). The slider moves only parts on the round shape: with Tail set to "Sticks out", front = tail in place, 101° left = tail behind the body, 164° right = tail out to the side. The value holds after letting go. All three edits undone (dot grey, slider gone again). The extra turn pads need a second turn set; Topps has one, so they stay host-tested (`run-avatar-turnpads.sh`). |
| CJ-7 Library clip loop (47179100287) | PASS | Six one-colour frames imported as an image sequence (Studio > Add > Sprite > Load sprite sheet > Image sequence from files). The "frame" SHEET card cycled yellow/teal/blue/orange/red over eight samples, kept looping after scrolling 4 screens away and back, and the Bench animation sheet card stayed dark (no borrowed frames). Import undone, test files deleted. |
| CJ-6 SpriteLab eyedropper (47178348122) | still owed | Needs a grid sheet with distinct cells. The sequence sheet opened in SpriteLab as frame 0 sliced into a 3x2 grid, so it cannot test it. |

Side findings (for their lanes, not fixed here):
- SpriteLab shows a sequence (separate pictures) sheet as frame 0 cut into grid cells, not as its frames; its top toolbar also overlaps the status bar on the Fold cover screen.
- Home header on the Fold cover screen: the storage label ("6 GB free" / "of video left") is drawn over the Joy Creator logo.
- Opening Topps adds a 3 MB "Topps" Avatar item to the Library even when every edit is undone (seen on the Note 9 too).

## Test Fold pass 6 (12-09 10:49-10:56, build 45272e864)

- **CJ-6 SpriteLab key eyedropper after a swap: PASS.** Pushed a 400 × 400 test picture (red, green, blue, yellow quarters) to Download/TESTgrid, opened it from Image project > Add > Sprite > New sprite sheet. SpriteLab sliced it 3 × 3, so cell 0 is pure red and cell 2 pure green. Swap mode, dragged cell 0 onto cell 2: saved cellOrder became [2,1,0,…] and slot 0 showed green. Bg key, tapped slot 0: the project stored bgKeyColor FF28C83C (the green, 40/200/60) at tolerance 0.08, not the red at that place in the source sheet. Screenshot: [cj6-key-after-swap.png](fold-20261209/cj6-key-after-swap.png).
- Cleanup: cleared the key, reset the order, undid the added sheet in Image, deleted Download/TESTgrid; the project holds no key afterwards.
- Side note: the grid view does not show the knock-out while keyed (cells stay full colour); only the stored value proved the pick. Not part of this job.
