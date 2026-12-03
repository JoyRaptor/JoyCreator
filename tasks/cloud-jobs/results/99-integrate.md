# Job 99 result: integrate (2026-12-03)

## Landed (passed compile and their tests)
- `cloud-job/05-studio-export-range`: Studio export range choices (playhead to end, start to playhead, region, custom). 22 checks green; failed-first recorded.
- `cloud-job/04-screen-capture-camera-landscape`: screen recording follows the screen orientation, bubble rotates, consent reused where Android allows. Test green; failed-first recorded.
- `cloud-job/18-rotation-sweep-notes`: the emulator rotation sweep script only (no app change). Not yet run; no rotation report exists.

## Skipped
- `cloud-job/19-rotation-fixes`: its own note says the root cause is not found or proven, and its test only checks arithmetic. Unproven change to MainActivity, so not landed. Run job 18's sweep first, then redo it.
- All `claude/*`, `codex/*`, `backup/*` and similar branches are not cloud jobs and were left alone.

## Checks run on the merged result
`:app:compileDefaultDebugJavaWithJavac` exit 0; `run-exportrange.sh`, `run-recording-geometry.sh`, `run-topbar.sh`, `run-undosteps.sh` all pass.

## Phone checks owed (Note 9)
- Export "playhead to end" mid-project; file length must match the sheet's line.
- Front camera sideways, record twice; face not stretched, consent at most once (older Android).

## Next
Dispatch `emulator.yml` with `script=rotate_sweep`, `profiles=both` on the landed code.
