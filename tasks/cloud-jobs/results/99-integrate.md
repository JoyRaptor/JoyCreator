# Job 99 result: integrate (2026-12-03, fifth pass)

## Landed on this branch
- `cloud-job/06-studio-bookmarks-regions-flow`: Studio regions always show as bands on the ruler; a half-made region survives scrubbing and closing the marks popup, with a floating "End region here" chip (cancel, jump to previous/next mark). Clean merge. Failing-first recorded in its note; `run-draft.sh` ALL PASS.
- Earlier passes were already here.

## Skipped
- `cloud-job/19-rotation-fixes`: root cause still unproven (unchanged).
- `99-integrate-*` branches: not jobs.

## Checks
`:app:compileDefaultDebugJavaWithJavac` clean after the merge. Passing: run-draft, undo (90), undosteps (22), english-lint, undo-lint. No real names/emails/serials in the diff.

## Phone checks owed (Note 9)
- Drop a start flag, scrub, tap "End region here"; band shows; export the region. Check the chip's position (150dp bottom margin may overlap the toolbar) and its look.
- The old Windows-only `markers/run.ps1` (68 checks) was not re-run.

## Push
I did not push `joy-creator` (the instructions for this run said not to push). The workflow pushes this branch.
