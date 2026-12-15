# STU-8: Studio's repeating bugs fixed at the root

**Milestone:** M3  ·  **State:** 🔨  ·  **Owner:** Studio pattern review session (`claude/studio-patterns-9bd7ed`)  ·  **Checked:** 2026-12-15 against `9b79d0cbb`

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
2026-12-15: review written from four read-only passes plus the lead's own read of the cut, trim and lane-move code.
Nothing built yet. The 12-13 spot fixes (`74be638c6`, `d637db279`, `397360013`, `7fe489a95`, `d385fa768`,
`7c8da1e4e`, `d679bb6cc`, `ab7e3e003`, `9409e5aa0`) are on `joy-creator` with no phone proof.

## What is left
Order (C first: it is where work is lost). Each lands only with a fail-first test and green Studio suites.
- [ ] STU-8f C-1 `model/ItemOps`: PiP and sound cut, left trim, right trim
- [ ] STU-8g C-2 `model/LaneRules`: lane buttons refuse an overlap
- [ ] STU-8a A-1 one "edited" pulse
- [ ] STU-8b A-2 one selection funnel
- [ ] STU-8c B-2 one "show this frame"
- [ ] STU-8d B-1 transport (staged)
- [ ] STU-8e B-3 units through `PreviewClock`, lint
- [ ] STU-8h C-3 one edit bracket
- [ ] STU-8i to STU-8o D-1 to D-7
- [ ] STU-8p E-1 speed on a sound clip (it follows what the film clip's own sound does at speed)
- [ ] STU-8q to STU-8v the one-offs (helpers; the Move drawer waits for the owner's pick)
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
