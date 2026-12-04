Picked: SpriteLab Sources rail, range select on the merge-in chips plus All / None / Flip (SpriteLab, audit SpriteLab table row 11; queue position 15, slot 5)

## What was wrong
Ranked items 1-15 all have a result note or an open branch, so I went to the tables. Row 11 asked for a Sources rail that greys out or restores each merged sheet, with range select. The lit/unlit chips under "Bake a new sheet" (merge in) already existed, so the audit's "not-built" was half stale. What was missing: picking several sheets meant tapping each one, and there was no All, None or Flip.

## What changed
- `sprite/SourcesRail.java` (new, pure Java): toggle, range (from the last tapped sheet to this one, either direction), all, none, flip, prune. Never changes its input.
- `SpriteSheetEditorActivity.java`: tap still toggles. Hold a chip to include everything from the last tapped chip to it. All / None / Flip chips appear when there are two or more other sheets. Sheets that left the project drop out of the selection. Hover labels on every chip. Old behaviour (tap to toggle) is unchanged.
- `strings_spritelab_words.xml`: the new words.
- `tools/jvm-harness/SourcesRailTest.java`, `run-sourcesrail.sh`.
- Audit: row 11 marked "built by cloud job 47241053113, phone check owed"; row 29 (Tuft tuning screen) marked superseded, since the brush editor already holds every tuft knob and the old orphan files need not land.

## Tests
- Failing first: `results/20-sourcesrail-fail-first.txt` (the class did not exist).
- Passing: `results/20-sourcesrail-pass.txt` shows `SourcesRailTest: all passed`.
- `./gradlew :app:compileDefaultDebugJavaWithJavac` succeeds. Neighbouring CellNamingTest and PreviewZoomTest still pass.

## Needs the Note 9
Open a project with 4+ sheets, go to Bake: tap a chip (lights), hold another (everything between lights), then All / None / Flip. Check the chips wrap neatly and the hold doesn't clash with scrolling.

## Not done
Not a separate "grey out" of a sheet in the project itself (merge-in lighting is the rail). Skipped, waiting on owner: "Retire AvatarToggleView eye-colour preference" (tied to his open Joybot-switch call; the Home recorder still draws the old avatar art).
