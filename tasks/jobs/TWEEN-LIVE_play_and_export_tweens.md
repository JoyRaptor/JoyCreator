# TWEEN-LIVE: tweens you can see play and export (JoyBrush L8)

**Milestone:** M1  ·  **State:** 🟡 (phone-proven, owner look owed)  ·  **Owner:** "Tween live" (Claude Opus 5.5, side session of the 12-04 orchestrator)  ·  **Checked:** 2026-12-05 against `d1ab71992`

> **Owner, 2026-12-06:** the "Avatar only until 12-11" pause is **lifted** (new account, full speed on all of Joy Creator). Any "after 11 Dec" / "after 12-11" in this card or in its side branch's resume note no longer applies: resume now. The session that held this job is gone and its BOARD claim was released; claim it afresh. Where it stopped: [move triage](../audits/MOVE_TRIAGE_20261206.md).

## Why it matters (for the user)
The owner's own idea (spec JB-5.40): duplicate a frame, nudge or recolour its lines, give the first frame a hold longer
than 1, tap "Tween", and the lines slide into the next frame when the clip plays and when it is exported. Today the
saved setting and the maths exist but nothing on screen uses them: no toggle, playback jumps, export refuses.

## Done when
- [ ] A frame's menu has "Tween to next frame" (on/off, a tick box, hover label); it needs a hold above 1 and the
      strip cell of a tweening frame takes the tween colour from the shared palette. One undo step each way.
- [ ] Playing the clip (Play, hover play, Play all) shows every in-between tick of a tweening hold, drawn by the same
      GPU line replay the canvas uses (paper grain and watercolour kept), never written into the drawing or its undo.
- [ ] GIF, PNG frames and sprite sheet exports of a tween clip carry the same in-betweens as playback.
- [ ] In-between textures are freed on stop, on any edit, on a new document and when the graphics context is lost;
      a memory budget caps them.
- [x] Note 9: a tween played and exported (12-08 `tweenProbe`: screen, loop, second in-between, GIF / PNG frames / sprite sheet; evidence below). Owner hands-on look still owed.
- [x] STATE.md row, JoyBrush ROADMAP rows L8 and TWEEN-LIVE, main ROADMAP row updated (12-08).

## Where it stands
- Core (on `joy-creator`): `Frame.tween` saved (doc v14), `RegionDocumentOps.setTween`/`setHold` keep tween only with
  hold > 1; `Tween.between` (8 tests), `WatercolourTween.betweenForReplay` (7/7), `TweenFrameSample`, `TweenScene`,
  `PlaybackClock.exposureAt` (tick-quantized, ping-pong aware); `AnimExportRunner` takes a `TweenExposureRenderer` and
  refuses a tween board without one; `BoardExport.stage` keeps that refusal before the cache.
- Frame duplicate keeps editable lines (FRAME-DUP, Note 9 GPU pass 10-27), so the owner workflow can produce matched lines.
- Missing: everything on the Android side (engine render, playback scheduling, controls, export renderer, lifetime).

## Plan (pieces, each landed on its own, failing-first tests)
1. **Core: live scene + scheduling.**
   - `TweenScene.buildLive(...)`: reads the engine's live lines (no saved `strokesFile` needed) and uses
     `WatercolourTween.betweenForReplay` with the drawing's frozen brushes, so watercolour and ink both follow the
     replay rules.
   - `TweenPlayback`: one pure step for the player: frames to show, tween samples, and the next wake-up, for one
     clock (single board) and for every clip (Play all). Tween holds wake on each tick; others keep the old frame
     boundaries; ping-pong return legs count down.
   - `TweenFrameCache<T>`: byte-budgeted LRU of rendered in-betweens with a release callback; keyed by document
     revision; clear releases everything. Tests cover eviction, clear, revision change, never freeing what is shown.
2. **Engine: draw in-betweens.** `GlPaintEngine.setTweenPreviews(samples)`; per tweening layer a pure
   `TweenOverlayPlan` (affected tiles and items, from NativeLines, tested without GL) is rendered with
   `prepareRecordedLine` + `composeRecordedTile` and shown through `buildProjection` in place of the source cel's
   tiles. Freed on stop, edit, new document, context loss. Refuses (falls back to the plain frame, with one notice)
   on content replay cannot draw.
3. **Screen: playback and controls.** `BoardRuntimeController` drives exposures; Host gets `previewTweens`; frame
   menu "Tween to next frame" tick box; strip tint for tweening cells from the shared palette; hover labels.
4. **Export.** An engine readback of the board rect for one sample (same compositor as the screen), handed to
   `BoardExport.stage` by `BoardExportCoordinator` as the tween renderer. Preview and export agree by construction.
5. **Phone proof** on the Note 9 under the lock (read `mCurrentFocus` before every tap), docs.

## What is left
- [x] Piece 1 (core): `TweenPlayback`, `TweenFrameCache`, `TweenScene.buildLive`, `ClipPlaybackScheduler.step`;
      failing-first run 47566495613 (17 new tests failed on stubs, every old test passed), then green.
