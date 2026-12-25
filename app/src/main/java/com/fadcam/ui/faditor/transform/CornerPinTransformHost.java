package com.fadcam.ui.faditor.transform;

import android.graphics.Matrix;
import android.graphics.RectF;

import androidx.annotation.NonNull;

import com.fadcam.FLog;
import com.fadcam.ui.faditor.keyframe.KeyframeSet;
import com.fadcam.ui.faditor.model.CornerPin;
import com.fadcam.ui.faditor.model.TextOverlayItem;
import com.fadcam.ui.faditor.overlay.PreviewHandlesOverlay;

/**
 * THE ONLY FADCAM-SHAPED FILE IN THIS PACKAGE: the thin adapter binding
 * {@link TransformOverlayView} to a {@link TextOverlayItem}.
 *
 * <p>{@link TransformQuad} is arithmetic, {@link HandleModel} is vocabulary and
 * {@link TransformOverlayView} is a View that knows neither — the app-specific knowledge is all
 * here, in about two screens of it. Porting the surface to another app means writing another one
 * of these, not touching the other three files.</p>
 *
 * <h3>Preview and export agree because this file adds no render path at all</h3>
 * <p>Every gesture is written to a property that ALREADY has a preview implementation and an export
 * implementation which were landed together and already agree:</p>
 * <ul>
 *   <li>pan → {@code X}/{@code Y}; pinch → {@code SCALE} + {@code ROTATION} + {@code X}/{@code Y};
 *       the spin arc → {@code ROTATION}. All five are ordinary transform tracks.</li>
 *   <li>every distortion — scale, tilt, free, fold — → the EIGHT {@link CornerPin} tracks,
 *       drawn in the preview by {@code CornerPinImageView} / the GL chain's pin uniforms and in the
 *       export by {@code ImageOverlayDraw} through the SAME {@link CornerPin#buildMatrix}.</li>
 *   <li>flip → the mirror flags (plus a pin-axis negation when distorted), drawn by all three
 *       renderers from {@code TextOverlayItem.mirrorSignX/Y} — and at commit the
 *       {@link TransformQuad#normalizePin} bake folds the affine part out of the pin, so a
 *       flip, fold, rotate or scale leaves the pin cleared instead of spending its budget.</li>
 * </ul>
 * <p>There is no fifth thing this view can author. So the two surfaces cannot disagree about a
 * transform gesture unless they already disagreed about a slider — which is the property the corner
 * pin was built with and the reason nothing new was invented for this.</p>
 *
 * <h3>The one conversion, in both directions</h3>
 * <p>A corner-pin offset is a fraction of the item's own untransformed drawn size, applied INSIDE
 * the item's rotation and scale (see {@link CornerPin}'s class note). So the on-screen quad is</p>
 * <pre>  screen[i] = R(rot, centre) · ( boxCorner[i] + off[i] · (w, h) )</pre>
 * <p>and reading a dragged quad back is the same line rearranged. {@link #readQuad} and
 * {@link #writeQuad} are literally that, which is why they round-trip exactly and why a gesture
 * that changes nothing writes nothing.</p>
 */
public final class CornerPinTransformHost implements TransformOverlayView.Host {

    /** Where the playhead is, asked fresh every call — the object animates under the handles. */
    public interface Playhead { long timelineMs(); }

    @NonNull private final TextOverlayItem item;
    /**
     * The EXISTING write channel for position / size / rotation.
     *
     * <p>Reused rather than reimplemented on purpose: that target already carries the
     * keyframe-armed branch, the image-animation-preset branches (a preset-owned key is shifted,
     * not overwritten), the travel clamp and the drawer refresh. A second copy of that logic would
     * be the third place in this file tree that decides what "move an overlay" means, and the two
     * would drift.</p>
     */
    @NonNull private final PreviewHandlesOverlay.Target target;
    @NonNull private final Playhead playhead;
    @NonNull private final Runnable onChanged;

    private final RectF box = new RectF();
    private final float[] off = new float[CornerPin.SIZE];
    private final Matrix probe = new Matrix();

    // Captured at beginGesture: the pose every relative write is measured from.
    private float startCx, startCy, startSize, startRot;
    /**
     * SPEC G — whether any of the eight pin tracks carried keyframes when the gesture began.
     * A keyframed pin is an animated pose: baking a single static affine over it would destroy
     * the animation, so commit-time normalisation walks away and the gesture stands as authored.
     * Keys the gesture itself writes do NOT count — only what was already there.
     */
    private boolean hadPinKeys;

    @NonNull private final Runnable beforeReset;

    public CornerPinTransformHost(@NonNull TextOverlayItem item,
                                  @NonNull PreviewHandlesOverlay.Target target,
                                  @NonNull Playhead playhead,
                                  @NonNull Runnable onChanged) {
        this(item, target, playhead, onChanged, () -> { });
    }

    /** @param beforeReset runs before a reset takes the bend away, for what follows its points */
    public CornerPinTransformHost(@NonNull TextOverlayItem item,
                                  @NonNull PreviewHandlesOverlay.Target target,
                                  @NonNull Playhead playhead,
                                  @NonNull Runnable onChanged,
                                  @NonNull Runnable beforeReset) {
        this.beforeReset = beforeReset;
        this.item = item;
        this.target = target;
        this.playhead = playhead;
        this.onChanged = onChanged;
    }

    @NonNull public TextOverlayItem item() { return item; }

    @Override
    @NonNull
    public RectF videoRect() { return target.videoRect(); }

    private long now() { return playhead.timelineMs(); }

    // ── Reading ──────────────────────────────────────────────────────────

    /** The item's picture rect in overlay pixels, or false when it should show nothing. */
    private boolean readBox(long t) {
        if (!target.frame(t, box)) return false;
        return box.width() > 0.5f && box.height() > 0.5f;
    }

