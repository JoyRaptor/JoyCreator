# Job 99 result (2026-12-03, sixth pass)

About 46 job-20 branches were still unmerged. Many were repeat runs of the same feature, so I took one run per feature.

## Landed (all on this branch)
- `-47167429458` hide the "coming soon" gadget rows (`run-no-dead-ends`)
- `-47168416594` name an item in its drawer (`run-itemlabel`)
- `-47168737379` luma key in the Chroma key tab
- `-47169355981` Sprite Lab "Name from clips" and "Copy names to..." (`run-cellnaming`)
- `-47170127978` Library-wide B-roll index (`run-libindex`, `run-libraryclassifier`)
- `-47170314598` Sprite Lab preview zoom and Fit (`run-preview-zoom`)
- `-47170396862` Help topics for ten features
- `-47172046375` chapter regions from bookmarks (`run-chapters`)
- `-47172324545` transition pieces keep the clip's volume curve (`run-transvol`)
- `-47173537550` About: drop FadCam author email and claims (`run-aboutleftovers`)
- `-47173945333` Library: Undo after Move to Trash (`run-trashundo`)
- `-47174724940` multi-select fade (`run-batchfade`)
- `-47175008916` Library palette/paper/brush tiles show their look
- `-47175061028` pack manager (one conflict in `strings_library.xml`: both sides added strings, kept both)
- `-47175271823` effect titles bend in preview and export
- `-47175324506` Avatar Studio files in Library
- `-47176079209` key-colour picker samples the right pixel (`run-sprite-pick`)
- `-47176455720` SVG export
- `-47176525117` hide Capture's Mic chip
- `-47176773743` JoyBrush paint bucket
- `-47176811839` realistic brushes with a mask
- `-47177118015` overlay doors recover from a ghost screen (`run-overlaydoors`)

Conflicts were only in shared notes (kept ours; each run's own note is under `results/`).

## My fixes after merging
- Two lints failed: `english-lint` (7 hard-coded English lines in the sprite editor from name-from-clips and zoom; moved into `strings_sprite_integrate.xml`, with plurals) and `undo-lint` (`refreshAfterRename` is a helper whose caller records the Undo; said so in a comment).

## Skipped
- Duplicate runs of a feature already landed (scrubber, routing, before/after, symmetry, name-an-item `-47177644359`, chapters `-47172985015`/`-47173842412`/`-47172054992`, zoom `-47171019440`/`-47171295620`/`-47177724790`, name-from-clips `-47169392401`/`-47169698066`, transition volume `-47170807217`/`-47172576149`, others whose only commit is a result note).
- Sprite keyboard shortcuts `-47167417950`: `SpriteKeys.java` already exists here (real conflict, unchanged since the last pass).
- Capture two-column `-47174354260`: capture column work already landed in an earlier pass.
- `-47176079209` aside, branches `19-rotation-fixes` (root cause unproven) and other `99-integrate-*`.

## Checks
- `:app:compileDefaultDebugJavaWithJavac` passes after the fixes.
- Every new `run-*.sh` from the merges passes; `run-studio-all`: 116 pass at first with `english-lint`, `undo-lint` failing (now fixed and re-run ok) and `frame-parity` (runner has no numpy, environment).
- `gradlew -p joybrush :core:jvmTest :androidkit:test` pass.
- Not run: `joybrush-android` unit tests, Joybot suites.

## Phone checks owed (Note 9)
Rename an item in the drawer then Undo; Move to Trash then the Undo bar; Library tiles and Avatars list; Settings/About/Recently deleted opening; Capture without Mic chip; Sprite Lab zoom, Fit, naming, key picker; effect title bend; luma key; multi-select fade; transitions with a volume fade; chapters from bookmarks; paint bucket and brushes under a mask in JoyBrush; pack manager.
