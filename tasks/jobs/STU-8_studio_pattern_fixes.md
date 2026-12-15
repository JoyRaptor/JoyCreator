# STU-8: Studio's repeating bugs fixed at the root

**Milestone:** M3  ·  **State:** 🔨  ·  **Owner:** Studio pattern review session (`claude/studio-patterns-9bd7ed`)  ·  **Checked:** 2026-12-15 against `34fcd22c8`

## Why it matters (for the user)
The same kinds of Studio bug keep coming back: stale settings on a newly tapped object, pause that does not stop,
cuts and trims that keep the wrong side, preview and export disagreeing. They share four causes. Fixing the causes
stops the next twenty reports, not only the last ten.

## Done when
- [ ] Every row STU-8a to STU-8x in [POINTS](../POINTS.md) is closed with its proof.
- [ ] The owner's 31 Studio items in [the review](../studio/STUDIO_PATTERN_REVIEW_20261215.md) section 1 are each
      fixed and seen on a phone, or named as waiting on him.
- [ ] STATE.md rows for what changed for the user (cut/trim of PiP and sound, frame step, export report).

## Where it stands
2026-12-15, first batch landed (see [the review](../studio/STUDIO_PATTERN_REVIEW_20261215.md) section 6 for the
table): three root fixes by the lead (C-1 cut and trim, C-2 lane rule, A-1 the "edited" pulse) and five small fixes
by helpers (cut line, reorder tiles, "could not read your project", the steps after 100%, the TextLab flash, partly).
Each has a test that failed on the old code first; the Studio suites and a full compile ran on the cloud.
**Nothing here has been seen on a phone yet.** 18 of the owner's 31 Studio items are now built and waiting for a
phone look, 6 are partly fixed, 7 are open.

The 12-13 spot fixes (`74be638c6`, `d637db279`, `397360013`, `7fe489a95`, `d385fa768`, `7c8da1e4e`, `d679bb6cc`,
`ab7e3e003`, `9409e5aa0`) are on `joy-creator` with no phone proof (STU-8w/x).

## What is left
Order. Each lands only with a fail-first test and green Studio suites.
- [x] STU-8f C-1 `model/ItemOps`: PiP and sound cut, front trim, end trim (built `36e061a90`; phone look owed)
- [x] STU-8g C-2 `model/LaneRules`: lane buttons refuse an overlap (built `dda86f259`; grey-out and phone look owed)
- [x] STU-8a A-1 one "edited" pulse (built `77b91369e` for the picture; drawer rows and tiles go in with A-2)
- [ ] STU-8b A-2 one selection funnel: one `refreshToolRow()` for the seven tiles called from both selection
      handlers and from the pulse, one target rule per tool (`ToolTargets`), drawers retarget or close for the film
      and for "nothing"
- [ ] STU-8c B-2 one "show this frame" (item 30 is one line: `FaditorPlayerManager.reacquireAfterExport` reloads
      the clip at its start, not at the position `releasePlayer` saved)
- [ ] STU-8d B-1 transport (staged)
- [ ] STU-8e B-3 units through `PreviewClock`, lint
- [ ] STU-8h C-3 one edit bracket
- [ ] STU-8i, STU-8m to STU-8o D-1, D-5 to D-7
- [x] STU-8j D-2, STU-8k D-3 (built `1cde2da5d`, `7b8b0acac`; phone look owed), STU-8l D-4 (partly, `d2bd0f5ce`)
- [ ] STU-8p E-1 speed on a sound clip (it follows what the film clip's own sound does at speed)
- [x] STU-8q O-1, STU-8r O-2 (built `ea7de468c`; phone look owed)
- [ ] STU-8s to STU-8v the other one-offs (the Move drawer waits for the owner's pick)
- [ ] STU-8w/x phone look at the 12-13 fixes

## Specs, handoffs and evidence
- [Studio pattern review 2026-12-15](../studio/STUDIO_PATTERN_REVIEW_20261215.md): the families, the lines, the fixes.
- [Owner's list](../OWNER_GRIPES_20261215.md).

## Files and traps
- `app/src/main/java/com/fadcam/ui/faditor/FaditorEditorActivity.java` (56,000 lines): every fix touches it. One
  writer at a time; helpers work in their own worktrees on other files where possible.
- `layers/LayerGestureController.java`, `timeline/EditorTimelineView.java`, `player/FaditorPlayerManager.java`,
  `export/ExportService.java`, `export/ExportManager.java`, `overlay/TextBoxView.java`.
- The activity cannot run on the JVM. Put the logic in small pure classes under `model/` and test those; prove the
  wiring on the cloud emulator.
- Preview and export must agree: C-1 changes only how in/out/start are written, never how they are read.
- Emulator check for the PiP cut: `tools/cloud/emulator/scripts/stu8_pip_cut.sh` (seeds a project, cuts, reads the
  saved project back, one Undo). Until the script is on `joy-creator`, run it with
  `$env:CLOUD_BUILD_WORKFLOW_REF = "<your pushed branch>"` so the cloud takes the scripts from your branch.
- Keys on a clip (volume, opacity, pan) are on the clip's own clock; a PiP's place and size keys are on the project
  clock. A cut or a front trim must shift the first kind and leave the second alone (`ItemOpsBind`).
