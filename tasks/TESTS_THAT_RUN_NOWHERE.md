# Tests that run nowhere

Written 2026-12-29. These checks are in the repository, but no machine runs them by itself: only a person or a helper who
thinks of it does. A green cloud run says nothing about them. Nothing here is mended yet; the last column says what it would take.

What a listed test leaves out while it runs is in `tools/jvm-harness/not-run.txt`; the rows marked "NEVER runs" there are here too.

## Parts of listed tests

| What | Why it runs nowhere | What it needs |
|---|---|---|
| `DeepFilterNetTest.java`: our background-noise clean-up against the reference render | Nothing sets `DFN_REF_IN` and `DFN_REF_OUT`; the reference sound is not in the repository | A short sound we may publish, rendered once by the original program, kept as a test file |
| `RoomEchoTest.java`: our room-echo clean-up against the reference render | Nothing sets `ECHO_IN16`, `ECHO_CLEAN48` and `ECHO_REF`; the sounds are not in the repository | The same, three files |
| `VoiceAwkwardTest.java`: the half with spoken words | Nothing sets `SPEECH`. The half without words runs since 12-29 (`run-voicepreview.sh`) | A recording of a person talking that we may publish |
| `VoiceWindTest`: "Windy outside" on a spoken voice | It borrows Windows' own voice, and the cloud machine is Linux. It does run on a Windows PC | The same recording, given as `JC_SPEECH_WAV` (24 s or more) |
| `VoiceLongTest`: a two-hour recording | Too slow for the cloud's time limit; ten minutes of it do run | Two hours of a PC now and then: `JC_XMX=256m`, then `run-voicepreview.py VoiceLongTest` |
| `VoiceEdgesTest`: pieces cut from the middle of a clip, only on a PC with FFmpeg 9.1 | That FFmpeg never finishes such a sound (`tasks/audits/FFMPEG_REPLACEMENT_PLAN.md`, section 6). The app carries 6.0 | FFmpeg 7 or 8 on that PC. The cloud's is older and should run it; not seen yet |
| `CaptionFitTest.java`: fitting switched off, and an old project's setting taken over | The test only printed PASS for these two and checked nothing; the lines were taken out on 12-29 | Two real tests, one of the caller, one of the project reader |
| `AbrRealFilesTest.kt`: 4 tests of real Photoshop brush files | The brush files are not in the repository | Brush files we may publish, or a PC where `JOYBRUSH_TESTDATA` names a folder of them |
| `run-frame-parity.sh`: the comparison with a real phone | It needs a film, a time and a phone. Its planted faults do run | A phone at the PC |

## Whole suites that run only when somebody asks

| What | Why | What it needs |
|---|---|---|
| `jb-core`, `jb-androidkit`, `jb-android`: JoyBrush's own tests | `studio-tests.yml` asks only for studio, joybot and joyfolder | A cloud run that starts by itself when `joybrush/` changes |
| `jb-gl`: JoyBrush's shader checks | The same | The same |
| The app's own unit tests, `app/src/test` (12 files) | No workflow and no suite of `run-tests.sh` starts them | The patch is written, not tried on GitHub: `tasks/jobs/app-unit-tests-on-github.patch` |
| About 105 of the test classes for a phone in `app/src/androidTest`: the services, looks, exports, the FFmpeg plan, the settings, some of the hover widget | The emulator runs take the Avatar, motion blur and nine hover widget classes by name; no workflow names the others (counted by class name) | A look at which of them an emulator can run, then a list for a night run |
| `run-joybot-bench.sh`: how fast Joybot searches | It measures time, and on a busy machine that says nothing; left off on purpose | Nothing; run it by hand on a quiet PC |

## Single checks on no list

| What | Why | What it needs |
|---|---|---|
| `tools/jvm-harness/r4_title_pixels.py`: a title's pixels in the export's picture | It needs a graphics library (EGL), which this PC does not have. Not run on 12-29, so its result is not known | A try on the cloud machine, then a line in `run-exportgates.sh` |
| 15 JoyBrush shader checks in `joybrush/tools/`, among them `watercolour_check`, `tile_wc_seam_check`, `region_gpu_check`, `stamp_pass_check`, `oil_heap_check`, `material_gpu_check`, `recorded_compose_check`, `tight_circle_check` and seven `media_*` checks | `gl_checks.js` runs only the checks named in it | A run of each; the green ones go into `gl_checks.js` |
| 14 files `tools/avatarlab/al-breaktest*.js`: attempts to break the Avatar pilot | A person loads them by hand in the pilot's page | A small starter that opens the page in a browser without a window and reads the result |
| `joybrush/lab/media/js/tests.js` | It runs in the lab's page | The same starter |
| Tests of our PC scripts: `tools/disk-care.test.ps1`, `phone-delete-guard.test.ps1`, `phone-queue-add.test.ps1`, `phone-queue/run-queue.lock.test.ps1`, `phone-queue/run-queue.steady.test.ps1`, `phone-queue/adbshim/test-shim.ps1`, `cloud/test-emu-classes.ps1` | They are for Windows, and every cloud machine we use is Linux | A Windows cloud run, or a habit: run them when one of those scripts changes |

Tried on the Surface on 12-29: `phone-delete-guard`, `phone-queue-add`, `test-shim` and `test-emu-classes` pass. `disk-care.test.ps1` ends
with 121 passed and 9 failed: there disk-care keeps old work copies that it should clear ("git could not compare it with the
server"). It keeps too much, not too little. Whether that is the script or the Surface's git is not looked into. The two `run-queue`
tests were not tried.

## Why nobody noticed

`tools/check_test_lists.py` sees starters only (`run-*.sh`). A test file that has no starter at all is not seen by anything.
