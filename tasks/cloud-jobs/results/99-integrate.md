# Job 99 result: integrate (2026-12-03, fourth pass)

## Landed on this branch
- `cloud-job/06-studio-bookmarks-regions-flow`: Studio regions always show as bands; a half-made region survives scrubbing with a floating "End region here" chip; jump to marks. Failing-first recorded in its note; `run-draft.sh` ALL PASS.
- `cloud-job/20-next-from-audit`: Capture's Profiles row follows the launch hide list (nothing visible until the owner lists it). `run-launchdoors.sh` 6 pass, `run-ideas.sh` 1419 pass.
Both merged without conflicts; no names, emails or serials in the diffs.

## Skipped
- `cloud-job/19-rotation-fixes-47036521129`: same branch skipped before; root cause still unproven (partial fix only).
- `99-integrate-*` branches: not reviewed by rule.

## Checks
`:app:compileDefaultDebugJavaWithJavac` clean (run with `--no-configuration-cache`). `run-studio-all` 117 pass, 1 fail: `frame-parity` (runner has no numpy; environment, not the code).

## Phone checks owed (Note 9)
- Studio: drop a region start, scrub, tap "End region here"; bands show; check chip position vs the toolbar.
- Capture side menu: Profiles row hides once `capture_profiles` is on the hide list.

STATE.md rows added for both. Not pushed to `joy-creator` by me beyond the step below.
