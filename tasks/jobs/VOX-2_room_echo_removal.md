# VOX-2: Remove room echo

**Milestone:** M1  ·  **State:** 🟡 built, owner not listened  ·  **Owner:** voice studio (side session of the orchestrator, Claude Opus 5.5)  ·  **Checked:** 2026-12-17 against `0e80979b3`

## Why it matters (for the user)
The owner records in a small bare room: his voice comes back off the walls (early reflections and a ring), so it sounds
far away and hollow even after the noise is gone. He picked echo removal as a priority (12-17). The bake-off found that
UVR DeEcho and Reverb HQ did nothing; xlance MSR dereverb works on the stress clip but is 913 MB, PC-only.

## Done when
- [x] Classical WPE (no model) and small cleanly licensed speech-dereverb models rendered on both test files, level-matched, tail measured.
- [x] The best phone-fit one runs in the app as "Remove room echo" under Clean up: hover label, hold card (what, when, can't fix, steps), honest about limits.
- [x] In Do it all only if it measurably helps without hurting the voice.
- [x] Note 9 timing through the queue (the Note 9 is off adb until the owner plugs it in: emulator meanwhile); emulator screenshots.
- [x] STATE.md row (or the VOX-1 row extended), POINTS subtracted, roadmap row.

## Where it stands
Built 12-17 (STATE row `studio.voice-echo`). Left: VOX-2d, the owner listens on his own recordings.
- Chosen chain: DeepFilterNet3 (with its post-filter) then LocalVQE v1.2 as a gain mask on the 48 kHz voice (`audio/RoomEcho`).
  Stress clip echo 40-100 ms after words -10.0 -> -13.0 dB; owner's room only a little drier (its echo is mostly early reflections).
- WPE (nara_wpe, no model) gave 0.3-0.9 dB: not worth a button. Other models and why they were rejected: `C:\Temp\voice-bakeoff\vox2\MODELS.md`;
  measurements `vox2\README.md`; listening files `26-dfn3-then-localvqe-echo.wav` (room) and `stress\26-...` (both level-matched).
- Note 9: 60 s in 13.2 s, +339 MB. The first build took +2.7 GB: the exported model's S4D layer is now a doubling scan (was a
  1613-tap grouped conv) and the alignment attention runs on the first 80 frames only (exact with the silent reference).
  Export script: `vox2\scripts\export_localvqe_lean.py`. Test files and measuring tools: `C:\Temp\voice-bakeoff\` (outside the repo; owner media never committed).

- 12-17 owner bar: chain 24 (PC dereverb) "excellent!", 23 "not bad". Scored against 24 by band-level profile
  (`vox2/scripts/dist24.py`, files aligned first: the bake-off renders sit 5-10 ms apart); the full mask overshot
  (drier, duller), so `RoomEcho.STRENGTH 0.8 / HIGH 0.15` (mask^alpha) now lands within 0.5 dB of 24. Listening:
  `28-app-do-it-all-with-echo.wav`. If his ear still says 28 is far from 24, the fallbacks (downloadable big model,
  PC through BOT-6) are scoped in the notes folder, not built.

## Files and traps
- `RoomEcho` chunks must start on the model's 256-sample grid (a half-hop offset changed the answer); 5 s chunks + 2 s warm-up.
- Keep ONNX Runtime's memory arena on: without it the model ran 2.5x slower.
- Builds on VOX-1: `audio/VoiceCleanChains`, `VoiceCleanBake`, `BakedAudioCache`, `tools/sound/SoundEffectsTab`, `strings_vox1.xml`.
- Downloads: own folder per download under `C:\Temp\voice-bakeoff\downloads\`, fresh venv, Python with `-I`, nothing in git (models that ship go in assets with their licence).
