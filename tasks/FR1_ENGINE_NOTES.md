# FR1-engine: the recording engine, part by part (branch `surface/fr1-engine`)

For whoever lands this. Kept up to date by the helper that does the work. "Proven" means run and seen; "compiled" means only that.

## How the old and the new recorder are chosen

One tick: Settings, Playing videos, "The old recorder" (`com.fadcam.media.OldRecorder`, saved as `recorder_use_old`). It is read when a
recorder wakes, so a change never lands in the middle of a take. Off (the default) is ours.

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
| Stop while a slow card opens the next file keeps the film since the cut (screen) | `b0a631774a` test, `93328ec82a` | `StopAtTheCutTest` | owed | owed |
| Two cameras on a phone that opens one at a time: the small picture by turns | `1221278ac0` test, `cc20aed605`, `477993963b` | `TwoCamerasInTroubleTest#theSecondWillNotOpenBesideTheFirst` | owed | owed |
| Two cameras whose file takes no more go on in another file | `7ffb5f9653` test, `fd20eeeb04` | `TwoCamerasInTroubleTest#theFileTakesNoMore` | owed | owed |
| The film's sound maker stops in a take: the person is told | `78fc0e5f33` test, `0e71489fda` | `SilentMicTest#theSoundMakerStops` | owed | owed |
| The app killed in a take: film kept, the app stops saying it films, told, next take | `574e042630` walk, `05e5048279` | `tools/cloud/emulator/scripts/take_killed.sh` | owed | owed |
| The screen shown on a page with nothing filmed (no button leads there) | `0209c2d754` | none | - | compiled only |
| The old recorder stays one tick away | `bb6df584de` test, `153e74b4d2` | `OldRecorderTakesTest` | owed | owed |
| P3: the camera service split into shell and old body | `b6c61e7589`, `60d11d2ac4` merge, `d329f83dc8` | every camera take test, hover, `OverPictureTest#i_duringATake` | - | compiled only; small suites pass (capture-trigger 27/0, hover static 118/109/9, toast-on-top, recorders-watch-room) |
| P3: our own camera work, first part (take, files, rest, controls, camera away) | `92a3d8c62d` test, `4dfbd5a155`, `4473538029`, `8429b6ecc8` | `OurCameraWorkTest` (6 cases) | red by construction (nothing wakes ours) | compiled only |
| P3: the picture before a take | `d4d7b00f38` test, `a3ffeb2dfa` | `OurCameraWorkTest#thePictureBeforeATake` | owed | compiled only |
| P3: the other camera in the middle of a take | `e59f71afb8` (test and code together) | `OurCameraWorkTest#theOtherCameraInTheSameTake` | owed | compiled only |

Merges of joy-creator into this branch and what conflicted: `f019ed3fd2` (`tools/jvm-harness/run-studio-all.sh`, both lines kept);
`60d11d2ac4` (`RecordingService.java`: the shell kept, and joy-creator's `2ac73b6d6e` carried into `OldCameraWork.java`).

"Before" for the emulator tests is run on the scratch branch `surface/fr1-engine-red`: the app as it was at `0a896a79a2` with only the
tests (and their test hooks) put in. That branch is not for landing.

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
