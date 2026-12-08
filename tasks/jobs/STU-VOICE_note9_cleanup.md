# STU-VOICE · One-tap cached dialogue cleanup

Studio Voice audio review, November 21

Branch: `codex/audio-studio-voice`, based on `2644c7bca`. Review this branch as a unit. It includes the November 19 voice feature rebased onto the landed audio-cache race fix. The held AUD-BAKE timeline-coordinate change is independent.

The quiet-selection regression ran the production renderer against desktop FFmpeg. Before this change a second tap on the same 16-second quiet selection ran four FFmpeg analysis decodes again. Afterward the repeat used zero decodes and zero media probes, including after a process restart. Changing the trim, changing the source revision, damaging the receipt or providing no reliable revision forced fresh analysis. The first eight-second excerpt tested from the original rain demonstration produced processed audio and reused the same encoded file on a second request. These are cache and execution checks. Listening quality during speech and Note 9 power use remain open.

Run `python tools/jvm-harness/run-studio-voice-cache.py` with JDK 17+, FFmpeg and ffprobe on PATH. An optional first argument supplies a private recording with unprocessed rain during seconds 4–12. No recording is included in the repository.

The Android ARM64 debug build passed for implementation commit `5eb08c3dd` (Actions run `44875034688`). The downloaded APK matched the build commit, passed ZIP integrity checks and contained the expected model SHA-256. All five StudioVoiceRecipe JUnit tests also passed locally. This build has not been installed or auditioned on the Note 9.

## 12-08: FIXED, Note 9 proven (STU-VOICE fix session, Claude Opus 5.5)

**Cause, measured.** FFmpegKit 6.0's `arnndn` (RNNoise) reads stack memory it never sets: `dct()` sums 24 terms over
22-element arrays, and the network inputs are read the same way. Upstream FFmpeg later zeroed these. On the phone the
AAC encoder running in the same FFmpeg run leaves junk there, so the speech model sees garbage and only turns the
whole clip down. Proof on the Note 9 with one file (`voice_before`), pauses / voice / gap in dB:

| Run on the same file | Pauses | Voice | Gap |
|---|---|---|---|
| Input | -27.5 | -17.8 | 9.7 |
| arnndn to WAV, phone FFmpegKit and PC (identical to 4e-7) | -50.9 | -19.1 | 31.8 |
| Full production command (arnndn + AAC in one run), PC | -54.5 | -19.1 | 35.4 |
| Same command, phone | -39.1 | -28.5 | 10.5 |
| arnndn + AAC in one run, phone (bad on the PC decoder too) | -40.8 | -30.6 | 10.2 |
| Phone AAC encode of already-cleaned WAV (fine) | -51.0 | -19.1 | 31.9 |

The 12-06 padded model fixed only the network reads, not the `dct()` reads, which is why it still failed.

**Fix (`854657c41`).** Our own speech cleaner, `app/src/main/cpp/studio_voice_rnn.c` (a port of upstream's fixed
arnndn: every buffer zeroed, exact-length sums, its own FFT), runs between two FFmpeg passes:
pass 1 decodes, trims and resamples to raw floats in the cache; the native cleaner works on that file in place in
one-second chunks (cancel checked per chunk); pass 2 runs `afftdn`, removes the delays and encodes. No FFmpeg pass
contains `arnndn` any more. Same model file as before; bake version is now `studio-voice-v3` so no broken v1/v2 bake
is reused. Native output vs PC arnndn on the phone: max difference 5e-7 (133 dB under the signal), mono, stereo and
the gentle mix.

**Note 9, cloud debug build of `b1e4bcab7`** (the landed commit has identical Studio Voice code), test clip
`TEST_rain_voice_stereo.wav`: 23.6 s stereo, computer voice with computer-made rain, drops and fan at +5 dB (no one's
recording). Screens: `tasks/screens/stu-voice-native-20261208/`.

