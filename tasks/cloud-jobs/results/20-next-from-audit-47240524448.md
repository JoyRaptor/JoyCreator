Picked: A VisLab look that can't be read shows a plain notice (VisLab / Studio visualizer, audit VisLab table, VL-01; queue position 11, slot 1). Ranked items 1-15 all have a landed fix, a result note or an open branch; other small phone-free rows were taken by sibling branches or wait on the owner.

## What was wrong
When a visualizer's VisLab look was deleted or couldn't be drawn, Studio quietly drew the classic style (preview and export already agreed on that). Nothing told the person why their look had changed.

## What changed
- `app/.../vislab/studio/LookFallback.java` (new): pure rules (look missing / can't draw / still loading = stay quiet) and the export log line.
- `WaveformOverlayView.java`: a small chip on the visualizer in the preview: "Look not found, showing the classic style" or "Look can't draw here, showing the classic style".
- `ExportManager.java`: missing looks are now gathered and logged as one line per visualizer.
- `res/values/strings_vis_fallback.xml`: the two texts.
- `tools/jvm-harness/LookFallbackTest.java` + `run-lookfallback.sh`.
- Audit row and `tasks/STATE.md` row updated.

## Tests
- Failing first: `results/20-lookfallback-fail-first.txt` (class did not exist).
- Passing: `results/20-lookfallback-pass.txt`, 8 pass. `run-vislab.sh` still passes.
- `:app:compileDefaultDebugJavaWithJavac`: passed (exit 0, only the usual deprecation notes).

## Needs the real phone (Note 9)
Delete a look used by a visualizer in Studio and see the chip; check it fits a small box and doesn't cover the picture badly.

## Not done
- No notice inside the exported file or an export-end message (log only). Help topic pending. No off switch by design.