    @Override
    public boolean readQuad(@NonNull float[] outQuad8) {
        long t = now();
        if (!readBox(t)) return false;
        item.animatedCornerPin(t, off);
        float w = box.width(), h = box.height();
        float cx = box.centerX(), cy = box.centerY();
        double rad = Math.toRadians(target.rotationDeg(t));
        float cs = (float) Math.cos(rad), sn = (float) Math.sin(rad);
        float[] baseX = {box.left, box.right, box.right, box.left};
        float[] baseY = {box.top, box.top, box.bottom, box.bottom};
        // SPEC G — the presented quad wears the mirror (about the box centre, before the
        // rotation, exactly as every renderer draws it). Unmirrored this is the same line.
        float smx = item.mirrorSignX(), smy = item.mirrorSignY();
        for (int i = 0; i < 4; i++) {
            float px = baseX[i] + off[i * 2] * w;
            float py = baseY[i] + off[i * 2 + 1] * h;
            float dx = smx * (px - cx), dy = smy * (py - cy);
            outQuad8[i * 2] = cx + cs * dx - sn * dy;
            outQuad8[i * 2 + 1] = cy + sn * dx + cs * dy;
        }
        return true;
    }

    @Override
    public void readPivot(@NonNull float[] outXY) {
        long t = now();
        if (!readBox(t)) { outXY[0] = 0f; outXY[1] = 0f; return; }
        outXY[0] = box.centerX();
        outXY[1] = box.centerY();
    }

    /**
     * SPEC B — the stored pivot, in overlay pixels, measured on the PRESENTED rect: the
     * pivot point is fold-invariant and sits at presented-centre + R(θ)·δ, δ =
     * (pivot−0.5)·(w,h) — the model's own shared pivot arithmetic. This is what the rotate
     * handle's live preview orbits, so the handles swing with the picture instead of spinning
     * in place while the picture orbits the pivot.
     */
    @Override
    public void readFoldPivot(@NonNull float[] outXY) {
        long t = now();
        if (!readBox(t)) { outXY[0] = 0f; outXY[1] = 0f; return; }
        // Centre pivot turns about the box centre (neutral by definition) — no fold.
        if (item.isRotationPivotCentre()) {
            outXY[0] = box.centerX();
            outXY[1] = box.centerY();
            return;
        }
        float th = target.rotationDeg(t);
        double rad = Math.toRadians(th);
        float pc = (float) Math.cos(rad), ps = (float) Math.sin(rad);
        item.animatedCornerPin(t, off);
        // Mirror-aware fold (SPEC K flip exactness): the rotation turns about the
        // VISUAL pivot, which is the stored offset mirrored by the flags. Unmirrored
        // the signs are +1 and this is the same two lines.
        float dX = item.mirrorSignX()
                * item.pivotOffsetFromCentreX(box.width(), box.height(), off);
        float dY = item.mirrorSignY()
                * item.pivotOffsetFromCentreY(box.width(), box.height(), off);
        outXY[0] = box.centerX() + pc * dX - ps * dY;
        outXY[1] = box.centerY() + ps * dX + pc * dY;
    }

    @Override
    public float currentRotationDeg() { return TransformQuad.norm180(target.rotationDeg(now())); }

    // ── Writing ──────────────────────────────────────────────────────────

    @Override
    public void beginGesture() {
        long t = now();
        startCx = target.centerX(t);
        startCy = target.centerY(t);
        startSize = target.sizeFraction(t);
        startRot = TransformQuad.norm180(target.rotationDeg(t));
        hadPinKeys = false;
        KeyframeSet ks = item.getKeyframes();
        if (ks != null) {
            for (String tr : CornerPin.tracks()) {
                if (ks.hasProperty(tr)) { hadPinKeys = true; break; }
            }
        }
        target.beginGesture();
    }

    @Override
    public void rebaseGesture() {
        long t = now();
        startCx = target.centerX(t);
        startCy = target.centerY(t);
        startSize = target.sizeFraction(t);
        startRot = TransformQuad.norm180(target.rotationDeg(t));
    }

    @Override
    public boolean writeQuad(@NonNull float[] quad8) {
        long t = now();
        if (!readBox(t)) return false;
        float w = box.width(), h = box.height();
        // SPEC B — the dragged quad is PRESENTED (the pose box carried by the pivot fold); the
        // pin offsets live in the POSE frame. ONE un-fold of each dragged corner about the
        // pivot by −θ, measured against the POSE box corners — nothing more. The two earlier
        // attempts each stored a warped offset: un-folding and then un-rotating again applied
        // the frame conversion twice (JoyRaptor: "it looks like it is rotating the image 90
        // degrees as it resizes, and then the bounding box snaps"), and measuring against the
        // folded box stored a pose-dependent shear that made every later pivot change swing a
        // warped picture. At the centre pivot P is the box centre, so this is exactly the
        // plain un-rotation the conversion always did — untouched projects are byte-identical.
        float th = target.rotationDeg(t);
        // NEUTRAL, not "pivot == centre": a centre pivot on a PINNED picture still carries a
        // real offset (the quad centre), so the old test skipped the fold on exactly the
        // pictures that most needed it. See TextOverlayItem.isRotationPivotNeutral.
        item.animatedCornerPin(t, off);
        boolean folded = !item.isRotationPivotNeutral(off) && th != 0f;
        double radU = Math.toRadians(-th);
        float uc = (float) Math.cos(radU), us = (float) Math.sin(radU);
        float smx = item.mirrorSignX(), smy = item.mirrorSignY();
        float pvx = box.centerX(), pvy = box.centerY();
        float bcx = box.centerX(), bcy = box.centerY();
        if (folded) {
            double radP = Math.toRadians(th);
            float pc = (float) Math.cos(radP), ps = (float) Math.sin(radP);
            // SPEC K flip exactness: the fold is mirror-aware — the pivot offset is
            // evaluated on the unmirrored pins and then mirrored, so a mirrored picture
            // folds about its visual pivot, not the bitmap one. Unmirrored this is the
            // same two lines.
            float dX = smx * item.pivotOffsetFromCentreX(w, h, off);
            float dY = smy * item.pivotOffsetFromCentreY(w, h, off);
            // The pivot point is fold-invariant; on the presented rect it sits at
            // centre + R(θ)·δ.
            pvx = bcx + pc * dX - ps * dY;
            pvy = bcy + ps * dX + pc * dY;
            // POSE box centre = the presented centre un-folded about the pivot.
            float dx = bcx - pvx, dy = bcy - pvy;
            bcx = pvx + uc * dx - us * dy;
            bcy = pvy + us * dx + uc * dy;
        }
        float[] next = new float[CornerPin.SIZE];
        // SPEC K — the pin lives in the UNMIRRORED box frame however the flags stand, so the
        // dragged (mirrored) quad is un-mirrored about the pose centre on the way in.
        // Unmirrored this is the same two lines. The solve itself is implicit in the NEW
        // pins (TransformQuad.solvePinForQuad): the pivot offset is a bilinear function
        // of the pins being solved for, so unfolding with the OLD offset stored every
        // fold/scale/free drag on a rotated picture into the wrong frame by
        // (I−R)·(δold−δnew) — the handles followed the finger while the picture lagged,
        // snapping back on release, and repeated gestures walked one corner a full
        // picture-height away. The pose centre above is stable inside a distort gesture
        // (only pins move), so recovering it with the old offset stays exact.
        if (!TransformQuad.solvePinForQuad(quad8, bcx, bcy, w, h, th, smx, smy,
                item.rotationPivotXNorm(), item.rotationPivotYNorm(), next)) return false;
        // SPEC K — a fold is always exactly representable (parallelogram → the commit
        // bake clears it to mirror flags with zero residual), however far its raw pins
        // read past the ±2 budget — a fold over an edge of a ROTATED picture measures
        // up to ~2.8 against the unrotated box. Refusing those for range deadlocked
        // fold-move-fold chains at nonzero rotation (JoyRaptor 2026-09-07: folds "stopped
        // working" from the second fold on). So the range gate opens for exactly what
        // the commit will clear; genuine distortion keeps the budget. normalizePin is
        // pure arithmetic (no writes), so asking it mid-drag is safe — and deterministic:
        // the commit runs the same function and reaches the same fit.
        if (!withinRange(next)
                && !bakesToFlat(w, h, next, smx < 0f, smy < 0f)) return false;
        if (!withinRange(next)) return false;
        // REFUSE, DO NOT CLAMP, when the homography will not solve. Clamping would let the finger
        // keep dragging while the picture silently stopped following it — the shape on screen and
        // the shape in the model would then be two different things, which is the whole class of
        // bug the overlay's rollback exists to avoid. Refusing makes the drag simply stop.
        if (!CornerPin.buildMatrix(probe, 0f, 0f, w, h, next)) return false;
        applyPin(next, t);
        return true;
    }

