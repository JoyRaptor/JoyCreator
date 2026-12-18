# PERF-4 · Suite performance and stability audit

Checked November 19, 2026. Documentation lane owned by Codex on codex/suite-performance-audit-20261119 at 7c3e1f04d4744b502d8829f2caae9e7cec3a0462.

## Purpose
Find source-backed opportunities for faster, cooler and more reliable creation across JoyBrush, Studio, VisLab and TextLab. Protect export fidelity and project recovery.

## Plan and acceptance
- [x] Verify current coordinator and previous audit locations.
- [x] Trace painting, tiles, composition, nesting, audio, lab integration and save paths.
- [x] Rank reachable failures and bounded optimization candidates. Record source references and a proof gate for each.
- [x] Check references and figures, deliver the report and index the result.

## Evidence
[Living audit](../audits/codex/JoyCreator_Performance_and_Stability_20261119.md). This job reviews existing behavior. Runtime work has separate ownership.

## Result and handoff

Delivered twenty ranked findings against coordinator 7c3e1f04d. See the report for the tested host cases, existing phone evidence, source anchors and per-finding acceptance tests. Runtime work remains with the owning Studio, audio, atlas, TextLab, VisLab and Avatar lanes. No phone or build lock was acquired. This documentation branch has no runtime patch.

## 12-10 AV-SAVE and AV-IDLE confirmed (PERF-b)
- **AV-SAVE:** fixed in the web pilot: `app.autosave` in `tools/avatarlab/al-app.js` sets `dirty` back on a rejected write and shows "failed". The phone room (`AvatarRoomActivity.saveCurrent`) already keeps edit generations: `unsaved` is cleared only when the save returned a path and `editStamp` did not move; a failed save keeps the dot, edits during a save start another.
- **AV-IDLE:** still true of the pilot (`app.frame` requests every tick), which does not ship. The phone room runs its Choreographer loop every frame by design: the character breathes and blinks at rest (`inputs.breath()` in the signals), so there is no settled state to park. Not worth doing before launch.

## 12-18 AUD-RAIN fixed (PERF-a)
- Not a stutter: the live Voice chain made speech in rain worse (+3.10 dB from +5.00), because rain held the gate open and the presence boost and compressor lifted it with the voice. `NoiseSuppressProcessor` now runs before the gate in `FxChain.createVoiceChain` (preview and export share it): +7.97 dB on the Note 9, 20.8% of real time for the whole chain. Proof: phone queue `12-perfa-rain-voice` (debug door room `rain-voice`, old chain scored in the same run), PC `tools/jvm-harness/run-rainvoice.sh`. Limits: a perfectly steady held note is turned down after about 10 s; 10.7 ms delay. The offline Reduce noise is still stronger for heavy rain.
