# TWEEN-LIVE: tweens you can see play and export (JoyBrush L8)

**Milestone:** M1  ·  **State:** 🔨  ·  **Owner:** "Tween live" (Claude Opus 5.5, side session of the 12-04 orchestrator)  ·  **Checked:** 2026-12-05 against `d1ab71992`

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
- [ ] Note 9: a tween played (screen recording / screenshots of in-betweens) and exported (GIF frames checked).
- [ ] STATE.md row, JoyBrush ROADMAP rows L8 and TWEEN-LIVE, main ROADMAP row updated.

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
- [ ] Piece 1
- [ ] Piece 2
- [ ] Piece 3
- [ ] Piece 4
- [ ] Piece 5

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
