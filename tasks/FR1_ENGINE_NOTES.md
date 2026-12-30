# FR1-engine: the recording engine, part by part (branch `surface/fr1-engine-2`)

## Read this first: which branch lands

**`surface/fr1-engine-2` is the branch to land. `surface/fr1-engine` and `surface/fr1-engine-red` are never to land.** They stay as
they are, untouched.

Why: the old branch was begun from `claude/free1-engine`, which carries twelve commits of a Studio rewrite (`6ca3afed38` to
`6c776a17ea`, 45 files under `com/fadcam/ui/faditor`) that are not on joy-creator and that nobody proved in this work. The new
branch was made on 29 December from joy-creator `17a6b5c700` and holds only the recorder commits, brought over one by one
(cherry-pick) in the order below: the earlier session's nine recorder commits, then P1, P2, the camera service's split, our own
camera work, the Detect hook. The fix `477993963b` now stands right after the commit it mends, so P1 compiles from end to end.

Checked two ways on `f6ee60c140` (before this note):
- `git diff origin/joy-creator...surface/fr1-engine-2 --stat`: 114 files, none under `com/fadcam/ui/faditor`, its tests or `studiokit`.
- Of those 114 files, 113 are byte for byte what the old branch has. The one that differs is `tools/jvm-harness/run-studio-all.sh`:
  the same lines, the `record-film` line two lines further down (it is added after joy-creator's newer lines now).

Conflicts while bringing over: `tools/jvm-harness/run-studio-all.sh` at the first P1 commit (all lines kept), and
`RecordingService.java` at the split (the thin shell taken; the body file taken with joy-creator's four lines of `2ac73b6d6e` in
it; the moved body differs from joy-creator's service by exactly the lines it differed by on the old branch: 42 added, 26 removed).

**Every commit number further down in this file is the OLD branch's.** This table turns them into the new ones. Emulator runs done
on the old branch do not count for the new one; "green on the emulator, run N" below is only written for runs on the new branch.

| old | new | what |
|---|---|---|
| `49fece1860` | `eb4835f188` | The film file a take is written into is ours: a take that is only let go of keeps its last two ... |
| `8a37533ec6` | `85ba2b8817` | A take is drawn by our own painter: the same film pixel by pixel, a photo no longer puts a pict... |
| `53fa32210b` | `c3fb16c2b2` | The cameras' recorder is ours: picture, sound and file each on their own thread, so slow pictur... |
| `5ecf57d3f1` | `9e6a55f9a4` | Test: a phone that draws four pictures a second still films every word |
| `3520247b7a` | `83210e9b3e` | The screen's recorder is ours too: the same parts as the cameras', a take that cannot be painte... |
| `5c6c1916f1` | `939553a6d0` | Which two cameras film together is ours: a pair the phone says works is taken before one it doe... |
| `28ea3aba72` | `e01ac5a0f7` | Filming with two cameras is ours: one camera gone and the other films on, focus goes where it w... |
| `79228d7947` | `4a50066e70` | The recorder's last loose ends compile; tests: the big camera goes and the other films on, stop... |
| `d70e8f851b` | `26fb70f48c` | The screen recorder's service is ours: Record pressed while the last film is being finished is ... |
| `29b9c77a08` | `f9f9f3827a` | Test: a take whose file will not begin or takes no more tells whoever films at once (fails toda... |
| `4b0b029cc1` | `7030bd063c` | A take whose file fails it says so at once, so it goes on in another file instead of twelve sec... |
| `b0a631774a` | `a90b1f2264` | Test: Stop pressed while a slow card opens the take's next file keeps what was filmed since the... |
| `93328ec82a` | `afbd7d1097` | The screen's recorder keeps its film until it has ended, so a next file still on its way is ask... |
| `1221278ac0` | `7260b5561b` | Test: on a phone that will not open its second camera beside the first, the small picture is ta... |
| `cc20aed605` | `d232acd66b` | Two cameras on a phone that runs one at a time: the first films and the second takes the small ... |
| `477993963b` | `b487d0ec22` | Fix: the by-turns camera did not compile (a field read in a field's own lambda) |
| `7ffb5f9653` | `a6156aafb0` | Test: two cameras whose file takes no more go on in another file, like one camera and the scree... |
| `fd20eeeb04` | `27be8c7f3b` | Two cameras whose file takes no more go on in another file; what was filmed before is whole [sk... |
| `78fc0e5f33` | `7d07992e34` | Test: when the film's sound maker stops in a take, the pictures go on and the person is told (n... |
| `0e71489fda` | `52aa1f859a` | When the film's sound maker stops in a take the person is told that the end is silent [skip ci] |
| `574e042630` | `f43b4f170c` | Test: the app killed in the middle of a take, with each recorder: the film is kept and plays, t... |
| `05e5048279` | `dabddaacf4` | After the app is killed in a take it no longer says it is filming, so the Library looks again a... |
| `0209c2d754` | `e11da1a596` | The screen shown on a page with nothing filmed is answered again, by the recorder before ours [... |
| `bb6df584de` | `73905da9d5` | Test: with the old recorder ticked, the camera, the screen and both cameras film with the old p... |
| `153e74b4d2` | `6910b7c94e` | The take tests find the old screen recorder's film too [skip ci] |
| `e486cb4cb3` | `203de7fbd2` | Notes for the recording engine's branch: parts, their commits, what must be taken together [ski... |
| `b6c61e7589` | `097ce17680` | The camera's service is a thin host; the recorder that was there before ours is its work, moved... |
| `d329f83dc8` | `ce0e315fef` | Two checks read the camera recorder's body in its new file [skip ci] |
| `92a3d8c62d` | `a159f3c986` | FR1-engine P3: our own camera work, not wired yet, and its test |
| `4dfbd5a155` | `fdb26224ac` | FR1-engine P3: the camera service wakes our own work where a test asks |
| `4473538029` | `e157ed250d` | FR1-engine P3: the one-camera take compiles; notes brought up to date |
| `66496aaf17` | `0759e6605c` | FR1-engine: the take tests as a workflow, as a patch for whoever may change workflows [skip ci] |
| `8429b6ecc8` | `569f79ea5c` | FR1-engine P3: our take lets go of the page's drawing when the app goes away |
| `d4d7b00f38` | `f603f79436` | FR1-engine P3: test of the picture before a take in our own camera work [skip ci] |
| `a3ffeb2dfa` | `786f920650` | FR1-engine P3: the picture before a take, in our own camera work [skip ci] |
| `e59f71afb8` | `9594774cb5` | FR1-engine P3: the other camera in the middle of our take, with its test [skip ci] |
| `112ae608a3` | `93257a4dc0` | FR1-engine: notes brought up to date [skip ci] |
| `eee4f9bf33` | `a182eddd2b` | FR1-engine: notes say how the old recorder differs from joy-creator's [skip ci] |
| `fc4d556c7f` | `648a3efc9c` | FR1-engine: notes, one sentence made exact [skip ci] |
| `95f0398a35` | `8d8fbaf18e` | Test: the camera recorder's old body is joined to our own watching (fails: not joined yet) [ski... |
| `11621cc1f5` | `f6ee60c140` | FR1-engine P3: the camera recorder's old body feeds our own watching where it is chosen [skip c... |
For whoever lands this. Kept up to date by the helper that does the work. "Proven" means run and seen; "compiled" means only that.

## The nine earlier commits under P1 ("P1 lands alone" means the nine + P1, end `e11da1a596`, name `surface/fr1-engine-2-p1`)

Written by an earlier session on 25 December; landed on joy-creator with the first part on 29 December (`9f7397758d`), behind
the tick, which is on for everybody who never touched it. All their emulator tests ran green on `8744361a9f`: run 52668884035
(`FilmFileTest`, `PainterTwinTest`, `LateEngineTest`, `QuickThumbTest`, `EmptyTakeTest`, `NoFilmTest`, `CameraWontOpenTest`,
`AskOnceTest`, `OverPictureTest`), run 52662812922 (`ScreenTakesTest`, `StillScreenTest`, `LongTakeTest`, `StallTest`,
`SlowCardTest`, `ResumeUnseenTest`), run 52660083687 (`FirstPictureTest`, `StopAtTheCutTest`, `TwoCamerasInTroubleTest`,
`OldRecorderDefaultTest`), run 52662811189 (`SilentMicTest`, `PhoneInTroubleTest`, `TakenAwayTest`, `FilmlessTakeTest`,
`SlowPicturesTest`). Where a row below still says "run owed", read those runs. Numbers are the new branch's.

| commit | what it is | what reaches it | what no test touches |
|---|---|---|---|
| `eb4835f188` | the film file (`FilmFile`, `PiecedFilm`, `FilmFormats`), the old/new tick `OldRecorder` and its row on the Settings page "Playing videos" | `FilmFileTest` (emulator, run owed); every take test writes through it | the Settings row itself (no test taps it); `WebcamEncoderPipeline`'s use of it |
| `85ba2b8817` | our painter (`TakePainter` and its parts) | `PainterTwinTest` (emulator, run owed): old and new painter pixel by pixel | the stamp's senses, found boxes and gadgets drawn in a real take; a real camera's picture |
| `c3fb16c2b2` | the cameras' recorder (`CameraTake`, `TakeFilm`, `TakeSound`, `PictureMaker`, `EncoderOut`) | harness `run-record-film.sh` 18/0 (`TakeFilm`); `LateEngineTest`, `QuickThumbTest`, `PhoneInTroubleTest`, `TakenAwayTest`, `LongTakeTest` (emulator, run owed); kill walk, camera | sound from a real microphone, Bluetooth and wired sound routes (`SoundRoute`), more than 60 pictures a second, heat |
| `9e6a55f9a4` | test only: slow pictures cost no word | `SlowPicturesTest` (run owed) | |
| `83210e9b3e` | the screen's recorder (`ScreenTake`, `ScreenFilm`, `ScreenShape`, `DrawingThread`) | `ScreenTakesTest`, `StillScreenTest`, `StopAtTheCutTest` (run owed); kill walk, screen | the phone's own sound in a screen take, a turned screen in the middle of a take, the camera bubble (`WebcamFilm`) |
| `939553a6d0` | which two cameras film together (`DualCameraCapability`, `DualCameraConfig`, `SecondCameraPlan`) | harness `run-dual-files.sh` 20/0 | every real phone's list of pairs: the emulator has none that run together |
| `e01ac5a0f7` | two cameras (`TwoCameraTake`, `TwoCameras`, `TakePlace`, `TwoNotice`; the old one moved to `OldTwoCameraTake`) | `TwoCamerasInTroubleTest` (run owed), harness dual-files; kill walk, two | two cameras really running at once (the emulator opens them by turns at best), tap focus, torch, zoom on the second camera |
| `4a50066e70` | loose ends so that it compiles, two tests | compile; `TwoCamerasInTroubleTest` | |
| `26fb70f48c` | the screen recorder's service (`ScreenSession`, `ScreenNotice`, `ScreenYes`; the old one moved to `OldScreenWork`) | `ScreenTakesTest`, `StallTest`, `LongTakeTest`, `SlowCardTest` (run owed) | the phone's "share your screen" question answered by a person, a take begun from the hover menu on a real phone, the Remote's stream of the screen |

All of it compiled (compile-before-landing on `e11da1a596`, exit 0). None of it has run on a real phone in this work.
## How the old and the new recorder are chosen

One tick: Settings, Playing videos, "The old recorder" (`com.fadcam.media.OldRecorder`, saved as `recorder_use_old`). It is read when a
recorder wakes, so a change never lands in the middle of a take. Somebody who never touched the tick gets the OLD recorder
(since `8744361a9f`, landed with the first part): nothing saved reads as old, the row shows ticked, a saved choice is kept.
The take tests choose ours by name in their rig (`RecorderChoice`), write which recorder filmed under the log tag `TakeTests`
and fail when the other one woke; `tools/jvm-harness/run-recorder-choice.sh` fails if a take test starts a take without
choosing. The UI tests of other helpers film as a person does, with the old recorder; `surface/ui-takes-with-ours` lets them
run once more with ours. Nothing on a real phone has filmed with ours.

The camera's service (`RecordingService`) is a thin shell since `b6c61e7589`. The work is done behind one seam,
`cc/joycreator/record/CameraWork`: by `com/fadcam/services/OldCameraWork` (the whole old body, moved unchanged; its film, file and
drawing parts are ours unless the tick is on), or by our own `cc/joycreator/record/CameraSession`. Ours is NOT finished and no
button leads to it: only a test turns it on (`CameraSession.choose`), and never with the tick on.

## Take these commits together

`1221278ac0` to `05e5048279` do **not compile** (a field read in its own lambda in `cc/joycreator/record/ByTurns.java`).
`477993963b` mends it. Anyone who picks commits must take that whole stretch with `477993963b`.
The same fault again in `92a3d8c62d` and `4dfbd5a155` (`OneCameraTake.java`): take them with the commit that follows them.

## Parts

| Part | Commits | Test | Before | After |
|---|---|---|---|---|
| A take whose file fails is told at once, also when the film listens late | `29b9c77a08` test, `4b0b029cc1` | `tools/jvm-harness/run-record-film.sh` | 8 passed, 10 failed | 18 passed |
| Stop while a slow card opens the next file keeps the film since the cut (screen) | `b0a631774a` test, `93328ec82a` | `StopAtTheCutTest` | red, run 52621780104 | green on the emulator, runs 52660083687 (first part) and 52680877421 (this branch) |
| Two cameras on a phone that opens one at a time: the small picture by turns | `1221278ac0` test, `cc20aed605`, `477993963b` | `TwoCamerasInTroubleTest#theSecondWillNotOpenBesideTheFirst` | red, run 52621780104 | green on the emulator, runs 52660083687 and 52680877421 |
| Two cameras whose file takes no more go on in another file | `7ffb5f9653` test, `fd20eeeb04` | `TwoCamerasInTroubleTest#theFileTakesNoMore` | red, run 52621780104 | green on the emulator, runs 52660083687 and 52680877421 |
| The film's sound maker stops in a take: the person is told | `78fc0e5f33` test, `0e71489fda` | `SilentMicTest#theSoundMakerStops` | red, run 52621780104 | green on the emulator, run 52662811189 (first part) |
| The app killed in a take: film kept, the app stops saying it films, told, next take | `574e042630` walk, `05e5048279` | `tools/cloud/emulator/scripts/take_killed.sh` | run 52627614600: says it films after the death, 6 of 6 | run 52669728854 (old recorder, the default): 62 PASS, 0 FAIL. Run 52701089269 (`e375f2ce2b`): 2 FAIL, "two kill", see below. With ours, and with our own camera work: `take_killed_ours`, run 52748227116: 90 PASS, 0 FAIL; the old one again: run 52751790682: 68 PASS, 0 FAIL |
| The screen shown on a page with nothing filmed (no button leads there) | `0209c2d754` | none | - | compiled only |
| The old recorder stays one tick away | `bb6df584de` test, `153e74b4d2` | `OldRecorderTakesTest` | 2 of 4 red, run 52621865143 | green on the emulator, 4 of 4, run 52680877680 |
| A picture that is there before the take says it films is drawn (camera and screen) | `8e16192800` test, `e770617375` | `FirstPictureTest` | run 52646077201: camera never in the file, screen 1.2 s late; by chance 3 of 8 takes | green: late or missing 0 of 16 ours, 0 of 16 old, runs 52660083687 and 52680877421 |
| A take that got not one picture leaves no file of sound alone | `87bf6898fd`, `1cb4424efe` | `FilmlessTakeTest`, `TwoCamerasInTroubleTest#noPicture` | 4 of 6 red, run 52649636001 | green, run 52662811189 |
| Nothing saved means the old recorder; a saved choice is kept | `b66eb81834` test, `8744361a9f` | `OldRecorderDefaultTest` | red, run 52657566121 | green, runs 52660083687 and 52680877680 |
| P3: the camera service split into shell and old body | `b6c61e7589`, `60d11d2ac4` merge, `d329f83dc8` | every camera take test, hover, `OverPictureTest#i_duringATake` | - | compiled only; small suites pass (capture-trigger 27/0, hover static 118/109/9, toast-on-top, recorders-watch-room) |
| P3: our own camera work, first part (take, files, rest, controls, camera away) | `92a3d8c62d` test, `4dfbd5a155`, `4473538029`, `8429b6ecc8` | `OurCameraWorkTest` (8 cases with the two below) | red by construction (nothing wakes ours) | green on the emulator, 8 of 8, run 52680877680 |
| P3: the picture before a take | `d4d7b00f38` test, `a3ffeb2dfa` | `OurCameraWorkTest#thePictureBeforeATake` | not run | green on the emulator, run 52680877680 |
| P3: the other camera in the middle of a take | `e59f71afb8` (test and code together) | `OurCameraWorkTest#theOtherCameraInTheSameTake` | not run | green on the emulator, run 52680877680 |

Merges of joy-creator into this branch and what conflicted: `f019ed3fd2` (`tools/jvm-harness/run-studio-all.sh`, both lines kept);
`60d11d2ac4` (`RecordingService.java`: the shell kept, and joy-creator's `2ac73b6d6e` carried into `OldCameraWork.java`).

"Before" for the emulator tests is run on the scratch branch `surface/fr1-engine-red`: the app as it was at `0a896a79a2` with only the
tests (and their test hooks) put in. That branch is not for landing.

## The kill walk's two reds of 30 December (run 52701089269)

Not the split, and not ours: `take_killed` films with whatever a person gets who never touched the tick, so since `8744361a9f`
it films with the OLD recorder. In that round the emulator's made-up camera gave no picture for ten seconds
("EmulatedCamera_FakeCamera3: Sensor sync timed out after 10000 ms"), Android took the camera away (error 4), and the old
two-camera take ended itself, said so, and kept its film whole (38.6 s) three seconds before the kill. Nothing was cut short, so
nothing was told. The camera service that was split takes no part in a two-camera take.

What the walk does now: every round names the recorder it means, asks the app which one woke and fails when it was another;
`take_killed_ours` walks with ours, and with our own camera work (`CameraSession`) as a round of its own; a round whose take was
ended by that camera's ten seconds is begun again, once, and says so (its log is kept as `log_*_stalled.txt`).

## How "the old recorder" differs from the one joy-creator had before this work

"Old" behind the tick is the recorder that was there before, with parts of it moved out into pieces both recorders share; it is
not byte for byte what joy-creator ran at `0a896a79a2`. Measured with `git diff --stat` against that commit:

- The six old film parts (`GLRecordingPipeline`, `ScreenRecordingPipeline`, `GLWatermarkRenderer`, `FragmentedMp4MuxerWrapper`,
  `WebcamEncoderPipeline` and their file writer): 220 lines added, 687 removed. Most of what went is `GLRecordingPipeline`
  (about 450 lines) and `ScreenRecordingPipeline` (278 lines changed): code that moved into the shared pieces both recorders
  use (`EncoderOut`, `TakeSound`, `FilmWatch`, `RecordingRoomWatch`, `TakePlace`, `EmptyTake`).
- `OldTwoCameraTake` against the old two-camera service: 47 lines added, 105 removed. `OldScreenWork` against the old screen
  service: 60 added, 66 removed.
- The camera service's old body (`OldCameraWork`) is the old `RecordingService` moved whole; the only change inside it is
  joy-creator's own `2ac73b6d6e`.

So the tick gives the old drawing, encoding and file writing, on top of the shared pieces that watch a take. What it proves on
an emulator is `OldRecorderTakesTest` (each of the three recorders films a whole take with the old parts; the next take with
the tick off is ours again). It does not prove that the old parts behave as they did on a real phone before this work.
## Known holes

- Our own camera work cannot do yet, and the old body still does: takes that Detect begins (and the `TakeWatch` hook of
  `tasks/specs/DETECT_MOTION_HOOK.md`), a take sent to the Remote while it is filmed, moving the picture sideways when zoomed,
  the lamp without a take, more than 60 pictures a second, the fuller stamp (speed, compass, noise, weather) asked for in a take.
- `OverPictureTest#i_duringATake` runs with the old body only: nothing lets that test choose ours yet.
- After the app is killed in a take, ours answers Android with "do not wake me again" (START_NOT_STICKY): the old body was woken
  again only to sit idle. What was filmed is in its file either way, and the next start of the app says so (`AfterKill`, `EmptyTake`).
- Nothing here has filmed on a real phone. Owed there: real camera and microphone takes, the app killed in a take, a phone call,
  heat, two cameras on a phone that really opens one at a time, a folder on a card.
- Two cameras by turns with the OLD recorder is reached in the tests only through a test hook (`TwoCameras.secondRefusesForTest`).
- Old code the owner can decide to drop: the screen's "shown with nothing filmed" mode (`OldScreenWork.handleStartPreviewOnly`,
  `MediaProjectionHelper.startScreenPreview`): no button has ever led to it.
- A choice for the owner: after the app is killed in a camera take, the take is finished properly and not begun again by itself.
  Beginning again by itself would save the minutes after a crash on Android 10 and older; on newer Android the camera may not be
  opened from the background, so it would only work there with the app in front.