    /**
     * True when these pins will bake to mirror flags with an exactly-flat residual —
     * i.e. they describe a parallelogram (a fold, flip, rotate or scale wearing pin
     * form), not a genuine distortion. The commit bake is deterministic, so asking
     * here previews exactly what it will do.
     */
    private static boolean bakesToFlat(float w, float h, float[] next,
                                       boolean mirrorX, boolean mirrorY) {
        TransformQuad.PinNormalize fit = TransformQuad.normalizePin(w, h, next, mirrorX, mirrorY);
        return fit != null && fit.valid && fit.baked && CornerPin.isFlat(fit.residual);
    }
    /** Every offset inside {@link CornerPin#MAX_OFFSET} — the reach the tracks can serialise.
     * A 1e-4 dust allowance: a fold from flat lands at exactly ±2 through float
     * reflection math, which can read 2.0000002. The writers clamp to the cap, so admitting
     * dust changes nothing stored — refusing it would fail the fold (SPEC G). */
    private static boolean withinRange(float[] pin) {
        for (float v : pin) {
            if (Float.isNaN(v) || Float.isInfinite(v)) return false;
            if (Math.abs(v) > CornerPin.MAX_OFFSET + 1e-4f) return false;
        }
        return true;
    }

    /**
     * Write eight offsets, keyframe-aware — the SAME convention as every other hand gesture and
     * every drawer slider: armed drops keys at the playhead, unarmed writes the static pose.
     */
    private void applyPin(float[] pin, long t) {
        boolean armed = item.isArmed();
        for (int c = 0; c < 4; c++) {
            for (int a = 0; a < 2; a++) {
                float v = pin[c * 2 + a];
                if (armed) item.addCornerPinKeyframeAt(c, a, t, v);
                else item.setCornerPin(c, a, v);
            }
        }
        onChanged.run();
    }

    @Override
    public void writeTranslate(float dxPx, float dyPx) {
        RectF v = target.videoRect();
        if (v.width() <= 0f || v.height() <= 0f) return;
        target.moveTo(startCx + dxPx / v.width(), startCy + dyPx / v.height(), now());
        // SPEC J — the host contract is that EVERY write path ends in onChanged: the target's
        // own writes already refresh (moveTo → refreshTextAfterHandleWrite → coalesced GL
        // resync), but a future target that stops refreshing cannot be allowed to silently
        // reintroduce the stale-picture bug. Coalesced, so this costs nothing.
        onChanged.run();
    }

    @Override
    public void writeSimilarity(float factor, float deltaDeg, float cxPx, float cyPx) {
        long t = now();
        RectF v = target.videoRect();
        if (v.width() <= 0f || v.height() <= 0f) return;
        // Size and angle first, position last: moveTo is the one that reads the object's CURRENT
        // rendered size to clamp its travel, so it must see the size this gesture just set.
        target.scaleTo(Math.max(0.01f, startSize * factor), t);
        target.rotateTo(TransformQuad.norm180(startRot + deltaDeg), t);
        // SPEC B — the pivot fold, pinch side. cxPx/cyPx is where the PRESENTED centre lands
        // under the fingers (the view computes it from readPivot, which returns the folded
        // centre); the pose centre to write is that point UN-FOLDED at the new pose:
        // C = ncx − (I − R(θ'))·δ', δ' = (pivot−0.5)·(w,h) at the scaled size (the box dims
        // scale by exactly `factor` — the pinch writes the uniform size). Writing the presented
        // centre as the pose centre would displace the object a second time on the next fold.
        float px = cxPx, py = cyPx;
        item.animatedCornerPin(t, off);
        if (!item.isRotationPivotNeutral(off)) {
            float wN = box.width() * factor, hN = box.height() * factor;
            // SPEC B, pinned pictures — the scaled size carries the pinned quad with it (the pin
            // offsets are size fractions), so the scaled box dims alone keep the pivot honest.
            // Mirror-aware (SPEC K flip exactness): the presented centre folds about the
            // visual pivot. Unmirrored the signs are +1 and this is the same two lines.
            float dX = item.mirrorSignX() * item.pivotOffsetFromCentreX(wN, hN, off);
            float dY = item.mirrorSignY() * item.pivotOffsetFromCentreY(wN, hN, off);
            double rad = Math.toRadians(startRot + deltaDeg);
            float cs = (float) Math.cos(rad), sn = (float) Math.sin(rad);
            px = cxPx - (dX - (cs * dX - sn * dY));
            py = cyPx - (dY - (sn * dX + cs * dY));
        }
        target.moveTo((px - v.left) / v.width(), (py - v.top) / v.height(), t);
        onChanged.run();   // SPEC J — every write path ends in onChanged (coalesced)
    }

