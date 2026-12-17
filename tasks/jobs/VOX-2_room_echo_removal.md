# VOX-2: Remove room echo

**Milestone:** M1  ·  **State:** 🔨  ·  **Owner:** voice studio (side session of the orchestrator, Claude Opus 5.5)  ·  **Checked:** 2026-12-17 against `92062a420`

## Why it matters (for the user)
The owner records in a small bare room: his voice comes back off the walls (early reflections and a ring), so it sounds
far away and hollow even after the noise is gone. He picked echo removal as a priority (12-17). The bake-off found that
UVR DeEcho and Reverb HQ did nothing; xlance MSR dereverb works on the stress clip but is 913 MB, PC-only.

## Done when
- [ ] Classical WPE (no model) and small cleanly licensed speech-dereverb models rendered on both test files, level-matched, tail measured.
- [ ] The best phone-fit one runs in the app as "Remove room echo" under Clean up: hover label, hold card (what, when, can't fix, steps), honest about limits.
- [ ] In Do it all only if it measurably helps without hurting the voice.
- [ ] Note 9 timing through the queue (the Note 9 is off adb until the owner plugs it in: emulator meanwhile); emulator screenshots.
- [ ] STATE.md row (or the VOX-1 row extended), POINTS subtracted, roadmap row.

## Where it stands
Claimed 12-17. Test files and measuring tools: `C:\Temp\voice-bakeoff\` (outside the repo; owner media never committed).

## Files and traps
- Builds on VOX-1: `audio/VoiceCleanChains`, `VoiceCleanBake`, `BakedAudioCache`, `tools/sound/SoundEffectsTab`, `strings_vox1.xml`.
- Downloads: own folder per download under `C:\Temp\voice-bakeoff\downloads\`, fresh venv, Python with `-I`, nothing in git (models that ship go in assets with their licence).