- [x] Piece 2 (engine): `TweenOverlayPlan` (pure, 4 tests) + `TweenPreviews` + small `GlPaintEngine` hooks
      (`setTweenPreviews`, overlay in `buildProjection`, freed on stop / edit / new document / context loss / release,
      48 MB budget; a plain tick between tweening holds hides the in-between but keeps it for the next loop).
- [x] Piece 3 (screen): `BoardRuntimeController` wakes every tween tick and sends samples through
      `Host.previewTweens`; frame menu row "Tween to next frame" / "Stop the tween" (`FrameTweenToggle`: one undo
      step, a 1-tick frame is held for 2 in the same change, a sentence says so); strip cells of tweening frames are
      cyan with a cyan "×n" and a hover label. The row is a menu text toggle, not a tick box (follow-up).
- [x] Piece 4 (export): `TweenExportRenderer` (board export and the Studio handoff) draws plain frames exactly as
      before and in-betweens from tiles the engine redraws for that sample (`tweenExportTiles`), same compositor as
      the screen. Play-all export (`SceneAnimExportRunner`) still exports tweens plain (follow-up).
- [x] Piece 5 (12-08, passed): Note 9 `tweenProbe` (in-between on screen = export = a real edit, exact RGBA8; loop reuse; stop frees;
      document, lines and undo untouched) and a hands-on look; docs.
- Cloud on `6d7c84284`: jb-core 3134/0 failed, jb-androidkit 1481/0, jb-android 740/0 (run alone: in one run with
  the other suites Gradle's configuration cache fails before any test, a tooling fault); APK built.
- Refused plainly with a sentence (plays the frames): turned/scaled watercolour washes, captured lines, tile boards.

## Resume note (12-08, "Tween live fix 2": fix LANDED on joy-creator, Note 9 passed)
- Root cause: the line replay a tween borrows starts in `GlPaintEngine.beginStrokeBuffer`, which stopped playback
  (`setFramePreviews(empty)`) and so freed every kept in-between inside every render (emulator trace: clear by
  clearTweenPreviews < setFramePreviews < beginStrokeBuffer). Fix: a tween replay leaves playback alone; `TweenPreviews`
  refuses with a sentence any in-between drawn across a stop. Branch `claude/tween-live-fix-20261207` (NOT on joy-creator yet).
- Tests: `TweenPreviewsTest` (loop order + stop-during-draw); the latter failed on the old code (run 47968481155).
  Cloud on `da5c8c522`: jb-core 3140/0, jb-androidkit 1489/0, jb-android 755/0.
- Probe now also exports GIF, PNG frames and sprite sheet through `BoardExport.stage` (5 exposures, 3 in-betweens each,
  identical across formats). Emulator run 47969121424 passed; **Note 9 passed all phases** 12-08 (run 55f62396, exact
  RGBA8 vs a real edit on 28 tiles, 1335 saved files unchanged): [evidence](../joybrush/evidence/tween-live-20261208/).
- 12-08 later, proven by an agent and landed (no app code changed): **controls on screen** (cloud emulator run 48101894230,
  `tools/cloud/emulator/scripts/tween_controls.sh`): the frame menu's "Tween to next frame" makes frame 1 tween with a
  hold of 2 in one step, its cell reads "Tween to the next frame. Frame 1..." and is cyan with a cyan x2 when not the
  current frame (the current frame stays pink by design), the row then reads "Stop the tween", one Undo puts both frames
  back ([screens](../joybrush/evidence/tween-live-20261208/)). **Lifetime**: `TweenPreviewsTest` now also proves an edit
  and another drawing free the kept in-betweens (stop, release and context loss were already covered); jb-androidkit 1491/0.
- Landed 12-08 with STATE / roadmap rows. Left: owner hands-on look; tick box for the menu row; Play-all export of
  tweens; unexpected-exception refusals in plain words.

## Specs, handoffs and evidence
- [JB-5.40 tweens spec](../joybrush/specs/JB-5.40_tweens.md) (decisions T1-T9).
- [Vector tween integration handoff](../joybrush/handoffs/VECTOR_TWEEN_INTEGRATION_20261023.md),
  [completion scope](../joybrush/VECTOR_TWEEN_COMPLETION_20261023.md).
- JoyBrush roadmap rows L8, TWEEN-LIVE, CLIPS.

## Files and traps
- Engine hot files: `GlPaintEngine.kt` (small additive hooks only: overlay in `buildProjection`, release points,
  a playback-allowed replay entry), `JbCanvasView.kt` (one preview call). New code goes in new files under
  `androidkit/gl/lines/` and `core/anim/`.
- `prepareRecordedLine` refuses during playback ("Stop playback before editing lines"); the tween entry must keep
  that refusal for edits and only bypass it for transient renders.
- Tile boards, wires, captured line sources and component cels: refuse plainly, never draw a wrong in-between.
- Never write generated in-betweens into line storage, saved cels, `currentFrameId` or undo.