    @Override
    public void writeRotation(float deg) {
        target.rotateTo(TransformQuad.norm180(deg), now());
        onChanged.run();   // SPEC J — every write path ends in onChanged (coalesced)
    }

    /** Every write of a drag goes straight into the object. */
    @Override
    public boolean keepsCutShort() { return true; }

    @Override
    public void commitGesture(@NonNull String what) {
        // SPEC K — flips skip the bake entirely: a flip leaves canonical state (mirror
        // flag, negated angle, untouched pins), so the bake can only re-decompose it —
        // and each re-decomposition re-rolls mirror/rotation/centre representation
        // (flags in or out, ±180 turns, recentred poses), which reads as the flip
        // "landing" somewhere different every time. The picture is exact without it
        // (proven 0.0px), and double flips restore bit-for-bit.
        if ("Flip".equals(what)) {
            target.commit(what);
            return;
        }
        // SPEC K — distort gestures never write the pose (only pins), so if the pose
        // moved between begin and commit, an outside writer touched it mid-gesture
        // (drawer slider on a second finger, playback tick over keyframes, a stale
        // frame) and the pins were measured against the wrong box: baking them into
        // the pose would teleport the object on finger-up. Walk away exactly like an
        // animated pin (hadPinKeys): the gesture stands as authored, nothing moves.
        // Move/Rotate/Transform/Flip write the pose by design and skip this check.
        if ("Distort".equals(what) || "Fold".equals(what)) {
            long t = now();
            if (Math.abs(target.centerX(t) - startCx) > 1e-4f
                    || Math.abs(target.centerY(t) - startCy) > 1e-4f
                    || Math.abs(target.sizeFraction(t) - startSize)
                            > 1e-4f * Math.max(1f, Math.abs(startSize))
                    || Math.abs(TransformQuad.norm180(target.rotationDeg(t)) - startRot) > 1e-3f) {
                FLog.d("PinBake", "drift-walkaway id=" + item.getId() + " what=" + what);
                TransformDiag.log("drift-walkaway id=" + item.getId() + " what=" + what);
                target.commit(what);
                return;
            }
        }
        tryNormalizeOnCommit(what);
        keepDrawnQuadOnCanvas();
        target.commit(what);
    }

    /**
     * SPEC L Part 2 — the backstop, and it measures the picture rather than the box.
     *
     * <p>The travel clamp guards {@code centerX/centerY}; a corner pin translates the DRAWN
     * quad away from that centre, so a pinned picture could walk off canvas with the model
     * reporting it as barely out. Part 1 puts translation back in the centre, which makes the
     * travel clamp effective again — this is the one-gesture case that could still fling a
     * picture out. At least {@link TransformQuad#QUAD_MIN_VISIBLE_FRAC} of the drawn quad's
     * bounding box must remain on canvas; if not, the POSE is translated (never the pin, never
     * the shape) by the minimum that satisfies it, through the same keyframe-aware target
     * every gesture uses, before the single {@code commit} — so it is part of the same undo
     * step, not a second one.</p>
     *
     * <p>Deliberately narrow: images only, no animated position or pin. An overlay whose X/Y
     * or pin is keyframed may be legitimately off canvas at this instant (a fly-in preset is
     * exactly that), and yanking it would destroy the animation rather than save the picture.
     * Logged when it fires, because if Part 1 is right it should not.</p>
     */
    private void keepDrawnQuadOnCanvas() {
        if (!item.isImage()) return;
        if (hadPinKeys || item.isArmed()) return;
        KeyframeSet ks = item.getKeyframes();
        if (ks != null && (ks.hasProperty(KeyframeSet.X) || ks.hasProperty(KeyframeSet.Y))) return;
        long t = now();
        float[] quad = new float[8];
        if (!readQuad(quad)) return;
        RectF v = target.videoRect();
        if (v.width() <= 0.5f || v.height() <= 0.5f) return;
        float[] fix = new float[2];
        if (!TransformQuad.quadEscapeFix(quad, v.left, v.top, v.right, v.bottom,
                TransformQuad.QUAD_MIN_VISIBLE_FRAC, fix)) return;
        float cx = target.centerX(t), cy = target.centerY(t);
        target.moveTo(cx + fix[0] / v.width(), cy + fix[1] / v.height(), t);
        onChanged.run();
        FLog.d("PinBake", "escape-clamp id=" + item.getId()
                + " dx=" + fix[0] + " dy=" + fix[1]);
        TransformDiag.log("escape-clamp id=" + item.getId()
                + " dx=" + fix[0] + " dy=" + fix[1]);
    }

