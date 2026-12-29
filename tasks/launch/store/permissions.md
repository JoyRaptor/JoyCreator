# Permissions: why each one, in words to paste into Play Console

Draft of 2026-12-18 (store-and-legal side session), read on `joy-creator` at `df73aef74` from
`app/src/main/AndroidManifest.xml` (lines 9-81 permissions, 472-615 services) merged with the Play overlay
`app/src/play/AndroidManifest.xml`. Updates the permissions half of [../../SHOW2_play_declarations.md](../../SHOW2_play_declarations.md)
(11-14). **Read again 12-23 at `83db4419b`:** Remote and several phones, the voice clean-up service added, the alarm
service gone, line numbers renewed in 2b. No permission was added since 12-18. Paths are under `app/src/main/java/com/fadcam/` unless shown otherwise. **Nothing submitted.**

## 1. Removed from the Play build (confirmed in `app/src/play/AndroidManifest.xml`)

| Permission or part | Status | Evidence |
|---|---|---|
| `MANAGE_EXTERNAL_STORAGE` (all-files access) | **Removed.** Confirmed: the Play build does not need it. The Joy Creator folder is picked with Android's folder picker | Overlay line 12 (`tools:node="remove"`); folder pick `joyfolder/studio/JoyFolderSetupActivity.java` line 58, 533; SH1-d proven on the cloud emulator 12-17 (run 50223458662: folder picked, project saved and reopened, JoyBrush export written into it). The 12-10 TEXT-1 audit of every public-storage path is in [SHOW-1](../../jobs/SHOW-1_play_build.md) |
| `REQUEST_IGNORE_BATTERY_OPTIMIZATIONS` | Removed; the battery rows open Android's own list instead | Overlay line 15; `utils/BatterySettingsIntent.java` line 22 |
| `BLUETOOTH_SCAN` | Removed (the app never scans) | Overlay line 17 |
| `WRITE_MEDIA_VIDEO` | Removed (not a real Android permission) | Overlay line 19 |
| Accessibility screenshot service and its activity | Removed | Overlay lines 26-27 |
| Disguise launcher icons (15), the privacy black screen, FadCam's static shortcuts | Removed | Overlay lines 23, 49, 52-66 |

**So the Play Console "Sensitive permissions" pages for all-files access, accessibility and battery optimisation do
not apply.** If Play Console still shows one, the uploaded bundle is the wrong flavour: build `playRelease`.

## 2. Declarations Play Console will ask for

### 2a. Photo and video permissions (`READ_MEDIA_VIDEO`)

Play allows broad photo/video access only when it is the app's core use, and asks for a declaration.

> **Paste:** Joy Creator is a video editor and creative studio. Its Studio editor and Library show and edit the
> user's own videos: recordings made with the app and videos the user brings in for editing, trimming, captions and
> effects. Continuous access to the user's videos is a core function of the editor, not a one-time pick.

Evidence: asked at first run and before capture (`ui/OnboardingPermissionsFragment.java` lines 132, 174;
`ui/permission/CaptureAccess.java` line 78; `ui/HomeFragment.java` line 576). `READ_MEDIA_IMAGES` is not declared
(manifest line 18 is commented out), so pictures come through Android's picker. **Risk:** if Play refuses the
declaration, the fallback is Android's photo picker for bringing videos in (Library still lists the Joy Creator folder's
own files without the permission, through the folder grant). That would be a code change for the Play build lane.

### 2b. Foreground services (Android 14+; Play asks per type: what the user sees, what breaks if stopped, and a short video link)

