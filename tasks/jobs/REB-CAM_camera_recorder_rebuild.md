# REB-CAM: Rebuild the camera recorder (screen first, engine last)

**Milestone:** M3  ·  **State:** ⬜  ·  **Owner:** open  ·  **Checked:** 2026-12-09 against `777579f8f`

## Why it matters (for the user)
Recording is the Capture room's whole point and the biggest block still written by FadCam (about 26,000 lines).
Until it is ours, every fix there fights the fork's code, and the landscape screen still looks and squeezes like FadCam's.

## Done when
- [ ] The Capture screen (today `ui/HomeFragment.java`, 12,865 lines) is a set of small Joy Creator classes with the
      same abilities: camera/screen tabs, stats cards, Menu switch, "When to record" chips, Joybot preview, record /
      pause / shot / torch buttons, fullscreen preview. Phone, landscape tablet and folded/unfolded Fold all fit.
- [ ] A recording-safety test runs on the Note 9 before and after: a 10-minute take, a segment rollover, pause and
      resume, front and back, screen recording, recording with the Joy Creator folder unreachable. Same files, same
      lengths, nothing lost.
- [ ] Only then the engine (`services/RecordingService.java` 7,154 lines, `opengl/GLRecordingPipeline.java` 3,277)
      is split into small classes behind the same service, one piece per job.
- [ ] STATE.md rows for Capture updated (proof level + help mapping).

## Where it stands
- FREE-1 verdict "rebuild clean" (inventory 10-28, re-counted 12-05: [FREE-1](FREE-1_fadcam_inventory.md)).
- Pieces already ours: Joybot on the preview (`ui/lobby/CameraJoybot.java`, 12-09), readable file names everywhere
  (FR2-b, 12-09), the "When to record" chips, the classic doors re-pointed to the Library.
- Known faults the rebuild should absorb rather than patch: UI1-c (landscape layout: chips row cut off, German
  start button text cut, title broken mid-word; `tasks/screens/free1-20261208/tab_g10_capture_screen_german.png`).

## What is left
- [x] Design page for the Capture screen at phone / tablet / Fold sizes (house look, owner picks: mix-and-match page):
      `.claude/artifacts/REB-capture-options.html`, published to the owner 12-10. Build waits for his picks.
- [ ] Build the new screen beside the old one, selectable (owner rule: keep the old behaviour selectable).
- [x] Recording-safety test script, first half (12-09): `tools/phone-checks/reb-cam-recording-safety.ps1` (queue-friendly, no taps). Starts and stops takes the way the home-screen shortcuts do (debug builds export them, `app/src/debug/AndroidManifest.xml`): a 10-minute back take and a 90 s front take; checks a readable name, the size growing every minute, and the true length by ffprobe on a PC copy; deletes only its own videos. Baseline run queued on the Note 9.
- [ ] Second half: screen recording, pause/resume, segment rollover, folder unreachable (each needs a system consent prompt or a settings change on the phone).
- [ ] Switch the default once the owner prefers the new screen; retire `HomeFragment` after.
- [ ] Engine split, one service piece per job, each with the safety test before and after.

## Specs, handoffs and evidence
- [FREE-1](FREE-1_fadcam_inventory.md) verdict table ("Still FadCam's, and why").
- [UI-1](UI-1_app_ui_leftovers.md) landscape findings 12-09; [TAB-1](TAB-1_every_screen_size.md) for sizes.

## Files and traps
- `ui/HomeFragment.java`, `res/layout/fragment_home.xml`, `res/layout-land/fragment_home.xml`,
  `services/RecordingService.java`, `opengl/GLRecordingPipeline.java`, `fadrec/ui/FadRecHomeFragment.java`.
