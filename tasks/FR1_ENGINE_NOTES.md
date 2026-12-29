# FR1-engine: the recording engine, part by part (branch `surface/fr1-engine`)

For whoever lands this. Kept up to date by the helper that does the work. "Proven" means run and seen; "compiled" means only that.

## How the old and the new recorder are chosen

One tick: Settings, Playing videos, "The old recorder" (`com.fadcam.media.OldRecorder`, saved as `recorder_use_old`). It is read when a
recorder wakes, so a change never lands in the middle of a take. Off (the default) is ours. The camera's service
(`RecordingService`) has no split of its own yet: its body is the old one, and only the parts under it are chosen.

## Take these commits together

`1221278ac0` to `05e5048279` do **not compile** (a field read in its own lambda in `cc/joycreator/record/ByTurns.java`).
`477993963b` mends it. Anyone who picks commits must take that whole stretch with `477993963b`.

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

"Before" for the emulator tests is run on the scratch branch `surface/fr1-engine-red`: the app as it was at `0a896a79a2` with only the
tests (and their test hooks) put in. That branch is not for landing.

## Known holes

- Nothing here has filmed on a real phone. Owed there: real camera and microphone takes, the app killed in a take, a phone call,
  heat, two cameras on a phone that really opens one at a time, a folder on a card.
- Two cameras by turns with the OLD recorder is reached in the tests only through a test hook (`TwoCameras.secondRefusesForTest`).
- Old code the owner can decide to drop: the screen's "shown with nothing filmed" mode (`OldScreenWork.handleStartPreviewOnly`,
  `MediaProjectionHelper.startScreenPreview`): no button has ever led to it.
- A choice for the owner: after the app is killed in a camera take, the take is finished properly and not begun again by itself.
  Beginning again by itself would save the minutes after a crash on Android 10 and older; on newer Android the camera may not be
  opened from the background, so it would only work there with the app in front.