| Type (manifest permission) | Services (manifest line) | Paste for "what does it do" | Started by the user? |
|---|---|---|---|
| **camera** (`FOREGROUND_SERVICE_CAMERA`) | `services.RecordingService` (583), `dualcam.service.DualCameraRecordingService` (586), `fadrec.ui.FloatingWebcamService` (598), `services.TorchService` (621) | Records video from the camera while the user is recording, including with the screen off or another app open, with a notification showing it is recording; the floating face bubble during screen recording; the torch tile | Yes: Record, the face bubble, the torch tile. Also from a browser the user signed in through Remote, or a phone they let in as a camera: both only after the user turned that on, on this phone, and a notice or the open screen shows it |
| **microphone** (`FOREGROUND_SERVICE_MICROPHONE`) | `RecordingService`, `DualCameraRecordingService`, `fadrec.services.ScreenRecordingService` (592), `vislab.overlay.VisOverlayService` (604), `ui.capture.voice.VoiceRecordService` (606) | Records sound with a video, a screen recording or a voice note the user started; lets a floating MusicScape look react to the room's sound | Yes |
| **mediaProjection** (`FOREGROUND_SERVICE_MEDIA_PROJECTION`) | `ScreenRecordingService` (592), `VisOverlayService` (604) | Records the screen after Android's own "Start now" consent; lets a floating MusicScape look follow the sound the phone plays (Android's playback capture, same consent) | Yes, Android asks every time (`fadrec/MediaProjectionHelper.java`, `vislab/overlay/PhoneAudioConsent.java`) |
| **mediaPlayback** (`FOREGROUND_SERVICE_MEDIA_PLAYBACK`) | `services.PlaybackService` (`BackgroundPlaybackService`, which nothing started, left on 12-25) | Keeps playing a video or sound the user started when the screen turns off | Yes |
| **dataSync** (`FOREGROUND_SERVICE_DATA_SYNC`) | `service.FileOperationService` (490), `service.BatchMediaActionService` (493), `service.RecordsDeletionService` (495), `ui.faditor.export.ExportService` (513), `ui.faditor.audio.VoiceCleanService` (517), `ui.faditor.ai.AIJobService` (519), `ui.faditor.ai.bridge.BridgeService` (521), `streaming.RemoteStreamService` (589) | Finishes long jobs the user started so they are not lost when the screen turns off: exporting a video, copying, moving or deleting many files, cleaning up a voice, a Joybot job. Keeps the computer link or Remote reachable on the user's own Wi-Fi while they use it; Remote's notice shows its address, how many are watching and Turn off | Yes, each from a button; each shows a notification |
| **specialUse** (`FOREGROUND_SERVICE_SPECIAL_USE`) | `fadrec.ui.AnnotationService` (601), `vislab.overlay.VisOverlayService` (604) | Exactly as in the Play manifest's subtype text (overlay lines 40-45): "Drawing and writing on top of the screen while the user records it"; "A music visualiser floating over other apps, driven by the sound the user chose". No other foreground-service type fits a drawing layer over other apps or a visualiser that only draws | Yes |

**Videos (row SH2-f):** Play usually wants a short screen recording per type showing the user starting it and the
notification. Record on a test phone: Record a clip (camera + microphone), Capture > screen recording
(mediaProjection), play a video and turn the screen off (mediaPlayback), export a Studio project, turn Remote on and off (dataSync), draw on
screen while recording and float a MusicScape look (specialUse). Upload as unlisted videos; paste the links.

**Filmed 12-25** with the Play build on the cloud emulator, with a made-up video and nobody's face: `foreground-service-camera`, `-microphone`,
`-mediaProjection`, `-dataSync`, `-mediaPlayback`, `-specialUse` (.mp4; words under the picture, a ring on each tap). Each shows the start, the notification
and, except for the floating controls, the end. Make them again with `tools/cloud/emulator/scripts/capture_fgs_films.sh`; one alone with `FILMS=<name>`.
Not uploaded: that is the owner's step.

**Android 15 note:** dataSync services may run 6 hours a day at most; an export longer than that would be stopped, and Remote
turns itself off (`RemoteStreamService.onTimeout`).
Not a Play form question.

## 3. Other sensitive permissions (Play may ask in review; answers ready)

