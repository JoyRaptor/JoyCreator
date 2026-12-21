# VOX-1: Better voice clean-up, with buttons a non-sound-engineer understands

**Milestone:** M1  ·  **State:** ✅ built, Note 9 timed, owner listened 12-17 ("not bad"; with PC dereverb "excellent!": the bar for VOX-2)  ·  **Owner:** voice studio (side session of the orchestrator, Claude Opus 5.5)  ·  **Checked:** 2026-12-17 against `d6ba9fb54`

## Why it matters (for the user)
The owner records in a ringy room and on cheap mics. The old Studio Voice only knocked the background down a little and dulled
the voice; "Fix audio" brought the background back up. He wants a cleaner voice, and buttons named by the problem they fix,
so anyone knows when to use which one (owner, 12-17: "every button the user who is not a sound engineer should have a good idea
of when and why to use one over the other").

## Done when
- [x] DeepFilterNet3 (MIT/Apache, ONNX) runs on the phone as "Remove background noise", in time with the source (no shift).
- [x] "Cut hum & room ring" finds mains hum and the room's ringing note in the clip and notches them out.
- [x] "Make it sound like a good mic" (the bake-off's mic polish) and "Do it all" (noise, then hum/ring, then mic, then even loudness).
- [x] The old Studio Voice, Reduce noise and Fix audio stay selectable under "Older".
- [x] Every button: a hover label, a long-press explainer (what it does, when to use it, what it cannot fix, which steps it runs), an icon.
- [x] Joybot help answers the same questions.
- [x] Note 9 timing measured (DeepFilterNet3 and UVR DeNoise-Lite) through the phone queue; screenshots of the buttons and explainers.
- [x] STATE.md row added (proof level + help mapping).

## Where it stands
Bake-off done 12-17 (outside the repo: `C:\Temp\voice-bakeoff\README.md`, notes `voice-bakeoff-20261217.md` in the orchestrator's
notes folder). DeepFilterNet3 cut the owner's room floor from -52.7 to -77 dB with the voice kept; Studio Voice -60. A Python
re-implementation of DeepFilterNet's frame maths matches the official desktop program to 53 dB, so the Java port is checked against it.

## Result (12-17, `claude/vox1-voice-cleanup`, landed on joy-creator)
- Note 9 queue `vox1-bench`: DeepFilterNet3 cleans 60 s in 10.6 s (4 threads) / 14.0 s (1); bakes on 30 s: noise 6.6 s,
  hum & ring 1.2 s, mic 0.9 s, do it all 10.3 s, all OK and in time; no crash; 31 °C. UVR DeNoise-Lite network: 13.4 s / 38.7 s per 60 s.
- Tests: `run-deepfilternet.sh` 17/17, `run-sounddrawer.sh` 48/48, `run-ideas.sh` 2170/0, `run-cleanalign.py` 32/32, `run-bakedparse.sh` all pass.
- Emulator walk `vox1_buttons.sh` (buttons, explainers, Older section screenshots).
- UVR DeNoise / DeNoise-Lite: trained by "FoxJoy" (UVR's catalogue); no licence stated, UVR's MIT covers its code only, so
  not shippable as is. No public contact for FoxJoy; reachable: UVR maintainers (Anjok07/ultimatevocalremovergui issues,
  where #2459 already asks this for FoxJoy's DeEcho model, unanswered). Nobody contacted. Details:
  `C:\Temp\voice-bakeoff\downloads\denoise-lite-onnx\LICENCE-CONTACTS.md` (outside the repo).
- UniverSR (bandwidth restore): ~95 s per 4 s on the PC, so PC-only; not in the app.

## What is left
- [x] Engine: ONNX Runtime Android + Java port of libDF's STFT/features/deep filter (`audio/DeepFilterNet.java`).
- [x] Bake chains: dfn, dehum, mic, all (`BakedAudioCache`).
- [x] Clean-up row by situation + Older row; explainers; icons; HelpBook topics.
- [x] JVM test of the DSP against the reference; cloud build; Note 9 queue timing and screenshots.
- [x] Licence list for the UVR DeNoise models (who trained them, where to reach them; nobody contacted).

- [x] **VOX-1f (owner bug 12-21, Note 20):** Remove noise on a 54-minute screen recording ran DeepFilterNet for
      9 min 20 s, saved AAC for 4 min 48 s, then failed "no valid file": the sound track ends at 3201 s, the clip at
      3220.4 s, and `validAudio` refused anything shorter than the clip minus 500 ms. Fix: `spanTrim` pads with
      silence to the clip's end (`apad=whole_dur`), a short bake is kept and logged with both lengths, the toast
      reads in plain words (`plainVoiceError`), the AAC step logs its time. Same run: 94 auto-saves queued up to 60
      Joy folder mirrors (5-73 s each); now at most one waits per project (`StudioMirror.QUEUED`), the per-run cost
      is row JF-MIR. Proof: CleanAudioAlignTest 40/0 (fails 4 on the old code), Studio suite 405/0 (cloud 50874986426). The emulator cannot run the app's FFmpeg (arm64 SIGILL under translation, x86_64 FFmpeg will not start), so `VoiceCleanShortTrackTest` is a phone test, queued as 1243 (old build) and 1244 (fix). Owner retry left.
- [ ] Cards and preview before Apply: [VOX-3](VOX-3_effect_cards_and_preview.md).

## Specs, handoffs and evidence
- Bake-off README: `C:\Temp\voice-bakeoff\README.md` (outside the repo; renders are owner media, never committed).

## Files and traps
- `ui/faditor/audio/BakedAudioCache.java`, `tools/sound/SoundEffectsTab.java`, `tools/sound/SoundEffectCatalog.java`,
  `ai/joybot/HelpBook.java`, `res/values/strings_aud1.xml`, `app/build.gradle.kts` (ONNX Runtime), `assets/deepfilternet3/`.
- AUD-1 sound drawer was claimed 12-10 by the Studio STU worker; that worker is idle. Keep the old entries' keys so saved projects still open.
- ONNX Runtime adds ~15 MB to the arm64 APK (36 MB uncompressed .so).
