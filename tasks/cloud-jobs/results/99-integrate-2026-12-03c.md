# Job 99 result (2026-12-03, fifth pass)

## Landed (job 20 runs, each a different feature; one run per feature)
- `-47132366454` loud moments become Marks. `run-loudmoments.sh` 13 pass.
- `-47133779579` Joybot "done" checked per item. `run-ideas.sh` 1422 pass.
- `-47164163397` Studio Move tab for sprites, sound, PiP. `run-timemove.sh` 11 pass.
- `-47164173784` per-step model routing. `run-steprouter.sh` 15 pass.
- `-47164218072` AI-app launch buttons. `run-aiapps.sh` 29 pass.
- `-47165528817` Records dead "coming soon" rows removed. `run-no-dead-ends.sh` pass.
- `-47165768996` JoyBrush zoom readout. Core `:core:jvmTest` pass.
- `-47165855344` before/after pictures on result cards. `run-beforeafter.sh` pass.
- `-47168059363` symmetry-line move is one Undo step. `GuideHistoryTest` pass in `joybrush-android`.

Conflicts were only in shared notes (each run's result note, audit, STATE, BOT-4 card). I kept ours and saved each run's own note as `results/20-next-from-audit-<run>.md`. STATE rows were rewritten by me.
One fix of mine: two merges added hard-coded English (AI-app dialogs, before/after labels); moved to `strings_ai_apps_beforeafter.xml`, english-lint is clean again.

## Skipped
- Duplicate runs of a feature already landed: scrubber `-47164184234`, `-47164206527`, `-47164228773`; routing `-47164196223`; before/after `-47165909694`, `-47166131936`, `-47166345412`; symmetry `-47167592379`.
- `-47165900921` sprite keys: `SpriteKeys.java` already exists here (real conflict, two different versions).
- `-47164163397` aside, none of the older `19-rotation-fixes` / `99-integrate-*` branches (root cause unproven / other integrators).

## Checks
`:app:compileDefaultDebugJavaWithJavac` clean (after the fix). `run-studio-all`: 116 pass, 2 fail at first: `english-lint` (fixed, now ok) and `frame-parity` (runner has no numpy, environment).

## Phone checks owed (Note 9)
Marks from loud sound; Move tab on a sprite/sound/PiP clip (one Undo); model routing settings; AI-app buttons in Joybot chat; Records menu without dead rows; pinch zoom readout; before/after strip on a Joybot card; drag the symmetry line then Undo.