| Check | Result |
|---|---|
| Rain reduced: pauses / voice / gap / SI-SDR vs dry voice | ✅ input -29.7 / -20.7 / 8.9 / 6.5 dB; **phone bake -54.6 / -21.9 / 32.7 / 9.0 dB, the same as the PC reference to 0.1 dB** (sample difference 30 dB under the signal, two different AAC encoders) (`01_`, `02_`) |
| Speed | ✅ 23.6 s clip about 3 s; 18.5 s split piece 3.5 s; 3 min 8 s clip about 30 s (about 6x real time) |
| Heat | ✅ battery 33.3 °C at the start, 32.2-33.3 °C throughout, 32.3 °C at the end |
| Undo | ✅ one step "Undid: Studio Voice", original waveform back (`03_`) |
| Apply again after undo | ✅ cache hit, no progress dialog |
| Late trim (split at 5.075 s, clean the right piece) | ✅ same 23.57 s length, silent prefix, cleaned audio lag 0 samples against the source |
| Cancel mid-render (3 min clip, cancelled at 38 %, inside the cleaner stage) | ✅ clip keeps its original sound, undo count unchanged, no bake written, the 72 MB working file deleted (`04_`, `05_`) |
| Errors in the log | ✅ none (no UnsatisfiedLinkError, no crash) |
| Cloud `studio` suite (run 47967648717) | ✅ 175 passed, 0 failed |
| Switch away mid-render (Home at about 15 %, 50 s away, 3 min clip) | ✅ the render keeps going in the background, slower (81 % after 50 s; Android throttles background apps), finishes 4 s after coming back, applied as one undo step, no work file left, result scores the same (gap 32.7 dB) (`06_`, `07_`) |
| 5.1 clip (12 s, labelled 5.1: tones on FL/FR/LFE/BL/BR, rainy voice on the centre) | ✅ result is a 48 kHz 5.1 FLAC; FL, FR, LFE, BL, BR **sample-for-sample identical** to the source; centre rain gap 9.8 → 36.4 dB (`08_`) |
| Low storage | ✅ by test, not on the phone: the Note 9 has 222 GB free and is shared by six sessions, so filling it is not safe. The desktop harness (`run-studio-voice-cache.py`) now reports 8 MB free to the production renderer: it refuses before any work, leaves no work file or result behind, and the editor then shows "Could not clean this audio. The original is still available." The test fails when the space check is removed |
| Not tried | a real recording heard by a person |

Seen on the way (not this job): on this build a blank audio project drew no timeline until a black clip was added;
`945eca2d2` (STU-4) fixes that and was not in the tested build.

Superseded: branch `origin/claude/studio-voice-phone-fix-20261206` (padded model `c5a2a5563`): do not merge.

**Resume note (12-08).** Landed on `joy-creator`. Code: `StudioVoiceDenoiser.java`, `StudioVoiceRender.java`
(two passes), `StudioVoiceRecipe.java` (`prepareGraph` / `finishGraph`), `cpp/studio_voice_rnn.c` +
`studio_voice_jni.c`, CMake target `studio_voice`. Desktop harness stands the cleaner in with desktop `arnndn`
(`tools/jvm-harness/studio-voice/StudioVoiceDenoiser.java`). 12-08 later: switch-away and 5.1 passed on the Note 9, low storage passed in the harness (see the table). Owed: only the owner listening to his own noisy recording on the Note 20.

## 12-06 evening: Note 9 check (owed-checks session) (superseded by 12-08 above)

- ❌ **Still fails on the Note 9 with the padded model.** Combined test build (includes `c5a2a5563`): Blank audio project, TEST_rain_voice.wav, Clean › Studio Voice. The bake (`audio_baked/studio-voice-v2-*.m4a`, model `studio-voice-787eadcb….rnnn` 300278 bytes, so the padded model was used) measures quiet windows -38.9 dB, loud -26.6 dB, gap 12.3 dB: the same as the 12-05 fail (only quieter). The PC filters give a 44.6 dB gap. The unset-memory theory was not the whole cause. Not landed. Next: run the graph on the phone with FFmpegKit's own log (which filters really ran, arnndn output levels), or test `afftdn` alone on the phone.

## 12-05 first Note 9 try ("Phone sweep" session): the controls work, the cleanup does NOT

Build: cloud debug APK of `c5048bb75` (byte-identical to the app installed on the Note 9 that day). Throwaway
project; test sound made by the session (computer voice with computer-made rain, 15.1 s, 48 kHz mono, no one's
recording). Screens and sounds: `tasks/screens/phone-sweep-20261205/`.

| Check | Result |
|---|---|
| Audio drawer (hold the audio clip) > swipe the tab strip left > Clean > Studio Voice | PASS: renders in about 2 s, one undo step "Studio Voice", toast, waveform redraws (`01_`, `02_`) |
| Undo, then Studio Voice again | PASS: cache hit, 0.26 s |
| Saved in the project | PASS: clip points at `project://audio_baked/studio-voice-v1-248f506c...m4a`, keeps the original |
| Audio-only export | PASS: the file carries the processed sound (`03_`) |
| **Rain actually reduced** | **FAIL**: the whole clip just gets quieter |
| Cancel mid-render, backgrounding, 5.1, low storage, a real recording heard by a person | not tried |

**The fail in numbers** (`voice_before.m4a`, `voice_after_note9.m4a`, `voice_after_same_filters_on_PC.m4a`,
`06_voice_spectrograms.jpg`):

| | rain-only pauses | voice | gap between them | SI-SDR against the dry voice |
|---|---|---|---|---|
| Before | -26.8 dB | -17.5 dB | 9.3 dB | 2.9 dB |
| After, on the Note 9 | -36.3 dB | -26.5 dB | 9.8 dB | 1.9 dB |
| Same filters and model, PC ffmpeg 7.0.2, strong | -51.2 dB | -18.8 dB | 32.4 dB | 7.8 dB |
| Same, gentle | -38.6 dB | -18.6 dB | 20.0 dB | 8.2 dB |