    /**
     * SPEC G — the budget bake. After every committed gesture the quad is decomposed
     * ({@link TransformQuad#normalizePin}) and only what is genuinely a distortion stays in
     * the pin; the affine part is written back to the object's own centre/size/rotation (and
     * mirror flags) through the SAME keyframe-aware target every hand gesture uses.
     *
     * <p>Safe to run here and nowhere earlier: the finger is up, so the offsets may be
     * rewritten without anything crawling under it. The picture must not move by one pixel
     * across this — {@link #verifyBake} recomputes both poses through the render equation
     * (pivot fold included) and rolls the bake back, keeping the gesture, on any drift.
     * Untouched pictures (flat pin, no mirror, no shift) exit before writing anything, so a
     * move/rotate/pinch commit never sprays keys it did not mean. A recentring beyond 3
     * picture sizes walks away instead (stale frame, not content).
     */
    private void tryNormalizeOnCommit(@NonNull String what) {
        long t = now();
        if (!item.isImage()) return;
        if (!readBox(t)) return;
        float w = box.width(), h = box.height();
        if (!(w > 0.5f) || !(h > 0.5f)) return;
        // An animated pin is a pose that moves: baking one static affine over it would
        // destroy the animation, so the gesture stands exactly as authored.
        if (hadPinKeys) return;
        item.animatedCornerPin(t, off);
        float[] pins0 = off.clone();
        TransformQuad.PinNormalize fit =
                TransformQuad.normalizePin(w, h, pins0, item.isFlipH(), item.isFlipV());
        if (fit == null || !fit.valid || !fit.baked) return;
        boolean mirChange = (fit.mirrorX != item.isFlipH() || fit.mirrorY != item.isFlipV());
        // A static flag cannot keyframe this moment: baking it would flip every frame of an
        // animation, not the one the finger is on. The gesture (pin form) is already correct.
        if (mirChange && item.isArmed()) return;
        // A bend rides the pin's homography and the stamp path cannot draw a mirror flag
        // (SPEC E, unlanded tool): baking one under it would split preview from export.
        if (mirChange && item.hasMesh()) return;
        RectF v = target.videoRect();
        if (v.width() <= 0f || v.height() <= 0f) return;
        float rot0 = TransformQuad.norm180(target.rotationDeg(t));
        // SPEC P — THE ANCHOR IS THE POSE CENTRE, AND IT IS NOT box.centerX().
        //
        // `box` comes from Target.frame(), which ends in TextOverlayLayer.foldRotationPivotIntoBox:
        // the rect handed back has ALREADY had the pivot fold (I − R(rot)) · o applied, because the
        // dashed selection frame has to sit on the picture the user sees. That makes box.centerX()
        // the PRESENTED centre. The bake writes through target.moveTo, which sets the POSE centre —
        // the un-folded one — so anchoring the new centre at the presented one shipped the fold
        // into the model a second time, and the picture jumped by exactly (I − R(rot0)) · o0 on
        // finger-up: 2·sin(rot/2) · |o|, zero at 0°, sign flipping with the sign of the angle,
        // 50–130px on JoyRaptor's Note 9 at −18.9° with a corner pivot. verifyBake could not see it
        // because it anchored its BEFORE side at the same presented centre and then added the fold
        // again too, so the two errors cancelled inside the check while the screen moved.
        //
        // target.centerX/centerY IS the field moveTo writes, read through the same videoRect the
        // write is normalised by, so it is the anchor by definition — and unlike the box it does
        // not depend on whether the layer happened to fold this frame. Only w/h come from the box
        // now; the fold is a pure translation, so it never touched those.
        float bcx0 = v.left + target.centerX(t) * v.width();
        float bcy0 = v.top + target.centerY(t) * v.height();
        float size0 = target.sizeFraction(t);
        float sx0 = item.animatedScaleX(t), sy0 = item.animatedScaleY(t);
        float a = fit.newW / w, b = fit.newH / h;
        float newSize = size0;
        boolean split = false;
        float newSx = sx0, newSy = sy0;
        if (a != 1f || b != 1f) {
            float rel = Math.abs(a - b) / Math.max(1f, Math.max(a, b));
            if (rel <= TransformQuad.PIN_BAKE_UNIFORM_REL) {
                newSize = size0 * (a + b) * 0.5f;
            } else {
                float g = (float) Math.sqrt(a * b);
                float rr = (float) Math.sqrt(a / b);
                newSize = size0 * g;
                newSx = sx0 * rr;
                newSy = sy0 / rr;
                split = true;
            }
        }
        // Rotation ADDS (SPEC A raw storage: 720 stays 720) — never folded into a window. The BASE is
        // canonical (rot0, read folded) so a pose an older build stored as 205 cannot be carried
        // into the new one; the delta above it is left raw, which is the part SPEC A is about.
        float newRot = rot0 + fit.rotDeltaDeg;
        // New pose centre: the fit's translation, plus the pivot-anchor compensation. The
        // render turns about the stored pivot, whose pin-aware offset is redefined by the new
        // pin; absorbing the anchor difference into the centre keeps the screen pixel-exact.
        // At a neutral pivot both offsets are 0 and this is just the translation.
        // Mirror-aware (SPEC K flip exactness): each side folds about its own visual
        // pivot — pre-bake flags on the way in, the fit's flags on the way out.
        // Unmirrored throughout, this is the same expression.
        float mb0x = item.mirrorSignX(), mb0y = item.mirrorSignY();
        // Centre pivots carry no fold offset (neutral by definition) on either side — the same
        // gate every renderer uses (ImageOverlayDraw, the View pivot, the GL fold).
        boolean wasCentre = item.isRotationPivotCentre();
        float o0x = wasCentre ? 0f : mb0x * item.pivotOffsetFromCentreX(w, h, pins0);
        float o0y = wasCentre ? 0f : mb0y * item.pivotOffsetFromCentreY(w, h, pins0);
        float sm1x = fit.mirrorX ? -1f : 1f, sm1y = fit.mirrorY ? -1f : 1f;
        float o1x = wasCentre ? 0f : sm1x * item.pivotOffsetFromCentreX(fit.newW, fit.newH, fit.residual);
        float o1y = wasCentre ? 0f : sm1y * item.pivotOffsetFromCentreY(fit.newW, fit.newH, fit.residual);
        // SPEC P — one shared derivation, in TransformQuad, tested at every angle off device.
        float[] nc = new float[2];
        TransformQuad.bakedPoseCentre(bcx0, bcy0, rot0, o0x, o0y,
                fit.tx, fit.ty, newRot, o1x, o1y, nc);
        float ncx = nc[0], ncy = nc[1];
        // SPEC K — cap the recentring: no single commit moves the pose centre by more
        // than 3 picture sizes. Genuine content (a fold's ±1-size swing, a sculpt
        // settling onto its centroid, corner-pivot anchor compensation) fits
        // comfortably; beyond that the frame is presumed stale and the gesture stands
        // as authored instead of teleporting on finger-up.
        if (Math.hypot(ncx - bcx0, ncy - bcy0) > 3f * Math.max(w, h)) {
            FLog.d("PinBake", "shift-walkaway id=" + item.getId()
                    + " shift=" + (ncx - bcx0) + "," + (ncy - bcy0));
            TransformDiag.log("shift-walkaway id=" + item.getId()
                    + " shift=" + (ncx - bcx0) + "," + (ncy - bcy0));
            target.commit(what);
            return;
        }
        // The post-gesture pose, so the verify can roll back exactly the bake below while
        // keeping the gesture itself.
        TextOverlayItem.TransformSnapshot preBake = item.snapshotTransform();
        // Every write gated on a real change: an armed no-op write would still drop a key.
        if (Math.hypot(ncx - bcx0, ncy - bcy0) > 1e-3f) {
            target.moveTo((ncx - v.left) / v.width(), (ncy - v.top) / v.height(), t);
        }
        if (fit.rotDeltaDeg != 0f) target.rotateTo(newRot, t);
        if (newSize != size0) target.scaleTo(newSize, t);
        if (split) {
            if (item.isArmed()) {
                // After the size write above, so the seeded siblings read the baked pose.
                item.addPropertyKeyframeAt(KeyframeSet.SCALE_X, t, newSx);
                item.addPropertyKeyframeAt(KeyframeSet.SCALE_Y, t, newSy);
            } else {
                item.setScaleX(newSx);
                item.setScaleY(newSy);
            }
            item.setScaleLinked(false);
        }
        if (mirChange) { item.setFlipH(fit.mirrorX); item.setFlipV(fit.mirrorY); }
        if (item.isArmed()) {
            // The gesture's own pin keys at this moment are replaced by the residual keys —
            // all eight, even when flat, so no stale static distortion shows through at t
            // while other moments keep theirs. (No pin keys pre-existed: hadPinKeys.)
            long localT = Math.max(0L, t - item.getStartMs());
            KeyframeSet ks = item.getKeyframes();
            for (String tr : CornerPin.tracks()) ks.removeKey(tr, localT);
            for (int c = 0; c < 4; c++) {
                for (int ax = 0; ax < 2; ax++) {
                    item.addCornerPinKeyframeAt(c, ax, t, fit.residual[c * 2 + ax]);
                }
            }
        } else if (CornerPin.isFlat(fit.residual)) {
            if (!CornerPin.isFlat(pins0)) item.clearCornerPin();
        } else {
            item.setCornerPin(fit.residual);
        }
        onChanged.run();
        if (!verifyBake(t, v, bcx0, bcy0, w, h, pins0, rot0,
                size0, sx0, sy0, mb0x, mb0y)) {
            FLog.d("PinBake", "rollback id=" + item.getId() + " rot0=" + rot0
                    + " tx=" + fit.tx + " ty=" + fit.ty + " dRot=" + fit.rotDeltaDeg
                    + " newSize=" + fit.newW + "x" + fit.newH
                    + " mir=" + mb0x + "," + mb0y + "->" + fit.mirrorX + "," + fit.mirrorY);
            TransformDiag.log("rollback id=" + item.getId() + " rot0=" + rot0
                    + " tx=" + fit.tx + " ty=" + fit.ty + " dRot=" + fit.rotDeltaDeg
                    + " newSize=" + fit.newW + "x" + fit.newH
                    + " mir=" + mb0x + "," + mb0y + "->" + fit.mirrorX + "," + fit.mirrorY);
            item.restoreTransform(preBake);
            onChanged.run();
        } else if (fit.rotDeltaDeg != 0f || fit.tx != 0f || fit.ty != 0f || mirChange
                || fit.newW != w || fit.newH != h) {
            float worstRes = 0f;
            for (float r : fit.residual) worstRes = Math.max(worstRes, Math.abs(r));
            FLog.d("PinBake", "baked id=" + item.getId() + " rot " + rot0 + "->" + newRot
                    + " centre " + bcx0 + "," + bcy0 + "->" + ncx + "," + ncy
                    + " size " + w + "x" + h + "->" + fit.newW + "x" + fit.newH
                    + " mir=" + mb0x + "," + mb0y + "->" + fit.mirrorX + "," + fit.mirrorY
                    + " worstRes=" + worstRes);
            TransformDiag.log("baked id=" + item.getId() + " rot " + rot0 + "->" + newRot
                    + " centre " + bcx0 + "," + bcy0 + "->" + ncx + "," + ncy
                    + " size " + w + "x" + h + "->" + fit.newW + "x" + fit.newH
                    + " mir=" + mb0x + "," + mb0y + "->" + fit.mirrorX + "," + fit.mirrorY
                    + " worstRes=" + worstRes);
        }
    }

