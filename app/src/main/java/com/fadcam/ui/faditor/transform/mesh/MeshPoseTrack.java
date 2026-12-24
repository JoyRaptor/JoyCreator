package com.fadcam.ui.faditor.transform.mesh;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * ANIMATED DEFORMATION: a sorted list of POSES, where one pose is the WHOLE set of authored handle
 * values at one instant.
 *
 * <p>The track is typed on ONE number — {@link #arity()}, the count of floats in a pose — and that
 * number comes from the topology. It has no idea whether those floats are twenty-five lattice
 * nudges or seven puppet pins. That is the point: <b>puppeteering inherits this file unchanged.</b></p>
 *
 * <h3>Why this is a separate type and not fifty KeyframeTracks</h3>
 * <p>A 5x5 lattice is fifty floats. {@code KeyframeSet} holds one float per named track and
 * {@code KeyframeCodec} is a generic {@code property -> [{t,v,e}]} map, so fifty tracks would
 * serialise perfectly happily. Nothing would <i>fail</i>. What would happen instead is fifty
 * diamonds in the keyframe drawer and fifty track writes for one drag of one dot — while the
 * owner's standing ruling is that one press of undo takes back one gesture. Fifty would ship, and
 * then need unpicking.</p>
 *
 * <p>So the guard is structural rather than a rule someone has to remember:</p>
 * <ul>
 *   <li><b>Every write stores a whole pose.</b> {@link #put} takes one; {@link #putComponents} and
 *       {@link #putHandle} name a few components and fill the rest from the value the track was
 *       already producing at that instant. Either way the unit of storage is the pose, so fifty
 *       independently-timed per-handle key lists are not discouraged, they are
 *       <i>unrepresentable</i>.
 *       <p><i>Amended 2026-09-15.</i> This file used to say there was no API that could address a
 *       single handle — true, and right for a lattice dot, but wrong for a puppet pin, which is
 *       named, selectable and individually performable. Without a per-pin write, live overdub is
 *       impossible: recording pin B erases pin A. The guard that actually mattered was never
 *       "one write per gesture", it was "one pose per instant", and that one still holds
 *       absolutely.</p></li>
 *   <li><b>One pose is one diamond.</b> {@link #times} returns one entry per pose — the single
 *       "Shape" diamond the design promised, at every level and for every topology.</li>
 *   <li><b>Every pose shares the track's arity.</b> {@link #put} refuses an array of the wrong
 *       length, so the whole family of "keyframe A is 9 points and keyframe B is 25" bugs cannot
 *       exist. Changing topology goes through {@link #remap}, which rewrites every pose at once.</li>
 * </ul>
 *
 * <h3>Interpolation semantics are copied, not invented</h3>
 * <p>{@link #valueAt} is {@code KeyframeTrack.valueAt} with a vector where the float was: empty
 * gives nothing, one pose is a constant, values are HELD (not extrapolated) outside the range, and
 * a span's progress runs through the LEFT pose's easing — including {@code Easing.HOLD} returning 0
 * so the value steps. Deliberately identical, because a bend that eased differently from the
 * position it is attached to would look broken and nobody would be able to say why.</p>
 *
 * <p>No Android imports, and no FadCam import at all — see {@link Curve}.</p>
 */
public final class MeshPoseTrack {

    /**
     * The easing seam. This package must stay loadable on the desktop JVM harness and liftable into
     * another app, so it cannot import {@code com.fadcam.ui.faditor.keyframe.Easing} (which imports
     * {@code androidx.annotation}). A pose therefore stores the easing's NAME and asks a
     * {@link Curve} to apply it.
     *
     * <p>The one-line adapter the app installs is
     * {@code track.setCurve((name, t) -> Easing.fromName(name).apply(t))} — so there is exactly one
     * easing implementation in the app, not a second copy here that could drift from the first.
     * With no curve installed the track interpolates linearly, which is what the harness uses.</p>
     */
    public interface Curve {
        float apply(String easingName, float t);
    }

    /** Rewrites one pose when the topology changes. Supplied by whichever lane owns the topology. */
    public interface Remapper {
        float[] remap(float[] pose);
    }

    /** Default easing name, matching {@code Easing.fromName}'s own fallback. */
    public static final String DEFAULT_EASING = "EASE_IN_OUT";

    /** One instant of the whole deformation. */
    public static final class Pose {
        public long timeMs;
        /** The complete authored pose at this instant. Length is the track's arity. */
        public final float[] values;
        public String easing;
        /** True when an animation preset owns this pose, mirroring {@code Keyframe.presetOwned}. */
        public boolean presetOwned;
        /**
         * Per-key easing override (P053). Null = automatic: {@link #easing} is whatever the fit or the default chose. Non-null =
         * the person picked {@link #easing} by hand, and this is the automatic guess it replaced, so one tap goes back to it.
         * Nothing re-describes an overridden key (the fit skips it, a drag over it keeps its curve).
         */
        public String autoEasing;
        /**
         * True for a pose nobody keyed: a simulation (a Dangle tail) wrote it so the motion can be
         * scrubbed. {@link #stripDerived} takes these away again, which gives back exactly the keys
         * the person made, so an edit is made on those and the simulation is run afresh after it.
         */
        public boolean derived;
        /** On a person's own key that a simulation wrote over: the values they had keyed. Null otherwise. */
        public float[] under;

        Pose(long timeMs, float[] values, String easing) {
            this.timeMs = timeMs;
            this.values = values;
            this.easing = easing == null ? DEFAULT_EASING : easing;
        }

        public Pose copy() {
            Pose p = new Pose(timeMs, values.clone(), easing);
            p.presetOwned = presetOwned;
            p.autoEasing = autoEasing;
            p.derived = derived;
            p.under = under == null ? null : under.clone();
            return p;
        }
    }

    private int arity;
    private final List<Pose> poses = new ArrayList<>();
    private Curve curve;

    public MeshPoseTrack(int arity) {
        this.arity = Math.max(0, arity);
    }

    /** Floats in one pose. The topology's {@code handleArity()}, and nothing else. */
    public int arity() { return arity; }

    public int size() { return poses.size(); }

    public boolean isEmpty() { return poses.isEmpty(); }

    /** Two or more poses is what "this deformation actually moves" means. */
    public boolean isAnimated() { return poses.size() >= 2; }

    public List<Pose> poses() { return Collections.unmodifiableList(poses); }

    public void setCurve(Curve c) { this.curve = c; }

    /** Tracks without an easing adapter interpolate linearly, regardless of the saved names. */
    public boolean hasCurve() { return curve != null; }

    /** The instants the drawer draws a diamond at — ONE per pose, never one per handle. */
    public long[] times() {
        long[] t = new long[poses.size()];
        for (int i = 0; i < t.length; i++) t[i] = poses.get(i).timeMs;
        return t;
    }

    /**
     * Write the whole pose at {@code timeMs}, replacing any pose already there.
     *
     * <p>This is the entire write surface, and it is why one gesture is one undo press: a drag calls
     * it exactly once, on commit, with the pose it ended on. There is no partial write to batch and
     * no per-handle write to collapse.</p>
     *
     * @return false when {@code values} is the wrong arity — refused rather than stored, so a
     *         mixed-arity track cannot come into existence
     */
    public boolean put(long timeMs, float[] values, String easingName) {
        if (values == null || values.length != arity) return false;
        for (int i = 0; i < poses.size(); i++) {
            if (poses.get(i).timeMs == timeMs) {
                Pose p = poses.get(i);
                System.arraycopy(values, 0, p.values, 0, arity);
                if (p.autoEasing == null) p.easing = easingName == null ? DEFAULT_EASING : easingName;   // (a hand-picked curve stays: P053)
                return true;
            }
        }
        poses.add(new Pose(timeMs, values.clone(), easingName));
        sort();
        return true;
    }

    /**
     * Write SOME components at {@code timeMs}, leaving every other handle exactly as the animation
     * already had it. This is what makes live overdub possible.
     *
     * <h3>Why this does not break the one-diamond rule above</h3>
     * <p>It still writes a whole pose — it just fills the components nobody named from
     * {@link #valueAt}, the value the track was already producing at that instant. So:
     * <ul>
     *   <li><b>Recording pin B does not erase pin A.</b> Pin A keeps the value it was interpolating
     *       to, rather than snapping to zero, which is the bug a naive whole-pose write causes and
     *       the reason section 5.1 of the UI spec asked for this.</li>
     *   <li><b>One pose is still one diamond and one undo.</b> There is no per-handle storage and
     *       therefore no per-handle key times to fall out of step — see {@link #simplifyRange}.</li>
     *   <li><b>A chain is written atomically</b> by naming all of its components in one call. The
     *       limb cannot tear between two half-written pins because there is no instant at which it
     *       is half-written.</li>
     * </ul>
     *
     * <p>Seeding from the interpolated value is also section 5.5's "anchor in": a punch-in inherits
     * the existing animated value, so the in-point never jumps.
     *
     * @param componentIndices indices into the pose — for a topology with two components per handle
     *                         that is {@code handle*2} and {@code handle*2+1}
     * @param values           one value per named index, in the same order
     * @return false when the arrays disagree or an index is out of range; nothing is written
     */
    public boolean putComponents(long timeMs, int[] componentIndices, float[] values,
                                 String easingName) {
        if (componentIndices == null || values == null) return false;
        if (componentIndices.length != values.length) return false;
        for (int idx : componentIndices) {
            if (idx < 0 || idx >= arity) return false;
        }
        float[] pose = new float[arity];
        // An empty track seeds zeros, which is the identity pose for every deformer in the family.
        valueAt(timeMs, pose);
        for (int k = 0; k < componentIndices.length; k++) pose[componentIndices[k]] = values[k];
        return put(timeMs, pose, easingName);
    }

    /**
     * One handle, at one time. Thin wrapper over {@link #putComponents} — the caller supplies
     * {@code MeshTopology.handleComponents()} because this file deliberately knows nothing about
     * topologies.
     */
    public boolean putHandle(long timeMs, int handleIndex, int componentsPerHandle,
                             float[] handleValues, String easingName) {
        if (handleValues == null || componentsPerHandle <= 0) return false;
        if (handleValues.length != componentsPerHandle) return false;
        int[] idx = new int[componentsPerHandle];
        for (int c = 0; c < componentsPerHandle; c++) idx[c] = handleIndex * componentsPerHandle + c;
        return putComponents(timeMs, idx, handleValues, easingName);
    }

    /**
     * The instants at which the named components actually carry information — the tape for one pin,
     * or for one chain.
     *
     * <p>Derived, never stored. A pose counts for these components when dropping it would move
     * them by more than {@code tolerance}; a pose written while recording a different pin
     * therefore does NOT show up as a key on this pin's tape, even though it is a real pose.
     *
     * <p>The ends always count: they are where a value starts and stops being held.
     */
    public long[] componentTimes(int[] componentIndices, float tolerance) {
        for (Pose p : poses) {
            if (!p.derived) continue;
            MeshPoseTrack own = copy();        // a simulated pose is not a key anybody made
            own.stripDerived();
            return own.componentTimes(componentIndices, tolerance);
        }
        if (componentIndices == null || componentIndices.length == 0 || poses.size() == 0) {
            return new long[0];
        }
        int n = poses.size();
        if (n <= 2) return times();
        java.util.ArrayList<Long> out = new java.util.ArrayList<>();
        out.add(poses.get(0).timeMs);
        for (int i = 1; i < n - 1; i++) {
            if (componentError(i - 1, i, i + 1, componentIndices) > tolerance) {
                out.add(poses.get(i).timeMs);
            }
        }
        out.add(poses.get(n - 1).timeMs);
        long[] t = new long[out.size()];
        for (int i = 0; i < t.length; i++) t[i] = out.get(i);
        return t;
    }

    /**
     * Thin the poses in {@code [fromMs, toMs]}, greedily dropping the least-informative one until
     * dropping another would move some component by more than {@code tolerance}.
     *
     * <h3>A chain simplifies on ONE set of key times, and this is why</h3>
     * <p>Section 5.2 of the UI spec warns that thinning each pin of an arm independently lands its
     * keys at different instants, after which the chain solves to a different shape between them
     * and the limb wobbles. That failure is <b>unrepresentable</b> here: the unit of storage is the
     * pose, so a pose is either kept for everyone or dropped for everyone. The error test below is
     * a MAXIMUM over every component, so a pose that matters to the wrist is kept for the elbow
     * too, at the same instant, by construction rather than by discipline.
     *
     * <p>Poses outside the range are never touched — a take covers part of a timeline.
     *
     * @return how many poses were removed
     */
    public int simplifyRange(long fromMs, long toMs, float tolerance) {
        return simplifyRange(fromMs, toMs, tolerance, Long.MAX_VALUE);
    }

    /**
     * As above, but never leave two neighbouring poses more than {@code maxGapMs} apart where
     * thinning made the gap: a pose whose removal would open a wider gap is kept, however little
     * it says. The puppet tape reads keys closer than its run gap as one performance (one bar to
     * slide or stretch), so a take thinned past that gap fell apart into loose keys.
     */
    public int simplifyRange(long fromMs, long toMs, float tolerance, long maxGapMs) {
        if (tolerance < 0f || poses.size() <= 2) return 0;
        int[] all = new int[arity];
        for (int i = 0; i < arity; i++) all[i] = i;
        int removed = 0;
        while (true) {
            int best = -1;
            float bestErr = Float.MAX_VALUE;
            for (int i = 1; i < poses.size() - 1; i++) {
                long t = poses.get(i).timeMs;
                if (t < fromMs || t > toMs) continue;
                // A pose that an animation preset owns is not ours to thin away.
                if (poses.get(i).presetOwned) continue;
                if (poses.get(i + 1).timeMs - poses.get(i - 1).timeMs > maxGapMs) continue;
                float err = componentError(i - 1, i, i + 1, all);
                if (err < bestErr) { bestErr = err; best = i; }
            }
            if (best < 0 || bestErr > tolerance) break;
            poses.remove(best);
            removed++;
            if (poses.size() <= 2) break;
        }
        return removed;
    }

    /**
     * How far the named components would move if pose {@code mid} were dropped and the span
     * {@code left..right} interpolated straight through. The easing is deliberately ignored here:
     * this asks about the SHAPE of the data, and a hold curve would otherwise report every pose as
     * indispensable.
     */
    private float componentError(int left, int mid, int right, int[] componentIndices) {
        Pose a = poses.get(left), m = poses.get(mid), b = poses.get(right);
        long span = b.timeMs - a.timeMs;
        float t = span <= 0 ? 0f : (m.timeMs - a.timeMs) / (float) span;
        float worst = 0f;
        for (int idx : componentIndices) {
            if (idx < 0 || idx >= arity) continue;
            float lerped = a.values[idx] + (b.values[idx] - a.values[idx]) * t;
            float err = Math.abs(m.values[idx] - lerped);
            if (err > worst) worst = err;
        }
        return worst;
    }

    public void removeAt(long timeMs) {
        for (int i = 0; i < poses.size(); i++) {
            if (poses.get(i).timeMs == timeMs) {
                poses.remove(i);
                return;
            }
        }
    }

    public void clear() { poses.clear(); }

    /**
     * The pose at {@code timeMs}, written into {@code out}.
     *
     * <p>Allocation-free — {@code out} is the caller's, and a renderer holds one for the life of its
     * GL thread. Fifty component lerps per frame is noise next to a single texture fetch.</p>
     *
     * @return false when the track is empty or {@code out} is too short; {@code out} is then
     *         untouched and the caller uses the spec's static pose
     */
    public boolean valueAt(long timeMs, float[] out) {
        if (poses.isEmpty() || out == null || out.length < arity) return false;
        int n = arity;
        if (poses.size() == 1) {
            System.arraycopy(poses.get(0).values, 0, out, 0, n);
            return true;
        }
        Pose first = poses.get(0);
        if (timeMs <= first.timeMs) {
            System.arraycopy(first.values, 0, out, 0, n);
            return true;
        }
        Pose last = poses.get(poses.size() - 1);
        if (timeMs >= last.timeMs) {
            System.arraycopy(last.values, 0, out, 0, n);
            return true;
        }
        for (int i = 0; i < poses.size() - 1; i++) {
            Pose a = poses.get(i), b = poses.get(i + 1);
            if (timeMs >= a.timeMs && timeMs <= b.timeMs) {
                long span = b.timeMs - a.timeMs;
                if (span <= 0) {
                    System.arraycopy(b.values, 0, out, 0, n);
                    return true;
                }
                float t = (timeMs - a.timeMs) / (float) span;
                interpolate(a, b, t, out);
                return true;
            }
        }
        System.arraycopy(last.values, 0, out, 0, n);
        return true;
    }

    /** Sample an exposure tap without rounding its time or changing the authored millisecond keys. */
    public boolean valueAtMicros(long timeUs, float[] out) {
        if (poses.isEmpty() || out == null || out.length < arity) return false;
        long wholeMs = Math.floorDiv(timeUs, 1000L);
        long subMsUs = Math.floorMod(timeUs, 1000L);
        int firstAfter = 0;
        int end = poses.size();
        while (firstAfter < end) {
            int middle = (firstAfter + end) >>> 1;
            if (poses.get(middle).timeMs <= wholeMs) firstAfter = middle + 1;
            else end = middle;
        }
        Pose left = poses.get(Math.max(0, firstAfter - 1));
        if (firstAfter == 0 || firstAfter == poses.size() || (wholeMs == left.timeMs && subMsUs == 0)) {
            System.arraycopy(left.values, 0, out, 0, arity);
            return true;
        }
        Pose right = poses.get(firstAfter);
        double elapsed = millisBetween(wholeMs, left.timeMs) + subMsUs / 1000.0;
        double span = millisBetween(right.timeMs, left.timeMs);
        double exactProgress = elapsed / span;
        // Rounding to a float must never release a hold or enter the next stair early.
        float progress = Math.min(Math.nextDown(1f), (float) exactProgress);
        if (curve != null && "STAIRS_4".equals(left.easing) && progress > exactProgress
                && (progress == 0.25f || progress == 0.5f || progress == 0.75f)) {
            progress = Math.nextDown(progress);
        }
        interpolate(left, right, progress, out);
        return true;
    }

    private void interpolate(Pose left, Pose right, float progress, float[] out) {
        float eased = curve == null ? progress : curve.apply(left.easing, progress);
        for (int k = 0; k < arity; k++) {
            out[k] = left.values[k] + (right.values[k] - left.values[k]) * eased;
        }
    }

    private static double millisBetween(long later, long earlier) {
        long difference = later - earlier;
        return difference >= 0 ? difference : (double) later - earlier;
    }

    /**
     * Move every pose along this track's own time base.
     *
     * <p>{@code KeyframeSet.shiftAll}'s contract, including the part that matters: <b>negative times
     * are kept, not clamped.</b> Trimming an object's start later pushes early poses before its own
     * zero; the lookup floors at zero so such a pose is never reached, but it still shapes the
     * interpolation into the first visible one — and trimming back out restores it exactly. Clamping
     * to zero would pile several poses onto one instant and destroy the animation irreversibly,
     * which a trim handle may not do.</p>
     */
    public void shiftAll(long deltaMs) {
        if (deltaMs == 0) return;
        for (Pose p : poses) p.timeMs += deltaMs;
    }

    /** The object's speed changed: every pose from time 0 out by {@code ratio}, so it stays on the moment it was put on. */
    public void scaleAll(double ratio) {
        if (ratio == 1d || !(ratio > 0d)) return;
        for (Pose p : poses) p.timeMs = Math.round(p.timeMs * ratio);
    }

    /** A split healed: this track's poses up to {@code cutMs}, then the other's from its own start on. */
    public void joinAfter(MeshPoseTrack right, long cutMs) {
        if (right == null || right.arity != arity || right.poses.isEmpty()) return;
        poses.removeIf(p -> p.timeMs > cutMs);
        boolean held = !poses.isEmpty() && poses.get(poses.size() - 1).timeMs == cutMs;
        for (Pose p : right.poses) {
            if (p.timeMs < 0 || (p.timeMs == 0 && held)) continue;
            Pose q = p.copy();
            q.timeMs += cutMs;
            poses.add(q);
        }
        sort();
    }

    // ══ RANGED TIME EDITS — sliding, stretching and retiming a performance ════════
    //
    // SPEC_20260915_PUPPET_UI §01 promised three gestures on a recorded bar: drag its body to
    // slide the performance, drag a cap to stretch it, drag a key inside it to retime one moment.
    // Until 2026-09-16 this file offered shiftAll and nothing ranged, so none of the three could
    // be built and all three were deferred in the spec's own section 7.
    //
    // THE RULE ALL THREE SHARE: a time edit NEVER destroys a key. Every one of them CLAMPS at the
    // nearest key outside what is moving, the way a clip on a timeline stops at its neighbour
    // rather than sliding through it. The alternative — letting a moved key land on a stationary
    // one and silently dropping the loser — is a data loss with no undo affordance and no visible
    // cause, which is exactly the class of bug that makes people stop trusting a gesture.
    // Each method therefore returns the delta it ACTUALLY applied, so the caller can draw the
    // performance where it really went rather than where the finger is.

    /**
     * Slide every pose in {@code [fromMs, toMs]} by {@code deltaMs}, clamped at its neighbours.
     *
     * @return the delta actually applied, which is 0 when the block is already against a stop
     */
    public long shiftRange(long fromMs, long toMs, long deltaMs) {
        if (deltaMs == 0 || poses.isEmpty() || toMs < fromMs) return 0L;

        long first = Long.MAX_VALUE, last = Long.MIN_VALUE;
        long roomBefore = Long.MIN_VALUE, roomAfter = Long.MAX_VALUE;
        int moving = 0;
        for (Pose p : poses) {
            if (p.timeMs >= fromMs && p.timeMs <= toMs) {
                moving++;
                if (p.timeMs < first) first = p.timeMs;
                if (p.timeMs > last) last = p.timeMs;
            } else if (p.timeMs < fromMs) {
                if (p.timeMs > roomBefore) roomBefore = p.timeMs;
            } else {
                if (p.timeMs < roomAfter) roomAfter = p.timeMs;
            }
        }
        if (moving == 0) return 0L;

        // One frame of daylight either side, so a slid performance never ends up sharing an
        // instant with the key it stopped against.
        long applied = deltaMs;
        if (roomBefore != Long.MIN_VALUE) applied = Math.max(applied, roomBefore + 1 - first);
        if (roomAfter != Long.MAX_VALUE) applied = Math.min(applied, roomAfter - 1 - last);
        if (applied == 0L) return 0L;
        // A clamp must never flip the direction of the drag: if there is no room at all, refuse.
        if ((applied > 0) != (deltaMs > 0)) return 0L;

        for (Pose p : poses) {
            if (p.timeMs >= fromMs && p.timeMs <= toMs) p.timeMs += applied;
        }
        sort();
        return applied;
    }

    /**
     * Stretch or squeeze {@code [fromMs, toMs]} about {@code anchorMs}, clamped at its neighbours.
     *
     * <p>The anchor is the cap that is NOT being dragged, so the end under the finger moves and
     * the other end stays exactly where the performance already started.
     *
     * @param factor how much longer the span becomes; 1 is unchanged, 0.5 half as long
     * @return the factor actually applied, which may be smaller than asked
     */
    public float scaleRange(long fromMs, long toMs, long anchorMs, float factor) {
        if (poses.isEmpty() || toMs < fromMs || factor <= 0f || Float.isNaN(factor)) return 1f;

        long first = Long.MAX_VALUE, last = Long.MIN_VALUE;
        long roomBefore = Long.MIN_VALUE, roomAfter = Long.MAX_VALUE;
        int moving = 0;
        for (Pose p : poses) {
            if (p.timeMs >= fromMs && p.timeMs <= toMs) {
                moving++;
                if (p.timeMs < first) first = p.timeMs;
                if (p.timeMs > last) last = p.timeMs;
            } else if (p.timeMs < fromMs) {
                if (p.timeMs > roomBefore) roomBefore = p.timeMs;
            } else {
                if (p.timeMs < roomAfter) roomAfter = p.timeMs;
            }
        }
        // Fewer than three keys has no inside to stretch, and a zero-length span cannot be
        // scaled at all — multiplying nothing by anything is still nothing.
        if (moving < 3 || last <= first) return 1f;

        float applied = factor;
        // Never squeeze a performance below MIN_SPAN_MS: past that the keys quantise onto the
        // same millisecond and the gesture becomes irreversible.
        float minFactor = MIN_SPAN_MS / (float) (last - first);
        if (applied < minFactor) applied = minFactor;
        if (applied > 1f) {
            // Growing: whichever end moves must stop short of its neighbour.
            if (anchorMs <= first && roomAfter != Long.MAX_VALUE) {
                long room = roomAfter - 1 - anchorMs;
                if (room > 0) applied = Math.min(applied, room / (float) (last - anchorMs));
            } else if (anchorMs >= last && roomBefore != Long.MIN_VALUE) {
                long room = anchorMs - (roomBefore + 1);
                if (room > 0) applied = Math.min(applied, room / (float) (anchorMs - first));
            }
            if (applied < 1f) applied = 1f;      // a clamp may shrink the growth, never invert it
        }
        if (Math.abs(applied - 1f) < 1e-4f) return 1f;

        for (Pose p : poses) {
            if (p.timeMs >= fromMs && p.timeMs <= toMs) {
                p.timeMs = anchorMs + Math.round((p.timeMs - anchorMs) * (double) applied);
            }
        }
        // Scaling rounds, and rounding can put two keys on one instant at the squeezed end.
        // Nudging is lossless; dropping one would not be.
        spreadCollisions(fromMs, toMs);
        sort();
        return applied;
    }

    /**
     * As {@link #scaleRange(long, long, long, float)}, then fill every gap the stretch opened
     * wider than {@code maxGapMs} with poses read off the motion itself.
     *
     * <p>The puppet tape reads keys closer than its run gap as one performance. A take's keys sit
     * just under that gap (thinning keeps them there), so stretching it by even a fifth spread them
     * past it and the bar fell apart into loose keys that could no longer be stretched back (Note 9
     * queue 1017, 12-11). The filled poses sit ON the curve the stretched take already plays, each
     * piece straight (or held, where the segment was a hold), so playback is unchanged to within a
     * few frames' spacing and the take stays one bar.
     */
    public float scaleRange(long fromMs, long toMs, long anchorMs, float factor, long maxGapMs) {
        float applied = scaleRange(fromMs, toMs, anchorMs, factor);
        if (applied > 1f && maxGapMs > 0) {
            long lo = Math.min(anchorMs + Math.round((fromMs - anchorMs) * (double) applied), fromMs);
            long hi = Math.max(anchorMs + Math.round((toMs - anchorMs) * (double) applied), toMs);
            fillGaps(lo, hi, maxGapMs);
        }
        return applied;
    }

    /**
     * Split every gap between neighbouring poses inside {@code [fromMs, toMs]} that is wider than
     * {@code maxGapMs} into equal pieces, the new poses taking the values the track plays there.
     *
     * @return how many poses were added
     */
    public int fillGaps(long fromMs, long toMs, long maxGapMs) {
        if (maxGapMs <= 0 || poses.size() < 2) return 0;
        int added = 0;
        for (int i = 0; i + 1 < poses.size(); i++) {
            Pose a = poses.get(i), b = poses.get(i + 1);
            if (a.timeMs < fromMs || b.timeMs > toMs) continue;
            long gap = b.timeMs - a.timeMs;
            if (gap <= maxGapMs) continue;
            int pieces = (int) ((gap + maxGapMs - 1) / maxGapMs);
            String piece = "HOLD".equals(a.easing) ? "HOLD" : "LINEAR";
            java.util.List<Pose> fill = new java.util.ArrayList<>();
            for (int k = 1; k < pieces; k++) {
                long t = a.timeMs + Math.round(gap * k / (double) pieces);
                float[] v = new float[arity];
                interpolate(a, b, (t - a.timeMs) / (float) gap, v);
                fill.add(new Pose(t, v, piece));
            }
            // The left pose's curve was for the whole gap; each piece is now a straight sample of it.
            if (a.autoEasing == null) a.easing = piece;
            poses.addAll(i + 1, fill);
            i += fill.size();
            added += fill.size();
        }
        return added;
    }

    /**
     * Retime ONE key, clamped between the keys either side of it.
     *
     * @return the time it ended up at, which equals {@code fromMs} when it could not move
     */
    public long moveKey(long fromMs, long toMs) {
        int at = -1;
        for (int i = 0; i < poses.size(); i++) {
            if (poses.get(i).timeMs == fromMs) { at = i; break; }
        }
        if (at < 0 || fromMs == toMs) return fromMs;

        long lo = at > 0 ? poses.get(at - 1).timeMs + 1 : Long.MIN_VALUE;
        long hi = at < poses.size() - 1 ? poses.get(at + 1).timeMs - 1 : Long.MAX_VALUE;
        long landed = Math.max(lo, Math.min(hi, toMs));
        if (landed == fromMs) return fromMs;
        poses.get(at).timeMs = landed;
        sort();
        return landed;
    }

    /** The shortest a performance may be squeezed to. Below this, keys collide on one frame. */
    public static final long MIN_SPAN_MS = 100L;

    /**
     * Push apart any two poses in the range that rounding landed on the same millisecond.
     *
     * <p>Lossless by construction: it only ever moves the later of a colliding pair forward by
     * one, which cannot pass the pose after it without that one being pushed too.
     */
    private void spreadCollisions(long fromMs, long toMs) {
        sort();
        for (int i = 1; i < poses.size(); i++) {
            Pose prev = poses.get(i - 1), cur = poses.get(i);
            if (cur.timeMs > prev.timeMs) continue;
            if (cur.timeMs < fromMs - 1 || cur.timeMs > toMs + 1) continue;
            cur.timeMs = prev.timeMs + 1;
        }
    }

    /**
     * Rewrite every pose for a new topology, all at once.
     *
     * <p>The rewriting RULE is the topology lane's ({@link LatticeDeformer#subdivide} for the grid;
     * a pin resample for a puppet). This file only guarantees that no pose is left behind, which is
     * the invariant that makes mixed arity impossible.</p>
     *
     * @return false when the remapper returned a pose of the wrong length for {@code newArity};
     *         the track is then left completely unchanged
     */
    public boolean remap(int newArity, Remapper remapper) {
        if (remapper == null || newArity < 0) return false;
        List<Pose> rebuilt = new ArrayList<>(poses.size());
        for (Pose p : poses) {
            float[] v = remapper.remap(p.values);
            if (v == null || v.length != newArity) return false;
            Pose q = new Pose(p.timeMs, v, p.easing);
            q.presetOwned = p.presetOwned;
            q.autoEasing = p.autoEasing;
            q.derived = p.derived;
            if (p.under != null) {
                float[] u = remapper.remap(p.under);
                if (u != null && u.length == newArity) q.under = u;
            }
            rebuilt.add(q);
        }
        poses.clear();
        poses.addAll(rebuilt);
        arity = newArity;
        return true;
    }

    /**
     * Pick this key's easing by hand (P053). The first pick remembers the automatic guess it replaced; later picks keep that memory.
     * @return false when there is no key at {@code timeMs}, or an animation preset owns it
     */
    public boolean overrideEasing(long timeMs, String easingName) {
        if (easingName == null) return false;
        for (Pose p : poses) {
            if (p.timeMs != timeMs) continue;
            if (p.presetOwned) return false;
            if (p.autoEasing == null) p.autoEasing = p.easing == null ? DEFAULT_EASING : p.easing;
            p.easing = easingName;
            return true;
        }
        return false;
    }

    /** One tap back to automatic: the key gets the guess it had before it was overridden. @return false when it was not overridden. */
    public boolean easingBackToAutomatic(long timeMs) {
        for (Pose p : poses) {
            if (p.timeMs != timeMs) continue;
            if (p.autoEasing == null) return false;
            p.easing = p.autoEasing;
            p.autoEasing = null;
            return true;
        }
        return false;
    }

    /**
     * Take away everything a simulation wrote: its own poses go, and a key it wrote over gets the
     * person's values back.
     *
     * @return true when there was something to take away
     */
    public boolean stripDerived() {
        boolean any = false;
        for (int i = poses.size() - 1; i >= 0; i--) {
            Pose p = poses.get(i);
            if (p.derived) {
                poses.remove(i);
                any = true;
            } else if (p.under != null) {
                if (p.under.length == p.values.length) System.arraycopy(p.under, 0, p.values, 0, p.values.length);
                p.under = null;
                any = true;
            }
        }
        return any;
    }

    public MeshPoseTrack copy() {
        MeshPoseTrack t = new MeshPoseTrack(arity);
        for (Pose p : poses) t.poses.add(p.copy());
        t.curve = curve;
        return t;
    }

    private void sort() {
        Collections.sort(poses, new java.util.Comparator<Pose>() {
            @Override public int compare(Pose a, Pose b) { return Long.compare(a.timeMs, b.timeMs); }
        });
    }
}