- Recording loses work when it goes wrong: never land an engine change without the phone safety test.
- FOLD-1 (motion/sound triggers, dual stream) and FLD rows touch the same service: check BOARD first.
- 12-10 safety baseline (check 44, Note 9, today's recorder, started and stopped via the home-screen shortcut screens): back 10 min and front 90 s each made one file with a readable name that grew every minute, and the test files were deleted. The files ran 664 s and 113 s, but the script timed takes by adding up its sleeps and left out its adb checks, so that is not yet a recorder fault. r2 (`46-free1ui1-recording-safety-r2`) uses a stopwatch.

## 12-10 Owner's picks and the spec (FREE-1 / UI-1 worker builds it)
- **Exact:** "Capture picks: mixed · A2 J2 B2 C2 D2 E3 F2 G3 H3 I3 K1" (page `.claude/artifacts/REB-capture-options.html`).
- A2 picture first: picture on top, info under it; sideways the picture left and one side column right.
- J2 top bar: Back to the lobby and the room's name "Capture", as in Studio and the Library.
- B2, changed by the owner: "It should be a small 3 way toggle camera screen audio." (a 3-way toggle, not a 2-way switch).
- C2 three facts: camera, time left (free space folds into it), elapsed.
- D2 "When to record" is one pill ("Always" with an arrow; tap for the three choices; magenta while waiting for motion or sound).
- E3 focus, exposure and zoom on the picture itself: tap to focus, pinch to zoom, slide up/down to brighten; a hint the first few times.
- F2 a big round record button in the middle, torch left, flip right; pause only while recording.
  **Owner's addition:** Joybot's icon punched out of the button in black. While recording it becomes his happy face and
  the colours invert: he pulses with a red glow in front of a black circle.
- G3 photo in the record row; double-tap the picture for full screen.
- H3 picture live by default; an eye button hides it and Joybot falls asleep on it (remembered).
- I3 while recording: the info counts, and the picture carries a thin magenta line and a time pill.
- K1 keep the bottom bar.
- **Audio mode, a full voice recorder (owner):** "Samsung has an excellent voice recorder. Copy this in our style." His
  three screenshots: `C:\Users\JoyRaptor\.claude\uploads\65dc70d9-a191-4823-b620-36464fb352d1\` (ideas only, never the look):
  - While recording: big elapsed time; a zinc reel-to-reel whose reels spin slowly, an audio visualizer in front of it
    that can be set to any Studio or VisLab look; tap to drop a bookmark.
  - Bookmarks: dropped while recording or playing back, can be named with a phrase; in playback a tap jumps to one.
  - Recording again appends to the end by default. Recording from a bookmark overwrites, only very deliberately (a guard
    and a warning so it never happens by accident), and stays undoable.
  - Saved: a LIST / BOOKMARK toggle; the waveform progress bar is the video player's (REB-REC C2); bookmark pills with
    names (tap to jump); skip silences, A-B repeat, speed, back/forward 1 s and 3 s, big centre play/pause or record.
- **Reuse:** Studio's `ui/faditor/audio/VoiceoverRecorder` (WAV, level, PCM listener), VisLab's `vislab/view/VisTextureView`
  + `vislab/audio/MicSource` (as `vislab/overlay/VisOverlayService` does) for the looks, the player's waveform bar and
  rules (`ui/player/`), house greys, cyan and Joybot. The recorder engine underneath camera and screen is not touched.
- **Build order (told the orchestrator 12-10):** (1) this spec + STATE row; (2) 3-way toggle, Joybot record button and
  the A–K picks on a new Capture screen beside the old one (selectable); (3) voice-recorder model, pure and PC-tested:
  appended takes, named bookmarks, guarded overwrite, one undo each; (4) recording view: time, reels, look visualizer,
  bookmark drop; (5) saved view: list/bookmark toggle, waveform bar, pills, skip silences, A-B, speed, ±1/±3 s;
  (6) guarded overwrite from a bookmark; (7) emulator checks for all three modes, land step by step, device checks.
- **12-10 step 6 built** on `claude/capture-voice-overwrite` (not landed yet): "Record from here" on each bookmark's list
  row (mic button) and on the play line (pill beside Record more) shows the dialog kit's OVERWRITE card ("Recording over
  0:04 onward replaces up to 0:03 of sound, as much as you record. One Undo brings it back."); only its yes records over
  (`OverwriteGuard` arm, 10 s window; late yes replaces nothing and says so). The recording view says "Recording over
  from 0:04" in amber with an amber clock ("Adding to the end" in red otherwise). A paused overwrite stays one undo step
  (`VoiceRecording.overwriteJoined`), so one Undo after Stop restores the old segments exactly. Append stays the default.
  Code `ui/capture/voice/VoiceOverwriteCard` + engine/guard/model. Proof: voice tests 116/116 + 47 + 51 (planted fault
  in `overwriteJoined` failed 2 checks); emulator `capture_rebuild` run 48668201338: 24 PASS, 0 FAIL (new: row button,
  card text, nothing records before yes, yes records, overwrite label, segments changed, Undo restores exactly), 1 LOOK
  (step 5's playback-log check, unchanged). Phone check owed.
- 12-10 front-camera empty picture fixed (e5c7c89cc): the recorder answered Capture's idle state request with an unconditional stopSelf() that landed after the picture's start and destroyed the service with the front camera just opened (queue 279). Now stopSelf(startId). Note 9 queue 283 (safety test r2 + Capture front check): front picture live before and after the takes, service stays up; back 10 min 623.7 s for 627 s, front 98.9 s for 102 s, names readable, sizes grew, test files deleted. (Its "after" log check FAILed only because the script cleared the log after the picture had started; picture 02 shows the live front camera.)
- 12-10 FR1-lens2 built on `claude/lens2-physical` (248d4f745, not landed yet): the recorder opens lenses the phone shows
  only as Camera2 physical sub-cameras under the logical back camera (API 28+). `Lenses.switchTo` saves the logical
  parent as the back camera and the lens's own id beside it (`selected_physical_camera_id`); `RecordingService` opens the
  parent and routes every output with `OutputConfiguration.setPhysicalCameraId` (`createCaptureSessionByOutputConfigurations`,
  never high-speed). If the camera refuses (create throws or configure fails) it falls back once to the logical camera,
  logs `FR1-lens2: physical lens X refused`, clears the choice and remembers the lens (`failed_physical_camera_ids`), so
  the row dims it again with the old hint. DIRECT lenses and API < 28 take the old path (no new reads). Pure rules in
  `ui/capture/LensOpen` (tests `tools/capture-tests/LensOpenTest`, 27 checks; a planted fault failed 2); `LensRule.canSwitch`
  now allows back sub-cameras with a known parent unless refused; the webcam bubble keeps them dimmed (`LensRule.directOnly`).
  Proof: capture-tests green (47 + 62 + 27 + 102); jb-android 817/817 (run 48695021282); emulator `capture_rebuild`
  48695022665: 24 PASS, 0 FAIL, 1 LOOK (the old playback LOOK; the emulator has no physical lenses, so this proves the
  DIRECT path). Note 9 safety + lens walk staged, not queued: `C:\Temp\phone-queue\staging\286-free1ui1-lens2-safety.ps1`
  (APK `apk\286-free1ui1-lens2-safety\`, build 48695219829). Not landed until that runs green.
- 12-10 FR1-lens2 Note 9 queue 286 (APK 248d4f745): safety r2 green (back 627.4 s for 631 s, front 100.0 s for 103 s, sizes grew, names readable), Capture front picture live before and after, lens walk Wide 1x and Front each lit, session configured, 10 s take right length, lens put back; 4 test videos deleted. The Note 9 lists no physical ids, so the sub-camera path itself is still unseen on a phone that has one.
- 2026-12-10 REC-dbl (TakeStartGate): a take could start twice while STARTING (camera-opened callback + preview surface change); on the Z Fold 4 every take was 0.0 s. One start per take now; JVM fail-first TakeStartGateTest (planted 1/6, fixed 6/6), emulator capture_rebuild 24 PASS, Fold walk 305 all four lenses record about 29 s, Note 9 safety 310 back 624.8 s of 628 s (front 90 s take 1.3 s past tolerance, timing only). FadCam code; the owner's Note 20 build 1cfd0f1b5 still has it until the next install.
- 2026-12-10 REC-uw (ZoomClamp): a take's zoom kept inside the open camera's CONTROL_ZOOM_RATIO_RANGE; the Tab S8 ultra-wide opened as camera 2 (1.0-8.0) got FadCam's wide-angle default 0.5 and failed with device error 4 (empty take). Tablet walk 307: ultra-wide 14.9 s, log 'zoom 0.5 outside 1.0-8.0, using 1.0'. Owed: failover on any early camera error (1 point).
- 2026-12-11 REC-uw early failover (EarlyFailover, 00ec867e4): a picked back lens other than the main one that reports a camera device/service error in the take's first 5 s records again on the main lens, once per take, instead of leaving an empty file. Tab S8 queue 315 r5: camera 2 broke (error 4, sent by the debug CameraErrorProbe) 1017 ms in; recording went on on camera 0, 29 s take, no empty file, lens row back on Wide. Emulator 48753330612 24/24. REC-uw closed.
- 2026-12-11 FR1-lens2 closed on the Z Fold 4 (queue 364d, build 4d3f9424b): all three back lenses switch and record, the
  Telephoto through its logical parent (physical id 6 under camera 0). The first three Fold walks "did nothing" because
  plain `input tap` never reaches the Fold's inner screen (`input -d 0 tap` does; phone.ps1 fixed 9c24cbb22). A lens tap now
  logs `LensRow: tap <lens>`, `Lenses: switch to ... : <step>` and `CaptureFragment: lens pick ...`.
  Left on the Fold: Capture's back lens is on Ultra-wide (my run 365 changed it from Wide; put it back on the next Fold run).
- 2026-12-24 FR1-lens closed: the lens row looks right on the saved Fold 4 and Note 9 pictures.
