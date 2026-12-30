# Joining a recorder to our own watching (FR1-d3): a described patch

2026-12-29. For whoever holds the recorder: `RecordingService` today (claimed by free1-ui1), or the engine being rebuilt on
`surface/fr1-engine`. The Detect helper did not touch either. Nothing here changes what a person sees until the choice is turned on.

## What the watcher needs from a recorder, and gives back

| The recorder gives | The watcher gives back |
|---|---|
| A picture a few times a second (3 to 6), from a camera the recorder already has open: an `android.media.Image` in YUV_420_888, or bare brightness (`ByteBuffer`, width, height, row stride, pixel stride). Any size from 96 by 54; 640 by 360 is plenty | `Seen.say`: `START`, `STOP` or `NOTHING` |
| A clock that only goes forward (`SystemClock.elapsedRealtime()`), the same one for every look | `Seen.stage`: `WAITING`, `SOON`, `FILMING`, `TAIL` (for a screen that shows it) |
| Three settings, read each look: how easily (0 to 100), how long movement has to last (ms), how long a take goes on after (ms) | `Seen.level`, `Seen.moves` (share, where, whole picture moved), `Seen.things` (who and what), `Seen.picture` (for a snapshot) |
| One thread for the looks; a worker thread once for `warmUp()` | Nothing else. It opens no camera, no microphone, starts and stops nothing, writes nothing |

The class is `cc.joycreator.watch.TakeWatch`. `TakeWatch.chosen(context)` says whether ours is in use; it is **off** unless chosen
(`TakeWatch.OURS_BY_DEFAULT = false`, the one constant).

```java
TakeWatch watch = new TakeWatch(context);          // when a take that waits for movement is armed
worker.execute(watch::warmUp);                     // loads the person finder; until then movement alone is watched
// each picture, on the camera's handler thread:
TakeWatch.Seen seen = watch.look(image, SystemClock.elapsedRealtime(), easily, lastMs, tailMs);
image.close();                                     // the watcher has copied what it needs
if (seen.say == StartStop.Say.START) resume();     // the recorder's own resume and pause, exactly as the old watching calls them
if (seen.say == StartStop.Say.STOP) pause();
// when the take ends or the camera changes:
watch.forget();                                    // a new place is learned from the start (3 seconds before anything counts)
// when the recorder is torn down, on the looking thread or after it has stopped:
watch.close();
```

## The patch for `RecordingService` as it stands (about 40 lines, all inside "if ours is chosen")

Line numbers are of joy-creator 62466f2dbc.

1. **Fields** (near line 222): `private cc.joycreator.watch.TakeWatch ourWatch; private boolean watchOurs;`
2. **Arming** (line 2445, where `motionStateMachine` is made): `watchOurs = motionLabEnabledForSession && TakeWatch.chosen(this);`
   When `watchOurs`: make `ourWatch = new TakeWatch(this)`, call `ourWatch.forget()`, and keep `motionStateMachine` null (so nothing of
   the old rule runs). The sound trigger below it stays as it is.
3. **Warm-up** (`scheduleMotionDetectorWarmupIfNeeded`, line 306): when `watchOurs`, run `ourWatch.warmUp()` on the same executor and
   skip the old finder and OpenCV (they are not needed, and loading both finders costs memory twice).
4. **Each picture** (the reader's listener, line 2556): when `watchOurs`,
   `TakeWatch.Seen seen = ourWatch.look(image, now, easily, lastMs, tailMs); image.close(); image = null; onOurLook(seen, now); return;`
   with the three settings from `getMotionSensitivity()`, `getMotionDebounceMs()`, `getMotionPostRollMs()`.
   The reader's size: the old code asks for up to 1280 by 720 when OpenCV runs, 640 by 360 otherwise. Ours needs no more than
   640 by 360 for movement; the person finder sees more surely in the larger one (Note 9, 12-25: 30 of 30 looks whole, 28 halved).
   Keep the larger one when the finder works.
5. **`onOurLook(seen, now)`**, the new small method, does what the tail of `processMotionFrame` does (lines 2769 to 2884):
   - `applyMotionTransitionAction(...)`: map `START` to `START_RECORDING`, `STOP` to `STOP_RECORDING`. That method and
     `reportForensicsMotionTransition` stay untouched.
   - The numbers the screens read (`motionLastScore = seen.level`, `motionLastPersonDetected = Thing.person(seen.things) >= Watcher.A_PERSON`,
     `motionLastChangedArea = seen.moves.share`, `motionLastGlobalSuppressed = seen.moves.all`, and from `Thing.first(seen.things)`:
     centre, size, `kind` as the event type, `name` as the class name, `sure`).
   - The moment writer, every `FORENSICS_HEARTBEAT_INTERVAL_MS` while `seen.stage == FILMING`: `digitalForensicsEventRecorder.onDetections(...)`
     still takes the old finder's `DetectionResult`. Make one from each `Thing`:
     `new DetectionResult(0, t.name, t.kind, t.sure, t.x, t.y, t.width, t.height)` (the kinds are the same four words: PERSON, PET,
     VEHICLE, OBJECT). The JPEG for it: `seen.picture.jpeg(quality)`.
   - The live view's broadcast (`maybeBroadcastMotionDebug`): score `seen.level`, thresholds `Watcher.start(easily)` and
     `Watcher.hold(easily)`, state `seen.stage.name()`. The Motion page shows the state by name; the old names are IDLE, PENDING,
     RECORDING, POST_ROLL. Either send those four (WAITING, SOON, FILMING, TAIL in that order) or teach the page both.
6. **Disarming and teardown** (lines 2513 and 1705): `ourWatch.close(); ourWatch = null;` on the handler thread that looks.

## For the new engine (`surface/fr1-engine`)

Hold one `TakeWatch` per armed take, feed it from whatever hands out analysis pictures, and act on `Seen.say`. Nothing in
`cc.joycreator.watch` knows the recorder. If the engine has no `Image` (frames from a GL read-back), use the brightness form of
`look`; then people and things are not told apart, unless the engine makes a `Bitmap` and asks `Names.in(bitmap)` itself and passes
the things to `Watcher`. Say so and a third form of `look` taking the things is added.

## Must stay true (the tests that watch it)

- Watching never opens the camera or microphone by itself (DETECT_REBUILD_ORDER, "must never change by accident").
- `bash tools/jvm-harness/run-watch.sh` and `run-watcholdnew.sh` pass; `run-capture-trigger.sh` still finds the sound trigger wired.
- With the choice off, a take behaves exactly as today: the hook is one `if` in front of the old code, which is not edited.

## Where the person chooses

Not built: it needs a row on a Settings page (the Motion page), which the Detect helper may not edit without a yes.
`TakeWatch.choose(context, true)` is all the row has to call; `TakeWatch.chosen(context)` is its state. Suggested words:
"Watch with Joy Creator's own eye (trial)", under it "Sees small and far things the classic one misses. Being compared."

A second row, also not built, for the owner's choice on "somebody comes in and then stands still" (difference 4 of
DETECT_MOTION_OLD_NEW.md): `TakeWatch.personKeeps(context, on)` is all it has to call; `TakeWatch.personKeeps(context)` is its
state, on as it comes. It only matters while ours is the watching in use, so the row belongs under the one above. Suggested words,
not yet held against the word rules: "Keep filming while a person is in view", under it "Somebody who sits still is filmed on.
Off: a take ends a while after the last movement." What it does, exactly: a take that runs goes on while a person is seen and
something has moved where they are within the last two minutes (`Watcher.PERSON_STILL_MS`); a person who does not move never
begins a take; a take that runs notices a change of the row at its next look.
