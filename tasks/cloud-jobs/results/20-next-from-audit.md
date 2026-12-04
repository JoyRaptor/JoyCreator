Picked: Say the name of the mark you jump to, the unbuilt "names" half of audit Studio row "Previous / next mark buttons, or tap a flag to jump" (Studio timeline marks; queue position 8, slot 8). Ranked items 1-15 and the nearby table rows already had a result note, landed work or an open branch; the other candidates I checked (key-colour picker, sources rail, unreadable-look fallback, lobby ask-first, tap-flag-to-jump) turned out already built, so the audit is stale on them.

# Result: Job 20, marks tell you their name when you jump to them

## What was wrong
Jump to the next/previous mark (the chip's arrows) or tap a flag on the ruler, and the playhead moved but nothing said which
bookmark or region edge you had landed on. Job 06 listed this under "Not done".

## What changed
- `markers/MarkNames.java` (new, pure Java): names the mark(s) at a time ("Drop", "Verse (start)", "Verse (end), Region (start)"),
  tolerates a few ms, says a twin once, falls back to "Region" for a blank name, null when nothing is marked there.
- `FaditorEditorActivity.java`: `announceMark(ms)` shows the name as a short toast after a ◀ ▶ jump or a ruler-flag tap.
- `strings_timeline_marks.xml`: `mark_name_start`, `mark_name_end`, `mark_name_region`.
- `tools/jvm-harness/markers/MarkNameChecks.java` + `run-marknames.sh`.
- Audit file: row marked built, phone check owed.

## Test
- Failing first: `20-marknames-fail-first.txt` (MarkNames did not exist, so the run failed).
- Then `20-marknames-pass.txt`: ALL PASS (8 checks).
- Neighbours: `markers/run-draft.sh` ALL PASS, `run-copy-lint.sh`, `run-english-lint.sh` pass.
- `./gradlew :app:compileDefaultDebugJavaWithJavac` passes.

## Needs the Note 9
Tap a flag and use ◀ ▶: the toast appears and reads well over the chip. No undo needed (nothing is edited).

## Not done
- Long-press or hover name on a flag without moving the playhead.
- The word "Bookmark" for a blank bookmark name is still English in `MarkNames` (the default name is English everywhere).
- STATE.md / roadmap not updated (landing session does that).
