# Job 04 result: screen recording, front camera, landscape

## What was wrong
1. Recording size came only from a saved Portrait/Landscape setting (default Portrait), not from how the phone was held. So
   holding it sideways gave nothing unless forced; forcing it made the video the wrong way round for the screen.
2. The camera bubble had no turn for the display rotation, so sideways the picture was wrongly oriented / stretched.
3. Every Record asked Android "start casting?".

## What changed
- NEW `app/.../fadrec/RecordingGeometry.java` (pure): `recordingSize` (width/height swap with the screen), `coverCrop`
  (even scale + crop, never stretch), `needsConsent`.
- `ScreenRecordingService`: video size now from the screen's current orientation via `RecordingGeometry`; a revoked or
  stopped projection clears the saved consent.
- `SharedPreferencesManager` + `ScreenRecordingSettingsFragment` + `strings.xml`: new default **Auto (follow the screen)**;
  Portrait/Landscape stay selectable as forced options.
- `FloatingWebcamService`: bubble picture turns with the display rotation (Camera2-sample rule) and re-lays-out when the
  phone turns (`onConfigurationChanged`). Its existing centre-crop already keeps the camera's ratio.
- `MediaProjectionHelper`, `FadRecHomeFragment`, `TransparentPermissionActivity`: the granted consent is kept for the
  session and reused for the next Record (Android 13 and older).
- Test: `tools/jvm-harness/RecordingGeometryTest.java`, `run-recording-geometry.sh`.

## Test: failed first, then passed
- Before the class existed: `file not found: .../RecordingGeometry.java` (see `04-fail-first.txt`).
- After: all checks `ok`, `PASS` (portrait->landscape swaps size; 4:3 and 16:9 frames keep ratio in the bubble; first take
  needs consent, later ones reuse).
- App compile `:app:compileDefaultDebugJavaWithJavac`: see the end of this note.

## Consent, plainly
Android 14+ (API 34) allows ONE MediaProjection per consent, and a new capture per take; the app can't legally reuse it.
So on Android 14+ the prompt still appears each take (nothing is cached there). The Note 9 (Android 10-ish) can reuse the
consent, so there it should ask once per app session. A real fix for 14+ would keep one projection and one virtual display
alive and swap its output surface between takes: not done, bigger rework of `ScreenRecordingPipeline`.

## Needs the real phone (Note 9)
Front camera, phone held sideways, record twice in a row: it should rotate, the face should not be stretched, consent at
most once. The bubble's rotation matrix (written blind, front camera sensor is 270) is the likeliest thing to need a tweak.

## Not done
- Turning the phone *during* a take does not change that take's video size (the encoder size is fixed at start).
- Other languages' `strings.xml` lack the new "Auto" label (falls back to English).

## App compile
`:app:compileDefaultDebugJavaWithJavac` passed (exit 0, only the usual deprecation warnings).