    /**
     * Did the bake keep the picture? Both poses through the render equation —
     * screen = R(rot) . X + C + (I - R(rot)) . o, with the pin-aware pivot offset o —
     * the after-side re-read from the model so clamps and preset branches are accounted,
     * not assumed. Each side folds about its own visual pivot (pre-bake flags before,
     * whatever the bake left after). Over one pixel of drift anywhere and the bake is
     * rolled back.
     */
    private boolean verifyBake(long t, @NonNull RectF v,
                               float bcx0, float bcy0, float w0, float h0,
                               @NonNull float[] pins0, float rot0,
                               float size0, float sx0, float sy0,
                               float mb0x, float mb0y) {
        boolean centre = item.isRotationPivotCentre();
        float o0x = centre ? 0f : mb0x * item.pivotOffsetFromCentreX(w0, h0, pins0);
        float o0y = centre ? 0f : mb0y * item.pivotOffsetFromCentreY(w0, h0, pins0);
        float rotA = target.rotationDeg(t);
        float sizeA = target.sizeFraction(t);
        float sxA = item.animatedScaleX(t), syA = item.animatedScaleY(t);
        float denomW = size0 * sx0, denomH = size0 * sy0;
        if (!(denomW > 0f) || !(denomH > 0f)) return false;
        float wA = w0 * (sizeA * sxA) / denomW;
        float hA = h0 * (sizeA * syA) / denomH;
        if (!(wA > 0.5f) || !(hA > 0.5f)) return false;
        float cAx = v.left + target.centerX(t) * v.width();
        float cAy = v.top + target.centerY(t) * v.height();
        float[] pinsA = new float[CornerPin.SIZE];
        item.animatedCornerPin(t, pinsA);
        float mAx = item.mirrorSignX(), mAy = item.mirrorSignY();
        float oAx = centre ? 0f : mAx * item.pivotOffsetFromCentreX(wA, hA, pinsA);
        float oAy = centre ? 0f : mAy * item.pivotOffsetFromCentreY(wA, hA, pinsA);
        // The mirror rides the local corners on both sides (order of SPEC G: mirror, then
        // pin, then rotate). Before-side wears the pre-bake flags, after-side whatever the
        // bake left on the item — equal when the bake wrote nothing.
        //
        // SPEC P — both sides go through TransformQuad.renderQuad, the single copy of the
        // render equation, and BOTH are anchored at a POSE centre (bcx0 is now read from
        // target.centerX, not from the pivot-folded selection box). While this method kept its
        // own transcription and anchored its before-side at the folded box, it added the fold
        // twice on that side — the same mistake the bake was making, so the two cancelled and
        // the check certified a picture that had visibly moved. One equation, two poses.
        float[] before = new float[8], after = new float[8];
        TransformQuad.renderQuad(bcx0, bcy0, w0, h0, pins0, rot0, mb0x, mb0y, o0x, o0y, before);
        TransformQuad.renderQuad(cAx, cAy, wA, hA, pinsA, rotA, mAx, mAy, oAx, oAy, after);
        float worst = 0f;
        for (int i = 0; i < 4; i++) {
            worst = Math.max(worst, (float) Math.hypot(after[i * 2] - before[i * 2],
                    after[i * 2 + 1] - before[i * 2 + 1]));
            if (worst > 1f) return false;
        }
        return true;
    }

