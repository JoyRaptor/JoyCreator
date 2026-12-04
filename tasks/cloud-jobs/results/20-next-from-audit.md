Picked: SpriteLab Sources rail, grey out / restore each merged sheet and range select on chips (SpriteLab, audit SpriteLab table row 11; queue position 14, slot 4)

Why this one: the ranked 1-15 list and most small rows were already built or claimed by other `cloud-job/20-*` branches. Dangle swing (job 02), tricks, the lobby tour and the key-colour picker are all done or taken. The puppet-drawer-over-the-picture finding looks stale: the object drawer now sits beside the picture on wide windows (TAB-1 §K), so I left it.

**What was wrong:** The Bake group's "merge in" row only toggled a sheet on or off, one chip at a time. There was no way to light or grey several at once, no All / None, and every chip was the same colour, so you could not tell merged sheets apart.

**What changed:**
- `sprite/SourcesRail.java` (new): the rail's rules, with no views in them. Tap toggles, press-and-hold lights the run from the last tapped chip to this one (either direction), All, None, drop ids of removed sheets, four source colours in rotation.
- `SpriteSheetEditorActivity.java`: the merge row now has All and None chips. Each sheet chip wears one of four colours (cyan, violet, amber, pink) when lit and goes grey when left out. Tap toggles; press-and-hold selects a range. Every chip has a hover label.
- `strings_spritelab_words.xml`: new words and hover labels.
- `tools/jvm-harness/SourcesRailTest.java` and `run-sourcesrail.sh` (new).
- Audit row marked built; STATE row added.
- No off switch, and the old tap-to-toggle behaviour is unchanged. There is no undo step because the rail is a Bake setting, not an edit.

**Test:** `20-sourcesrail-fail-first.txt` shows it failing on today's code (no `SourcesRail` class, 17 compile errors). `20-sourcesrail-pass.txt` shows all 11 checks passing. `:app:compileDefaultDebugJavaWithJavac` passes, and the hover-label check reports 0 unnamed.

**Needs the real phone (Note 9):**
- Open a project with 3+ sheets, then Out > Bake a new sheet.
- Check that tap toggles, press-and-hold ranges, All and None work, and the chip colours read well.
- Check that the frame and sheet count in the group header follows.

**Not done:**
- The spec's coloured cell borders on the grid itself and showing the rail beside the grid (it lives only in the Bake group).
- Greyed-out cells for a removed source.
- A Joybot help topic ("Help: pending" in the STATE row).
