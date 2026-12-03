# Job 99 result: integrate (2026-12-03, fourth pass)

## Landed on this branch
- `cloud-job/11-avatar-arrange-rows`: Avatar part cards: drawing in front / behind / half, masks, carried by, usual look and change a look's picture, Mirror. 45 checks (`run-avatar-partops.sh`). Clean merge.
- `cloud-job/12-avatar-motion-perform-rows`: Avatar Colour sets card (PARITY row 14). 29 checks (`run-avatar-tone.sh`); failing-first output is in `12-fail-first.txt`.
  Two conflicts, resolved: both jobs claimed picker request code 51 in `AvatarRoomActivity` (colour sets now use 52, so neither picker steals the other's result) and both added a suite name to `run-studio-all.sh` (kept both).
- Earlier passes (01-05, 07, 08, 09, 10, 13-18) were already here.

## Skipped
- `cloud-job/19-rotation-fixes`: root cause still unproven (unchanged).
- `99-integrate-*` branches: not jobs.

## Checks
`:app:compileDefaultDebugJavaWithJavac` clean after both merges (gradle run with `--no-configuration-cache`). Suites passing: partops 45, tone 29, limbs 54, lids 21, look, stack 13, edit 29, format 81, solve 54, english-lint, undo-lint.
Not re-run this pass: the full `run-studio-all` (`frame-parity` needs `numpy`, absent on the runner).

## Phone checks owed (Note 9)
- Part cards: front/behind/half, masks, carried by, change its picture, Mirror.
- Colour sets: card opens, From a picture, See it on the stage, a set's button in Perform; also check that both pickers (Change its picture, From a picture) return to the right place.