**Repro:** Lobby > Project > Blank audio project > Add > Audio > pick a speech-over-rain WAV > (if the timeline is
blank, see STU-4 12-05) > hold the clip > Clean tab > Studio Voice > play, or export audio only and compare levels
in the pauses and under the words.
**Not diagnosed.** The same graph behaves on the PC, so the difference is on the phone side (the bundled FFmpegKit
min 6.0 arm64 is the first thing to test: which of `arnndn` / `afftdn` does what there, and the level change).
Small thing seen: the Clean tab offers "Revert to original" before anything has been processed.

## Earlier prototype evidence

**Android test build, November 19** · Branch `codex/note9-studio-voice-20261119`, based on `7c3e1f04d`.

## Use it

In Studio, open an audio clip, choose **Clean → Studio Voice** and keep editing after the render. For an embedded video soundtrack, use Studio’s Extract audio tool first. The same project-owned file feeds playback and export. **Undo** or **Clean → Revert** restores the original. Cancelling a render leaves the clip on its original source.

## What runs on the phone

- The app bundles a 297,646-byte speech-trained RNNoise model. It selects a stronger or gentler mix from up to 12 seconds of sampled audio. Relative room level, its variation and low-frequency energy inform the selection. The neural gains continue adapting during the render. For a long clip whose probes indicate clean audio, a low-rate full-span check looks for missed noise before offering to retain the original. These are scene heuristics, with no speaker recognition or dedicated dereverberation model.
- One worker renders off the UI thread. No neural inference runs during normal playback. Mono and stereo caches use AAC at 48 kHz and 192 kbps. For labeled 5.1 rear and 5.1 side, the engine cleans the center and renders lossless FLAC at the input rate so the other channels retain their samples. Other multichannel layouts keep their source and show an explanation. Existing mixer/export settings still govern the final delivery format.
- A fresh source handle is used for every pass over a picked file. The cache key includes source URI and revision metadata, trim, model and recipe version. Unknown provider revisions cause a fresh bake. Identical requests with known revisions reuse the project file. A probe checks channel count and duration before publication. A cancelled or failed operation never swaps the clip source. A 35 ms compensated filter delay, short preroll, tail flush and bounded-memory silence prefix preserve timeline coordinates.
- Relevant code lives in `StudioVoiceRecipe`, `StudioVoiceRender`, `AudioDrawerTabs`, and `FaditorEditorActivity.applyStudioVoice`. Model origin and digest ship in `app/src/main/assets/studio_voice/MODEL.txt`.

## Evidence

| Check | Result |
|---|---|
| User’s rain recording | All three stereo samples selected strong. The production filter graph plus AAC cache yielded **20.70 dB** of speech-level-matched quiet-window reduction, versus **20.69 dB** for CapCut Isolated voice on the same 380 windows. The original’s quietest 20% and strongest 25% define the comparison. This measures pauses. It does not isolate residual rain during speech or establish a listening preference. |
| Controlled noise during words | Synthetic dry speech plus background at +5 dB speech-to-noise ratio. On active 20 ms windows, gentle improved gain- and lag-aligned SI-SDR over the noisy input by **2.97 dB** for fan/hum, **3.25 dB** for traffic-like rumble and **4.90 dB** for clatter. An overlapping second voice scored **0.25 dB worse**. These are desktop runs of the same signal-processing settings. |
| Clean speech | Short 9.43-second dry fixture and 18.86-second dry narration selected original, including the full-span confirmation. The original path avoids re-encoding. |
| Stereo | Regression exercises equal-and-opposite channel polarity. Probe energy is measured across the channels before making the cleanup decision. |
| 5.1 | Desktop FFmpeg with the compiled production graph and final FLAC codec. At 48 kHz rear and 44.1 kHz side, a 1.2–3.8 second edit preserved all five bypass channels sample-for-sample and had the expected 3.8-second source-clock length. Center alignment within one sample. A 24-bit channel-ID test also preserved all five bypass channels exactly. |
| Build | Android ARM64 debug APK assembled. Five JUnit regression tests passed. The bundled ARM64 `libavfilter.so` contains the required filters. |
| Device and listening | No attached Note9 or configured emulator. Physical install, editor tap-through, cache hit after reopen, cancellation mid-render, export routing on device, long-clip energy/temperature and real-room blind listening remain open. |

## Next acceptance checks

Use a fresh test project on a Note9 with the same signing identity as its current installation. Time the first render, repeat the same edit, scrub and export, then undo and reopen. Include a late trim, backgrounding or cancelling mid-render, low storage, and 5.1 center dialogue with identifying signals on every surround channel. Listen blind at matched level on rain under speech, quiet word endings, overlapping voices, traffic, music and reflective rooms. Rate speech quality, background quality and overall preference separately. Competing speakers and long room reflections need separate evaluation before extending the product claim.

Verified Note9 package: `com.fadcam.beta` 4.0.0-beta9, APK Signature Scheme v2, ARM64. APK SHA-256 `38b5afda3b19b30cc7a275a396735300d9ea6d0772f4ca090fc081d2f17a8a58`. Explorer copy: `scratchpad/voice-cleanup-review/JoyCreator-Studio-Voice-Note9.apk`.
