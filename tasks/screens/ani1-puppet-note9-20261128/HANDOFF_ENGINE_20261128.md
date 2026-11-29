# Handoff 11-28: puppet collapse (ANI-1) and the one-step trace replace (Engine perf lane, Claude Opus 5.5)

## Puppet collapse: where it stands

**Reproduces on the Note 9 without a drag.** Opening project "Untitled 11" (id `4d792502-818b-43a3-b4a9-731ee76cde6c`) at 0:00 shows it: the head and body are gone, the legs are a spike, and the arms and tail look normal. This was build 23a50f60e, Note 9, 11-28 18:09.

How to open it with no taps:

    phone.ps1 start com.fadcam.beta/com.fadcam.ui.faditor.export.ExportDebugActivity --es project_id 4d792502-818b-43a3-b4a9-731ee76cde6c --ez open_preview true --ez keep_awake false

Then read `adb logcat -d -s PuppetStampInputs`.

**Ruled out, with the real project.** The repro data is in `C:/Temp/puppet-repro-20261128/` (not committed: test media). The host programs `src/Repro.java`, `Uv.java` and `Engine.java` there compile with plain javac against `app/src/main/java;studiokit/src/main/java;tools/jvm-harness/stubs` (Gson on the classpath).

- **Saved topology.** 81 vertices, 74 triangles, 2 pins (Neck at 0.499,0.271; R.Knee dangle at 0.914,0.688, on the tail, which is NOT rigged). UVs equal the rest positions and every index is valid. The mesh covers x 0.18..0.97, y 0.03..0.96.
- **PuppetDeformer at the saved poses.** The body keeps 97-98% of its area; 1 to 3 triangles squeeze.
- **MeshEngine.update** at t 0, 700, 1320 and 1453. The draw list is sorted and valid, and the mesh box keeps the figure's size. From t 1520 the pose is at rest and the engine is not live.
- **The GL stamp itself.** `app/src/androidTest/.../compositor/emu/PuppetStampGlTest` stamps this saved puppet (the numbers are embedded) through MeshStampGl at 640x360. Cloud emulator, guest GPU: PASS. At t 0, 700 and 1320 the stamped widths were 176, 159 and 152 px, equal to the engine's.
- **The solver's degenerate fallback** (similarity when pins meet). Branch `claude/puppet-collapse-20261128`, unlanded: the old and the new code behave the same, so it is not the cause.
- **Placement inputs on the phone.** `withMeshInputs` logged: still 600x900, centre 0.5,0.5, w 0.375 h 1.0, no rotation or preset, mesh time 0. These are the same as the emulator test.

**The clue.** On the phone, the stamp's engine extent at t=0 is mesh x 0.2695..0.9439, y 0.0133..0.9591. The host engine gives x 0.224..0.958 for the same saved pose. So the PHONE's mesh positions differ before the GPU sees them. That points at either:
- what the app does to the spec before stamping (`TextOverlayItem.installMeshCurve`, `MeshWarpSpec.copy`, a re-rig or re-bind on load, weights built differently on device); or
- the phone's GPU drawing correct positions wrongly.

The dump below separates the two.

**Dump build.** Branch `claude/puppet-stamp-20261128`, at ec6c575fa (pushed).
- `MeshStampGl` logs once per process, under `PuppetStampInputs`, the exact positions, uvs and draw order sent to the GPU ("dump positions / dump uvs / dump draw").
- `FxLivePreviewController.withMeshInputs` logs the stamp's inputs, twice a second at most and only for puppets.
- Its cloud build failed once after 2 minutes at the Build step (cause not read: no `gh` here), and a retry was started. If it fails again, read the run log first.

**Exact next steps:**
1. Build ec6c575fa (or the branch tip) with `cloud-build.ps1 run claude/puppet-stamp-20261128` and install it on the Note 9 under the lock.
2. Open "Untitled 11" with the command above, wait about 10 s, then take `logcat -d -s PuppetStampInputs` and a screenshot.
3. Draw the dumped positions, uvs and draw list on the host. If they already look collapsed, the fault is in the app's spec path on the device: compare with `Engine.java`'s output and find which step makes x 0.27 instead of 0.224 (start with `installMeshCurve` and the copy). If they look right, it is the GPU: rerun `PuppetStampGlTest` with the dumped arrays, and try the stamp on the Fold.
4. Then make a test fail first, fix it, land it, and remove or keep the throttled logs as judged.

The Note 9 lock is released. The branches `claude/puppet-stamp-20261128` (test plus logs) and `claude/puppet-collapse-20261128` (unproven solver tweak) are unlanded. `PuppetStampGlTest` is worth landing, since it passes and guards the stamp.

## One-step trace replace (4c follow-up)

"Make editable lines" landed as the fallback (877d998dd): the lines are added on top and the paint is kept, in one step. The one-step REPLACE (erase the selection plus add the lines, ONE UndoLog.Step) is not started.

The design note is in `tasks/joybrush/reviews/CONCEPTS_LINE_PARITY_20261127.md`, section "4c Trace to lines, 11-28" (the trace lane's commit 876902b9e):
- add a `LineEdit.Trace(records, brushes, assets, eraseMask)` branch in `GlPaintEngine.editLines`;
- erase first: FillPenRaster.plan in ERASE mode plus `fillSlabs` on item planes, because a new line takes the current tile as its base;
- then the adds, after the erase slab's seq, and one push.

The UI swap is one call site, `SelectController.addTracedLines`. Use 4a's `cutMoves` / `editLinesAfterMoves` as the model for folding extra changes into one step, and LineCutMovesTest for a JVM-testable core.
