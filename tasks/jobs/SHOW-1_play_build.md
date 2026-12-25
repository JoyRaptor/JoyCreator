# SHOW-1: The Play build

**Milestone:** M4 (launch week 1)  ·  **State:** 🟡 Smart Detection switch landed; upload bundle not yet signed  ·  **Owner:** side session for the 12-05 orchestrator (Claude Sonnet 5.5)  ·  **Checked:** 2026-12-05 in the cloud and on the Note 9

> **Owner, 2026-12-06:** the "Avatar only until 12-11" pause is **lifted** (new account, full speed on all of Joy Creator). Any "after 11 Dec" / "after 12-11" in this card or in its side branch's resume note no longer applies: resume now. The session that held this job is gone and its BOARD claim was released; claim it afresh. Where it stopped: [move triage](../audits/MOVE_TRIAGE_20261206.md).

## 12-25 (store lane)

- **Next step (paused 12-25, light sip):** rewrite the privacy answers in About (`strings.xml` 685 to 690, every language; wording in
  [owner-questions](../launch/store/owner-questions.md) 18), then bring `PRIVACY.md` and `docs/privacy.html` up to date as drafts, after checking whether GitHub
  publishes `docs/` by itself. After that, not started: "VisLab" to MusicScape in `strings_capture_more.xml` 11-12, all languages; FanButton's RAINBOW as
  an explained exception in `check_palette_hex`; the 12 languages for `strings_fleet.xml` and `strings_online_library.xml`.
- **SH1-c closed: the base is 116 MB** (321 MB before). JoyBrush's 231 papers, grains and watercolour pictures (211 MB) ride in an install-time pack,
  `:joyassets`: it comes with the app, nothing to tap or fetch. Nothing was dropped or shrunk: `check_play_bundle.py` compares every picture byte for byte
  (run 51750916116). Only bundles use the pack; every other build keeps the pictures inside. Proven installed from the bundle's own pieces, as Google Play
  does it, with the internet off: three papers chosen and seen on the page (`play_papers`, run 51758662806); every wing opens (`sh1a_play_smoke`, 16 of 16, run
  51750969666). Not tried: Google Play's own delivery (needs an upload).
