# Job 99 result: integrate (2026-12-03)

## Landed (passed compile and their tests)
- `cloud-job/05-studio-export-range`: Studio export range choices (playhead to end, start to playhead, region, custom). 22 checks green; failed-first recorded.
- `cloud-job/04-screen-capture-camera-landscape`: screen recording follows the screen orientation, bubble rotates, consent reused where Android allows. Test green; failed-first recorded.
- `cloud-job/18-rotation-sweep-notes`: the emulator rotation sweep script only (no app change). Not yet run; no rotation report exists.
- `cloud-job/14-library-previews-everything`: audio waveform tiles and font-name tiles in the Library. Host test passes. Caveat: its failing-first output was not kept (the test could not compile before; stated in its note). Eviction rule is tested but not yet called.
- `cloud-job/15-studio-gif-clips`: GIF decoder/encoder/timing engine only; not wired into the app. 38 checks green; failing-first recorded.
- `cloud-job/16-joybrush-gif-import`: GIF to sprite-sheet reader in the JoyBrush core, not wired into the app. Core tests green; failing-first recorded.

## Skipped
- `cloud-job/19-rotation-fixes`: its own note says the root cause is not found or proven, and its test only checks arithmetic. Unproven change to MainActivity, so not landed. Run job 18's sweep first, then redo it.
- All `claude/*`, `codex/*`, `backup/*` and similar branches are not cloud jobs and were left alone.

## Checks run on the merged result
`:app:compileDefaultDebugJavaWithJavac` exit 0; `run-exportrange.sh`, `run-recording-geometry.sh`, `run-topbar.sh`, `run-undosteps.sh` all pass. After 14-16: compile ok, `tools/library-tests/run.sh`, `run-gif.sh` (38), `run-sequence.sh` (50), `run-sprite.sh`, and `./gradlew -p joybrush :core:jvmTest :core:jvmJar` all pass.

## Phone checks owed (Note 9)
- Export "playhead to end" mid-project; file length must match the sheet's line.
- Front camera sideways, record twice; face not stretched, consent at most once (older Android).
- Library with an audio file and a font: waveform sweeps smoothly, font name fits, no new files.
- GIF engines (15, 16) are not reachable in the app yet: nothing to check until wired.

## Next
Dispatch `emulator.yml` with `script=rotate_sweep`, `profiles=both` on the landed code.
