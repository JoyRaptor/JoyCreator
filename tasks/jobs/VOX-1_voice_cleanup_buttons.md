# VOX-1: Better voice clean-up, with buttons a non-sound-engineer understands

**Milestone:** M1  ·  **State:** 🔨  ·  **Owner:** voice studio (side session of the orchestrator, Claude Opus 5.5)  ·  **Checked:** 2026-12-17 against `d6ba9fb54`

## Why it matters (for the user)
The owner records in a ringy room and on cheap mics. The old Studio Voice only knocked the background down a little and dulled
the voice; "Fix audio" brought the background back up. He wants a cleaner voice, and buttons named by the problem they fix,
so anyone knows when to use which one (owner, 12-17: "every button the user who is not a sound engineer should have a good idea
of when and why to use one over the other").

## Done when
- [ ] DeepFilterNet3 (MIT/Apache, ONNX) runs on the phone as "Remove background noise", in time with the source (no shift).
- [ ] "Cut hum & room ring" finds mains hum and the room's ringing note in the clip and notches them out.
- [ ] "Make it sound like a good mic" (the bake-off's mic polish) and "Do it all" (noise, then hum/ring, then mic, then even loudness).
- [ ] The old Studio Voice, Reduce noise and Fix audio stay selectable under "Older".
- [ ] Every button: a hover label, a long-press explainer (what it does, when to use it, what it cannot fix, which steps it runs), an icon.
- [ ] Joybot help answers the same questions.
- [ ] Note 9 timing measured (DeepFilterNet3 and UVR DeNoise-Lite) through the phone queue; screenshots of the buttons and explainers.
- [ ] STATE.md row added (proof level + help mapping).

## Where it stands
Bake-off done 12-17 (outside the repo: `C:\Temp\voice-bakeoff\README.md`, notes `voice-bakeoff-20261217.md` in the orchestrator's
notes folder). DeepFilterNet3 cut the owner's room floor from -52.7 to -77 dB with the voice kept; Studio Voice -60. A Python
re-implementation of DeepFilterNet's frame maths matches the official desktop program to 53 dB, so the Java port is checked against it.

## What is left
- [ ] Engine: ONNX Runtime Android + Java port of libDF's STFT/features/deep filter (`audio/DeepFilterNet.java`).
- [ ] Bake chains: dfn, dehum, mic, all (`BakedAudioCache`).
- [ ] Clean-up row by situation + Older row; explainers; icons; HelpBook topics.
- [ ] JVM test of the DSP against the reference; cloud build; Note 9 queue timing and screenshots.
- [ ] Licence list for the UVR DeNoise models (who trained them, where to reach them; nobody contacted).

## Specs, handoffs and evidence
- Bake-off README: `C:\Temp\voice-bakeoff\README.md` (outside the repo; renders are owner media, never committed).

## Files and traps
- `ui/faditor/audio/BakedAudioCache.java`, `tools/sound/SoundEffectsTab.java`, `tools/sound/SoundEffectCatalog.java`,
  `ai/joybot/HelpBook.java`, `res/values/strings_aud1.xml`, `app/build.gradle.kts` (ONNX Runtime), `assets/deepfilternet3/`.
- AUD-1 sound drawer was claimed 12-10 by the Studio STU worker; that worker is idle. Keep the old entries' keys so saved projects still open.
- ONNX Runtime adds ~15 MB to the arm64 APK (36 MB uncompressed .so).