- **Google's limit is 500 MB for the base now, not 200** ([their page](https://support.google.com/googleplay/android-developer/answer/9859372), read 12-25;
  500 MB per module, 4 GB with install-time packs; above 200 MB people on mobile data get a notice). So the papers never have to be trimmed
  for Google; a smaller download is the only reason left (S21, the owner's).
- **The Play build walked** (`play_walk.py`, cloud emulator, Android 13):
  - *An update* over the 19 December version (run 51783519630): all pass; folder, drawing, clip and project are there and open, no intro again.
  - *Every permission refused, twice* (run 51799802966, 36 of 36): every room stays usable. The first time a room says what it needs; when Android asks no
    more, MusicScape and Studio offer **Open settings** (picture in run 51813446490).
  - *No internet from the first second* (24 of 24, same run): every room opens. The speech model says "it needs the internet once" instead of the system's error.
  - Found and fixed on the way: Capture's buttons lay over Record when it opened on Audio; the first export doubled MusicScape's looks in the Library; start-up
    chores ran again in the export's process; MusicScape's refusal left the microphone chosen.
  - *One freeze in MusicScape* in some runs (51771462360, 51787511949, 51813446490) and none in others. The records show the emulator's software graphics
    copying the screen, or a busy machine, and no work of the app's own. Not seen on a phone, and not tried on one here.
- **The six foreground-service films** (SH2-f) are made; see [permissions 2b](../launch/store/permissions.md). The upload is the owner's.
- The cloud emulator can install the bundle's pieces (`emulator <ref> <script> phone "" playBundle`) and lay an older version ready for an
  update (`EMU_OLD_RUN=<run>`).

## 12-17 (ava-vislab-textlab close-out side session)

- The cloud emulator can now run the Play build: `tools/cloud-build.ps1 emulator <ref> <script> phone "" playRelease` (play flavour,
  release, R8, x86_64, signed with a throwaway key made on the runner).
- **SH1-a proven:** `sh1a_play_smoke` run 50220181331 passed 16/0. Every wing opened from a fresh install and kept running. The first
  run found a real SpriteLab crash (opened with no project; fixed 8775ebfc0).
- **SH1-d proven:** `sh1d_play_storage` run 50223458662 passed. A folder was picked in Android's picker; a Studio project was saved into
  it and was still there after a close and reopen; a JoyBrush JPEG was exported into it.
- Speech to text proven in the Play build on the Note 9, 12-22 (7 of 7 words, silent control none).
- Open: SH1-b (live tracking, needs a person), S6 (owner).
- **12-22:** Play manifest tidied and version 1.0.0 (SH2-d). The bundle's base is now about 321 MB against Play's 200 MB (SH1-c).
- **12-22, SH1-b:** a missing MediaPipe library closed the app from the face bench; fixed (runs 51047063383 before, 51052747665 after).
  `capture_sh1b_play` cannot prove speech or faces on the cloud emulator: ffmpeg-kit and MediaPipe ship no x86_64 library. Both need
  an arm64 test phone. Speech: `tools/play/speech-check/build.sh` signs a `playReleaseApk` copy and a small in-app check with the
  project's debug key (never the upload key); `tools/phone-checks/sh1b_play_speech_note9.ps1` runs it with no taps and removes both
  packages afterwards. **Not run yet:** the Note 9 was off the computer on 12-22. Faces still need a person in front of the camera.

## 12-11 (Sonnet 5.5, build/CI side session)

- **SH1-a, first half proven on a device:** the Play build of joy-creator @ 801599ec7 (`playReleaseApk`, cloud run 48693407767, signed with a
  debug key so it installs beside the debug app as `cc.joycreator.app`) installed on the test Fold, opened to the first-run screen
  ("Joy Creator", Start creating) and ran 40 s with no crash, ANR, native-library or shader error (queue 1012, shots in
  `C:\Temp\phone-queue\results\1012-sh1a-play-smoke`). **Not proven:** every wing (rooms not walked), SH1-d storage without all-files
  access, SH1-b live tracking: those need a person. The first tablet try (1011) found the screen off; the entry now wakes it.

## 12-09 (Sonnet 5.5, push session)

- The Flogger keep rule is on `joy-creator` (`app/proguard-rules.pro`); the 12-06 Note 9 check passed. The "Next" paragraph below is history.
- SH1-d (storage without all-files access): checked by reading only: the Play manifest removes `MANAGE_EXTERNAL_STORAGE`
  (`app/src/play/AndroidManifest.xml`). **Owed after the rush:** a Note 9 pass of the Joy Creator folder pick and a save/open
  on the installed Play build.
- W1-P018 landed (a64973415): Send button on the export-failure details; the Play bundle compiles in the cloud. Phone check
  of the dialog owed after the rush (needs a failing export).
- **SH1-c, the 200 MB check: 🔴 over the limit.** Play bundle from `joy-creator` @ 12-09 (run 48389068961, `check_play_bundle.py` passed):
  `app-play-release.aab` **293.6 MB**; base module 292.8 MB, so an arm64 phone's download is about 290 MB against Play's 200 MB.
  Where it goes (compressed): `joybrush/assets` **210.9 MB** (149 MB png + 62 MB jpg: the 40 full-size papers and brush
  art), arm64 native libraries 32.4 MB, code 14.0 MB, MediaPipe models 8.3 MB, resources 6.7 MB, Joybot 5.4 MB, models 4.5 MB,
  everything else under 3 MB each. The 11-14 bundle was 106 MB: the papers grew it.
- **Ship-time step (owner ruling, 12-09 via the orchestrator): trim papers (S21) + move the extras into a downloadable pack;
  base under 200 MB.** Until ship every paper stays in the app at full polish so the owner sees them all on his phone; nothing
  in the app changes for the size now. The extras pack is the start of a future packs store on the website. Trim proposal:
  [paper wrap-up](../design/PAPER-size-options.html) (205.7 -> 29.1 MB).
- A Play Asset Delivery attempt was built and **cancelled** (not landed): branch `claude/pad-assets-1209` (parked, never merge
  as is) moved `joybrush/assets` into an install-time `:joyassets` pack, with the loader reading the jar first and Android assets
  second (`PackagedAssets`), and `check_play_bundle.py` failing a base of 200 MB or more. The one cloud build died on a Maven
  Central 429, so it never produced a bundle. Reusable at ship time for the extras pack; `check_play_bundle.py`'s limit check is
  on that branch only.
- **16 KB page size check (12-09, owner ruling: keep FFmpegKit through launch): PASS.** Read the `playRelease` bundle from the
  12-09 cloud build (`build\cloud\joycreator-playRelease-*\app-play-release.aab`) with a script that reads every `.so`'s ELF
  PT_LOAD alignment. The bundle ships one ABI, `arm64-v8a`, 22 libraries, and **all 22 have LOAD align 16384 (16 KB)**:
  libavcodec, libavdevice, libavfilter, libavformat, libavutil, libswresample, libswscale, libffmpegkit,
  libffmpegkit_abidetect, libc++_shared, libggml-base, libggml-cpu, libggml, libimage_processing_util_jni, libjnidispatch,
  libmediapipe_tasks_vision_jni, libomp, libopencv_java4, libstudio_voice, libsurface_util_jni, libvosk, libwhisper_jni. No
  32-bit libraries are in the bundle. `app/build.gradle.kts` sets `jniLibs.useLegacyPackaging = false` (uncompressed,
  page-aligned libs in the APK). Not checked: the final signed APKs Play splits from the bundle (zipalign -c -P 16), which
  needs the Play upload; `check_play_bundle.py` already fails the cloud build if any library drops below 16 KB. No swap of
  FFmpegKit needed.

## 12-06: Detect does not start in the shrunk Play build (FIXED, landed 12-06)

Found 12-05 (old account): in the R8-shrunk release build Smart Detection fails with
`EfficientDetLite1: Failed to initialize ... IllegalStateException: no caller found on the stack for FluentLogger`
(MediaPipe `Graph.<clinit>`; the avatar's face tracking shares it). The debug build is fine.

Fix: `-keep class com.google.common.flogger.** { *; }` in `app/proguard-rules.pro`, on branch
`claude/show1-detect-20261206` (rebased on `joy-creator` @ ddb6b720; also adds cloud variant `playReleaseDex` and
`tools/cloud/apk_split.py` / `apk_merge.py`). **Not on `joy-creator` yet.**

| Check | Result |
|---|---|
| Play bundle with the fix (run 47708004924) | ✅ `RESULT: OK`, 21 of 21 libraries 16 KB aligned |
| Smoke copy built (run 47708002515, unsigned arm64 release APK, app ID `cc.joycreator.app.smoke`, throwaway branch `claude/show1-detect-smoke3-20261206`, never merge) | ✅ built; artifact kept until about 12-09 |
| Detect starts on the Note 9 | ✅ 12-06 evening: smoke copy (zipaligned -P 16, debug-signed) installed beside the others; Capture > On motion > Start: TensorFlow Lite runtime initialised (322-node model, XNNPACK), recording paused "waiting for motion", no `Failed to initialize` / `FluentLogger` in the log. Avatar face tracking not tried separately (same MediaPipe `Graph` start-up). Branch landed on `joy-creator`. |

Next: fetch that APK (or rerun `cloud-build.ps1 run claude/show1-detect-smoke3-20261206 playReleaseApk` if expired),
`zipalign -P 16`, sign with the debug key, install under the phone lock beside the others (never uninstall), Capture >
On motion > Start; expect `EfficientDet detector available: true` and no `Failed to initialize` / `FluentLogger`.
Check avatar face tracking for the same error. If it passes, land the branch on `joy-creator` and tick this card. If
not, the rule is not enough: try `-dontoptimize`-style rules scoped to flogger/mediapipe.

## 12-05: the Smart Detection switch is on `joy-creator`

The switch built on 11-14 (`claude/mediapipe-detector-20261114`) applied cleanly: MediaPipe's `ObjectDetector`
replaces TensorFlow Lite Task Vision, and the leftover version entries and keep rules are gone.

| Check | Result |
|---|---|
| Play bundle, **old** library (run 47567157240) | ❌ as expected: 22 of 23 libraries aligned, `libtask_vision_jni.so` is 4096 |
| Play bundle, **new** library (run 47567133365) | ✅ `RESULT: OK`, 21 of 21 aligned, removed parts absent |
| `DetectorEmuTest` on the Note 9, new library | ✅ 3 of 3: drawn stop sign named at 0.95 in the right place, nothing on an empty road, old library gone |
| Debug app, capture "On motion" with Smart Detection on | ✅ detector loaded through MediaPipe, 61 camera frames analysed, no skipped frame, no crash; settings put back |
| Cloud Android emulator | ⛔ cannot run object detection: its ARM translator crashes with the old and the new library alike |

Cloud tools added for this: `cloud-build.ps1 start <ref> defaultDebugTest` (debug app plus test app, for a real
phone) and `playReleaseApk` (unsigned release APK for smoke tests); every `playRelease` run now runs
`tools/play/check_play_bundle.py` and fails if it fails.

Left:
- [ ] Sign the upload bundle: `cloud-build.ps1 sign` needs the upload-key password in `JOY_KEYSTORE_PASSWORD` or this
      PC's git-ignored `local.properties` (not set on 12-05). Owner's S1 app ID comes first.
- [ ] Smart Detection on a live person or pet (needs someone in front of the camera).
- [ ] Speech with words after the Vosk upgrade; avatar face tracking after the MediaPipe upgrade (not covered here).

## 11-14: first release build

Full report: [PLAY_BUILD_REPORT_20261114.md](../launch/PLAY_BUILD_REPORT_20261114.md). Owner's key backup:
[PLAY_UPLOAD_KEY.md](../launch/PLAY_UPLOAD_KEY.md).

- [x] `play` flavour without the disguise icons, the accessibility screenshot service, all-files access and the
      privacy black screen (manifest overlay `app/src/play/` plus four hidden settings rows); FadCam's cloud was
      already gone (S19); LAN Remote stays (owner 10-17). The `default` debug build is unchanged.
- [x] App ID from one property (`joycreator.playApplicationId` in `gradle.properties`, now `cc.joycreator.app`,
      **owner's S1 still owed**: permanent once uploaded).
- [x] Upload key made outside the repository (`D:\JoyCreator-keys\`), signing reads passwords from git-ignored
      `local.properties` or `JOY_*` environment variables. **Owner's backup owed.**
- [x] First R8 release build: two duplicate-class fixes, keep rules, no renaming. Signed bundle 106 MB; phone
      download 145.2 MB (limit 200); 21 of 21 native libraries 16 KB aligned.
- [x] Installed beside the debug app on the Note 9; every wing smoke-tested ✅ (table in the report).
- [ ] **The upload bundle**: the 11-14 bundle is an old candidate; rebuild from today's `joy-creator` (the Smart
      Detection switch is now on it, see 12-05 above).
- [ ] Owner: S1 app ID, Play Console account, key backup, then the upload to a closed test.
- [ ] Not tested: Smart Detection on a live subject, speech with words, avatar face tracking, LAN Remote.

## Why it matters
Google Play rejects apps that look like stalkerware or misuse permissions. These FadCam-era parts must leave
the Play build (a full build can keep them for side-loading if the owner wants).

## 16 KB native-library alignment and app size (2026-11-13, launch-and-truth lane)

Play needs 16 KB aligned native libraries. Measured on the debug APK: 7 of 23 failed. A build-config fix (CMake linker flag, vosk-android 0.3.75, MediaPipe 0.10.26.1) built and **22 of 23 now pass**; the last, `libtask_vision_jni.so` from tensorflow-lite-task-vision 0.4.4, has no aligned release (options listed). Not yet installed or run on a phone: speech to text and avatar tracking need a try. Debug APK 172.1 MB against Play's 200 MB limit; no release build exists yet. Details: [launch_checks_20261113](../audits/launch_checks_20261113.md).

**Evening 11-13:** the last failing library is removed by switching Smart Detection to MediaPipe's detector (branch `claude/mediapipe-detector-20261113`, built, 21 of 21 libraries aligned). **Not merged: no device was attached to run Smart Detection, speech to text or face tracking after the library upgrades.** See section 4 of the audit.

**11-14, Note 9:** rebuilt on main (`claude/mediapipe-detector-20261114`), 21 of 21 libraries aligned, the detector loads through MediaPipe without error. Still owed (need a person, a dictated clip, the avatar room): detections on a live subject, speech to text after the Vosk upgrade, avatar face tracking. Section 5 of the audit.

## Done when
- [ ] A Play build variant without: the 30 disguise icons; the accessibility service used for screenshots;
      MANAGE_EXTERNAL_STORAGE; the privacy black screen; cloud and streaming.
- [ ] It builds, installs on the Note 9 beside the debug app, and every wing works.
- [ ] Uses the app ID from S1.

## Where it stands
Listed since 9-09 (old roadmap Lane 1, items 1.1–1.4; STATE §1 "must leave the Play build"); not started.
Needs a build the owner's watcher doesn't make. Reasons per item: [LAUNCH_STRATEGY.md](../LAUNCH_STRATEGY.md) §3, §5.

## What is left
- [ ] Add a `play` product flavour that leaves those parts out (manifest, resources, code paths).
- [ ] Build it under the build lock; install beside the debug app; smoke-test every wing.
- [x] Check storage still works without all-files access (the Joy Creator folder uses Android's picker, so it should).  **12-10 audit (TEXT-1):** every public-storage path in app code read against the Play build (no `MANAGE_EXTERNAL_STORAGE`, targetSdk 36). One real failure, fixed: Joybot's B-roll bucket listed a hand-filled Pictures/Joy Creator/assets folder (Android shows the app none of the files other apps put there) and wrote its `.broll_tags.json` there (Android refuses a non-picture file in Pictures). Now, without all-files access, the bucket also takes the Joy Creator folder's pictures and videos (LibraryMediaScan, off the main thread) and keeps its tags in the app's own storage (`BRollBucket.publicFolderOpen`). Fine as they are: free-space reads (StatFs on the primary volume: SettingsStatus, StorageInfoCache, Lobby, folder setup, share-in, watch); save-to-Downloads of the app's own files (FileOperationManager, RecordsDeletionService, WatchRecords, TrashManager: Download takes any file type the app makes); screen drawings in Documents/Joy Creator (the app's own files; drawings from before a reinstall are not readable without the access: that move to the folder is FILE-b); FadCam folder move and the fonts migration (skip themselves without the access). Not run on a Play build yet.