    // ── The two disjoint resets ──────────────────────────────────────────

    /**
     * RESET THE OBJECT — geometry only, and only geometry.
     *
     * <p>Every distortion goes (static offsets AND the eight animated tracks — leaving the tracks
     * behind would put the pin straight back on the next playhead tick, which would read as the
     * reset not working). Rotation goes and the object returns to the centre of the frame.</p>
     *
     * <p><b>SIZE is deliberately kept</b>, which is the one place this departs from the prototype.
     * In the prototype the object has a canonical default size to go back to; a real overlay does
     * not — its size is an authored value with no natural zero, and an image whose size silently
     * jumped would read as the reset having deleted work rather than undone a distortion. Handle
     * roles are not touched here at all: they belong to "reset all helpers", which lives in
     * {@link HandleModel#resetHelpers} and touches nothing in the project.</p>
     */
    @Override
    public void resetObjectGeometry() {
        beforeReset.run();
        item.clearCornerPin();
        // SPEC G: the mirror is geometry too — a reset that left the picture mirrored would
        // read as the reset not working. No tracks to remove: the flags are static.
        item.setFlipH(false);
        item.setFlipV(false);
        // SPEC H: the bend is geometry too, for the same reason — a reset that left the
        // picture bent would read as the reset not working. Null when already null, so
        // unbent pictures take the identical path they always did. The snapshot carries
        // the mesh, so undo restores the bend with the pose.
        if (item.getMesh() != null) item.setMesh(null);
        KeyframeSet ks = item.getKeyframes();
        for (String track : CornerPin.tracks()) ks.removeProperty(track);
        ks.removeProperty(KeyframeSet.ROTATION);
        item.setRotationDeg(0f);
        ks.removeProperty(KeyframeSet.X);
        ks.removeProperty(KeyframeSet.Y);
        item.setCenter(0.5f, 0.5f);
        onChanged.run();
    }

    /**
     * MIRROR THE PICTURE INSIDE ITS OWN BOX, ABOUT ITS OWN CENTRE LINE.
     *
     * <p>Unarmed, this toggles the mirror flag and touches nothing else. The pin offsets
     * live in the UNMIRRORED box frame with the mirror applied OUTSIDE them
     * ({@code local = R(d) . M . (B + off.s) + t}), so flag-only IS the central mirror —
     * and the stored rotation is negated, because mirroring conjugates rotation
     * ({@code M . R(d) = R(-d) . M}): the mirror of a 5° tilt visibly tilts -5°, and no
     * flag/pin choice at the old angle can draw it. The earlier flag-plus-negate variant
     * shifted the destination by twice the distortion (invisible on flat pictures, a
     * sideways shove on pinned ones — JoyRaptor 2026-09-07: corner flip "flipped on a side
     * axis" with the picture half out of its quad). Together with the mirror-aware
     * pivot fold, a flip is now the exact central mirror at every pivot, rotation and
     * distortion, and flipping twice restores the item bit-for-bit. The commit-time
     * bake then folds the affine part into the pose exactly as before.
     *
     * <p>Armed — or carrying a mesh bend — it keeps the old pin permutation, keyframed at the
     * playhead in the armed case: a static flag cannot be keyframed, so toggling it here would
     * flip every frame of an animation, not the one the finger is on, and the mesh stamp path
     * cannot draw a flag at all. (The bake still runs at commit, but walks away from a
     * mirror change on an armed or meshed item for the same reasons.)
     */
    @Override
    public void flip(boolean horizontal) {
        long t = now();
        if (!item.isImage()) return;
        item.animatedCornerPin(t, off);
        // A bend rides the pin's homography and the stamp path cannot draw a mirror flag:
        // a flagged flip would split the stamp from every other surface, while the pin
        // permutation below mirrors the stamp with everything else. Same reason the bake
        // walks away from a mirror change on a meshed item.
        if (!item.isArmed() && !item.hasMesh()) {
            // Pins untouched (see the class note): the magnitudes, the reach check and the
            // homography are exactly what already renders today. Never refuses, spends nothing.
            // The flag toggles only after the probe passes, so a refusal leaves no half-flip.
            if (!readBox(t)) return;
            if (!CornerPin.buildMatrix(probe, 0f, 0f, box.width(), box.height(), off)) return;
            if (horizontal) {
                item.setFlipH(!item.isFlipH());
            } else {
                item.setFlipV(!item.isFlipV());
            }
            applyPin(off, t);
        } else {
            float[] next = new float[CornerPin.SIZE];
            System.arraycopy(off, 0, next, 0, CornerPin.SIZE);
            if (horizontal) {
                // corner order TL, TR, BR, BL → left-hand corners are TL and BL
                float[] s = {1f, -1f, -1f, 1f};
                for (int c = 0; c < 4; c++) next[c * 2] = s[c] - off[c * 2];
            } else {
                float[] s = {1f, 1f, -1f, -1f};   // top corners are TL and TR
                for (int c = 0; c < 4; c++) next[c * 2 + 1] = s[c] - off[c * 2 + 1];
            }
            // A flip of an ALREADY hard-pinned picture can ask for an offset past what the tracks can
            // carry. Refuse it whole rather than clamping some corners and not others, which would
            // shear the picture instead of mirroring it.
            if (!withinRange(next)) return;
            if (!readBox(t)) return;
            if (!CornerPin.buildMatrix(probe, 0f, 0f, box.width(), box.height(), next)) return;
            applyPin(next, t);
        }
        // A mirror conjugates rotation (M.R(d) = R(-d).M): the stored angle follows the
        // picture through the mirror so the exact central mirror holds at any rotation.
        // Keyframe-aware via the shared target (armed drops a key at the playhead, unarmed
        // writes the static pose); skipped at exactly 0 so a flat flip writes no rotation.
        // (Armed/meshed keeps the pose-frame permutation above — an approximation for
        // animated pins at nonzero rotation, unchanged.)
        float curRot = TransformQuad.norm180(target.rotationDeg(t));
        if (curRot != 0f) target.rotateTo(-curRot, t);
        FLog.d("PinFlip", "flip id=" + item.getId() + (horizontal ? " H" : " V")
                + " armed=" + item.isArmed() + " mesh=" + item.hasMesh()
                + " rot=" + curRot + " flags=" + item.isFlipH() + "," + item.isFlipV());
        TransformDiag.log("flip id=" + item.getId() + (horizontal ? " H" : " V")
                + " armed=" + item.isArmed() + " mesh=" + item.hasMesh()
                + " rot=" + curRot + " flags=" + item.isFlipH() + "," + item.isFlipV());
    }