| Permission | Why | Evidence |
|---|---|---|
| `CAMERA` | Record video, take photos, face tracking for Avatar, this phone as a camera for another one while "Join as a camera" is open | `RecordingService`, `PhotoCaptureActivity.java`, `cc/joycreator/avatar/`, `cc/joycreator/fleet/JoinCameraActivity.java` (answers only while on screen: `onStart`, `onStop`) |
| `RECORD_AUDIO` | Sound with recordings, voice-overs, dictation and captions (on the phone), voice-driven characters, MusicScape listening | `ui/capture/voice/VoiceRecordService`, `ui/faditor/transcript/TranscriptionEngine.java` |
| `ACCESS_FINE_LOCATION`, `ACCESS_COARSE_LOCATION` (foreground only; no background location) | Optional: location in the video file, place name and weather on the label (all off by default); reading the Wi-Fi name for Remote's "Trust this Wi-Fi" | `ui/LocationPrivacySettingsFragment.java` lines 96-109; `ui/remote/RemoteCardFragment.java` `askToTrust` (it explains why first; Remote asks nowhere else). `ACCESS_BACKGROUND_LOCATION` is not in the manifest |
| `SYSTEM_ALERT_WINDOW` | Floating recorder controls, drawing on screen, floating MusicScape look, all switched on by the user in Android settings | `fadrec/ui/FloatingControlsService` (586), `AnnotationService`, `VisOverlayService` |
| `POST_NOTIFICATIONS` | Recording, export and job progress | foreground services above |
| `BLUETOOTH_CONNECT` (and `BLUETOOTH`, `BLUETOOTH_ADMIN` up to Android 11) | Record through a Bluetooth headset microphone | `fadrec/encoding/ScreenRecordingPipeline.java`, `opengl/GLRecordingPipeline.java` (`startBluetoothSco`) |
| `USE_BIOMETRIC`, `USE_FINGERPRINT` | Optional app lock on the Library | `ui/library/LibraryLock.java` (guardanis applock) |
| `READ_EXTERNAL_STORAGE`, `WRITE_EXTERNAL_STORAGE` | Android 9 and older only (minSdk 24); ignored on newer Android | manifest lines 33, 35 |
| `INTERNET`, `ACCESS_NETWORK_STATE`, `ACCESS_WIFI_STATE` | Joybot, speech-model downloads, location lookups, Remote, several phones and the computer link on the user's Wi-Fi. The Wi-Fi permission reads which network the phone is on and whether it has a password, for "Trust this Wi-Fi" | [data-safety.md](data-safety.md) |
| Finding other phones on the Wi-Fi | No permission today (Android's own service finder, only while "Join as a camera" or "Add a phone" is open). Newer Android versions are adding a "local network" permission: re-check when the target SDK goes above 36 | `cc/joycreator/fleet/FleetFinder.java` |
| `WAKE_LOCK`, `VIBRATE`, `MODIFY_AUDIO_SETTINGS` | Long recordings and exports, haptics, routing to a headset microphone | normal permissions, no declaration |

## 4. Tidy-ups found (for the Play build lane; row SH2-d)

- **Done 12-22 (this and the version, SH2-d).** `HIGH_SAMPLING_RATE_SENSORS` (manifest line 23): no code uses it (`grep -rl "HIGH_SAMPLING\|SENSOR_DELAY_FASTEST"`
  over `app/src/main/java` finds nothing, 12-18). Remove it in the Play overlay.
- `USE_FINGERPRINT` is deprecated; `USE_BIOMETRIC` covers it on Android 9+. Harmless; drop when the app lock is checked.
- `versionName` is `4.0.0` and `versionCode` 38, FadCam's numbering (`app/build.gradle.kts` lines 36-37). The Play app is
  a new app ID, so the first release can be `1.0.0` (code 1 or any higher number; it can only go up afterwards). Lead's
  call: `1.0.0`.
