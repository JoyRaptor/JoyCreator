Picked: Multi-select fade (STU-F4, Studio, audit Studio table), the fade half; ranked list items 1-15 were all built or taken by other open branches, so I took an untaken Studio row that needs no owner pick.

## What was wrong
You could select several objects on the timeline (marquee), but the only batch actions were delete, link and duplicate. Fading five pictures or sounds meant opening each one's drawer.

## What changed
- `app/.../faditor/layers/BatchFade.java` (new): pure logic. One fade length for in, out or both; a fade never exceeds half the object's length; zero-length objects are left alone; reports what changed.
- `FaditorEditorActivity.java`: the long-press batch menu gets "Fade selected…" (pick in / out / both, then None, 0.25, 0.5, 1 or 2 s). It fades selected pictures, sprites and sounds, skips locked ones, and is ONE undo step (its own undo/redo restore every object's previous fades).
- `strings_studio_opts.xml`: the words. `tasks/STATE.md` row added; audit row marked.
- Test: `tools/jvm-harness/BatchFadeTest.java` + `run-batchfade.sh` (12 checks).

## Test
Failing first: `tasks/cloud-jobs/results/20-batchfade-fail-first.txt` (BatchFade did not exist: 23 compile errors). After: `12 passed, 0 failed`. Neighbour suite `run-exportrange.sh` ALL GREEN; `check_hardcoded_english.py` ok. App compile: see the final line below.

## Needs the real phone (Note 9)
Select 3+ mixed objects, long-press, Fade selected, check the ramps look right in preview and export, and Undo/Redo restore them. Check a sound's fade shows on its envelope.

## Not done
- Multi-select trim and the playhead rework (rest of STU-F4 / S16 / S20).
- Text titles and visualizers are skipped (only pictures, sprites, sound fade here).
- Help-book topic for this is pending.

App compile: `./gradlew :app:compileDefaultDebugJavaWithJavac` finished with exit code 0 (warnings only).
