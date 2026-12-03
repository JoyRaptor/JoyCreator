# Result: Job 06, Studio bookmarks and regions you can see and set

## What was wrong
- The ruler tinted only the **active** region, so other regions (and a region you had just made) looked invisible.
- The half-made region (start flag dropped, end not yet) lived **inside the marks popup**. The popup closes when you tap outside, so
  the start flag was lost, and there was nothing on the ruler or screen to show it was waiting.
- Previous/next mark buttons existed only inside the popup.

## What changed
- `markers/RegionDraft.java` (new): the half-made region, owned by the editor. Pairs start and end (either order), refuses a
  zero-length region, and finishing returns ONE new state, so the finished region is one undo step.
- `markers/MarkJump.java` (new): previous/next mark time (bookmarks, region starts/ends, the waiting flag).
- `markers/RegionBands.java` (new): every region in view, for drawing.
- `timeline/EditorTimelineView.java`: every region draws as a tinted band with solid ends (active one stronger); the waiting flag
  draws as a flag on the ruler (`setPendingRegionMs`). Bookmarks already drew as flags always; unchanged.
- `markers/TimelineMarksPopup.java`: uses the editor's draft instead of its own, so the popup and chip share it.
- `FaditorEditorActivity.java`: a floating chip stays on screen while a region is half-made: `◀ End region here ✕ ▶`
  (or "Start region here" if you dropped the end first). Tap the label to finish at the playhead; ✕ cancels; ◀ ▶ jump to marks.
  Every button has a hover label (tooltip and accessibility text). Tapping elsewhere or closing the popup keeps the draft.
- `strings_timeline_marks.xml`: new strings.
- `tools/jvm-harness/markers/RegionDraftChecks.java` + `run-draft.sh`: the host test (Linux-friendly; the old `run.ps1` is Windows only).

## Test
- Failing first: `run-draft.sh` before the classes existed failed to compile ("file not found: RegionDraft.java").
- After: `run-draft.sh` prints ALL PASS (pairing, either order, zero-length refused, old state untouched, jump next/prev, bands).
- `./gradlew :app:compileDefaultDebugJavaWithJavac` passes.
- Studio suites run and pass: undo, undosteps, avatar-marks, beats, copy-lint, english-lint, deadstate-lint, orphan-lint, plain-errors, undo-lint.
- The old Windows-only `markers/run.ps1` (68 checks) could not run here; I did not touch the classes it compiles except none
  (MarkerWorkspace is unchanged), but it is not re-run.

## Still needs the Note 9
Drop a start, scrub, tap "End region here"; the band shows; export the region. Also check the chip's position (bottom margin
150dp is a guess, may overlap the toolbar) and that its look suits the house style.

## Not done
- Tap a flag on the ruler to jump there (the chip's ◀ ▶ do the jumping; a bookmark tap on the ruler still opens the marks popup as before).
- Names on hover/long press of a flag on the ruler (names are in the popup).
- Nothing in STATE.md/roadmap updated (cloud job; the landing session does that).