    /** Does this item carry any distortion right now? Drives the entry point's on/off look. */
    public boolean isDistorted() { return item.hasCornerPin() || item.hasMirror(); }

    // ── SPEC H: bend (mesh) edit seam — NOW SHARED ────────────────────────────
    //
    // The ~285 lines that used to live here moved to MeshBendSeam so sprites (and, as SPEC Z
    // lands, PiP, text and the spine) edit a bend through the SAME code rather than a second
    // copy. What was image-specific turned out to be six mesh accessors; they are the whole of
    // MeshBendSeam.Owner, implemented below by forwarding to the item.
    //
    // supportsBend stays HERE because it is a statement about what the RENDERERS can draw for
    // this type, not about the seam. Same rule as everywhere else: a capability is offered only
    // when both surfaces can draw it.

    /**
     * ONE MESH FIELD, TWO SYSTEMS — and Bend must only ever see its own.
     *
     * <p>An item has a single {@code mesh}, and two different features write it: the lattice BEND
     * authored here, and a PUPPET rig built from the artwork's own outline. They are not
     * variations of each other. A lattice is a regular grid of nudges over the whole picture; a
     * puppet is a triangulation of the silhouette driven by named pins.
     *
     * <p>Forwarding {@code getMesh()} blindly meant that rigging a picture switched the BEND tool
     * on: the ring lit up, the entry point said "Bend on", and the net drew the PUPPET's pins as
     * bend dots — the same circles, in slightly the wrong places, because a lattice handle is
     * inset from the edge and a puppet pin is wherever the user put it. JoyRaptor, 2026-09-15:
     * <i>"I find it strange that it seems to be reusing the same circles from one to another."</i>
     * It was not a resemblance. They were literally the same handles.
     *
     * <p>So this seam is blind to a puppet mesh, and {@link #supportsBend} turns Bend OFF for a
     * rigged picture rather than letting one tool quietly overwrite the other's work. A picture
     * is bent by hand OR rigged as a puppet; the storage only has room for one answer, and
     * pretending otherwise is how a user loses a rig to a stray tap on a ring.
     */
    private boolean meshIsPuppet() {
        com.fadcam.ui.faditor.transform.mesh.MeshWarpSpec m = item.getMesh();
        return m != null && m.topology()
                instanceof com.fadcam.ui.faditor.transform.mesh.PuppetTopology;
    }

    @NonNull
    private final MeshBendSeam bend = new MeshBendSeam(new MeshBendSeam.Owner() {
        @Override public com.fadcam.ui.faditor.transform.mesh.MeshWarpSpec getMesh() {
            return meshIsPuppet() ? null : item.getMesh();
        }
        @Override public void setMesh(
                com.fadcam.ui.faditor.transform.mesh.MeshWarpSpec m) {
            // Refuse rather than clobber: a bend written over a rig would throw away every pin,
            // bone and name with no warning and no undo entry that mentions it.
            if (meshIsPuppet()) return;
            item.setMesh(m);
        }
        @Override public void installMeshCurve() { item.installMeshCurve(); }
        @Override public long meshLocalTime(long timelineMs) {
            return item.meshLocalTime(timelineMs);
        }
        @Override public boolean hasMesh() { return !meshIsPuppet() && item.hasMesh(); }
        @Override public boolean isArmed() { return item.isArmed(); }
    }, this::now, this::onChangedRun);

    /** Method reference target — {@code onChanged} is a field, not a method. */
    private void onChangedRun() { onChanged.run(); }

    @Override
    public boolean supportsBend() { return item.isImage() && !meshIsPuppet(); }

    @Override
    public boolean hasBend() { return bend.hasBend(); }

    @Override
    public int bendHandleCount() { return bend.handleCount(); }

    @Override
    public int bendGridSide() { return bend.gridSide(); }

    @Override
    public boolean bendHandlePosition(int i, @NonNull float[] h, @NonNull float[] out2) {
        return bend.handlePosition(i, h, out2);
    }

    @Override
    public boolean bendDragTo(int i, @NonNull float[] hInv, float stageX, float stageY) {
        return bend.dragTo(i, hInv, stageX, stageY);
    }

    @Override
    public void beginBendGesture() {
        bend.begin();
        beginGesture();
    }

    @Override
    public void commitBendGesture(@NonNull String what) {
        bend.commit();
        commitGesture(what);
    }
}
