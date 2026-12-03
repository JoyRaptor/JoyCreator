Picked: Name layers: drawer rename, chips, missing-file text (Studio, BOT-4 queue 24, audit Studio table)

# Job 20 result

## Why this pick
Ranked #1-#15 are landed, covered by result notes, or already on open branches (many duplicates). The Joybot trick action and
"Show me around" turned out to be built already (the audit was stale there). This row was untaken, phone-free to build, small.

## What was wrong
Items could carry the person's own name (model, save, Joybot `rename_item`, timeline bars) but a person had no way to set one
in the Studio, the drawer header only said the kind ("Image"), and the missing-file warning said "Clip 3" / "Overlay 1".

## What changed
- `model/ItemLabel.java`: pure rules `clean`, `drawerTitle` ("Cat 1 · Image"), `where` ("Cat 2 (IMG_0042.jpg)"), `missingText`, `cut`, `renameStep`.
- `tools/ObjectDrawer.java`: `setRename(...)`: tap the drawer header to open a "Name this item" box; blank = back to the automatic label. Hover text set. Cleared on every new `show`.
- `FaditorEditorActivity.java`: `offerItemRename` on the sprite, visualizer, text and picture drawers; each rename is ONE undo step; timeline redraws and autosaves.
- `project/ProjectIntegrity.java`: the missing-media list names a named clip/overlay as "Cat 2 (IMG_0042.jpg)"; unnamed ones keep "Clip 1".
- Strings in `strings_studio_dialogs.xml`; `tools/jvm-harness/ItemLabelTest.java` + `run-itemlabel.sh`; STATE row; audit row marked built.

## Tests
- Failing first: `results/20-itemlabel-fail-first.txt` (the test did not compile: none of the rules existed).
- Passing: `results/20-itemlabel-pass.txt` (ALL PASS, 21 checks). Neighbour `run-itemname.sh` run too (see below).
- `./gradlew :app:compileDefaultDebugJavaWithJavac` passed.

## Needs the real phone (Note 9)
Open each of sprite / visualizer / text / picture drawer: tap the name, rename, see header + timeline bar change, Undo and Redo,
blank name; header width with a long name; hover label; open a project with a named missing clip.

## Not done
Drawer rename for audio clips, adjustment layers and video layers (their drawers have other show sites; Joybot can rename them);
the small name chip on the main-track strip; Joybot help topic for naming; the drawer-level checks are compile-only, not run on a device.
