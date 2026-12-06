# STU-VOICE · One-tap cached dialogue cleanup

Studio Voice audio review, November 21

Branch: `codex/audio-studio-voice`, based on `2644c7bca`. Review this branch as a unit. It includes the November 19 voice feature rebased onto the landed audio-cache race fix. The held AUD-BAKE timeline-coordinate change is independent.

The quiet-selection regression ran the production renderer against desktop FFmpeg. Before this change a second tap on the same 16-second quiet selection ran four FFmpeg analysis decodes again. Afterward the repeat used zero decodes and zero media probes, including after a process restart. Changing the trim, changing the source revision, damaging the receipt or providing no reliable revision forced fresh analysis. The first eight-second excerpt tested from the original rain demonstration produced processed audio and reused the same encoded file on a second request. These are cache and execution checks. Listening quality during speech and Note 9 power use remain open.

Run `python tools/jvm-harness/run-studio-voice-cache.py` with JDK 17+, FFmpeg and ffprobe on PATH. An optional first argument supplies a private recording with unprocessed rain during seconds 4–12. No recording is included in the repository.

The Android ARM64 debug build passed for implementation commit `5eb08c3dd` (Actions run `44875034688`). The downloaded APK matched the build commit, passed ZIP integrity checks and contained the expected model SHA-256. All five StudioVoiceRecipe JUnit tests also passed locally. This build has not been installed or auditioned on the Note 9.

## 12-06 RESUME NOTE: cause found and fixed; Note 9 check still owed

**Why the phone only got quieter:** FFmpeg's `arnndn` (6.0 to 7.1; fixed upstream later with a memset) reads its
noise and denoise GRU inputs 4 values at a time, but they hold 90 and 114 values, so it reads 2 unset stack floats
each time. Their weights are 0, which cancels them on a PC; on the Note 9 (FFmpegKit 6.0, arm64) they can be NaN,
and NaN x 0 = NaN freezes the gains, so the whole clip is just turned down.

**Fix (branch `claude/studio-voice-phone-fix-20261206`, NOT landed yet):** ship the same model with 2 silent VAD
neurons (`assets/studio_voice/sh-pad4.rnnn`, made by `tools/studio-voice/pad_rnnn_model.py`), so the inputs are 92
and 116 and nothing unset is read. Cache version bumped to `studio-voice-v2` (no old unclean bake reused). JUnit
guard `shippedModelNeverMakesArnndnReadUnsetInputs` (6/6 StudioVoiceRecipeTest pass locally).

**Proof so far (PC only):** padded vs original model on PC ffmpeg 6.1: same output (max difference 1.8e-7). An FFmpeg
6.0 build that fills the unset memory with NaN reproduces the phone: old model gap between rain pauses and voice
9 -> 11 dB (only quieter), padded model 9 -> 41 dB (rain removed). Cloud debug APK built: run `47709121119` (success);
Studio test suite run `47709133917` was still running when the session stopped (check its result).

**Owed next:** install that APK on the Note 9, run the 12-05 repro on `tasks/screens/phone-sweep-20261205/voice_before.m4a`,
measure pauses vs voice (expect pauses near -50 to -60 dB, voice near -19). If it passes, land on `joy-creator`.
Then the old open items: cancel mid-render, a listening test on real rain.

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
