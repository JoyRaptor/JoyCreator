package com.fadcam.ui.faditor.puppet;


import com.fadcam.ui.faditor.avatar.DangleSim;
import com.fadcam.ui.faditor.avatar.PuppetRigSolver;
import com.fadcam.ui.faditor.transform.mesh.MeshPoseTrack;
import com.fadcam.ui.faditor.transform.mesh.MeshWarpSpec;
import com.fadcam.ui.faditor.transform.mesh.PuppetTopology;

/**
 * RUN THE DANGLE PINS, and write what they did into the pose track.
 *
 * <p>The last piece of wiring: {@code PuppetPin.Type.DANGLE} existed, its four sliders were
 * authored and saved, {@code DangleSim} was written and tested, and nothing in the app ever called
 * it. Hair, ears and tails were a pin type that did nothing.
 *
 * <h3>Baked, never live</h3>
 * <p>A verlet chain is a forward simulation: it can step from now to the next frame and has no way
 * to answer "what does this look like at five seconds" without running every frame in between. So
 * a timeline cannot scrub one. This runs it ONCE over the item's own span and writes ordinary
 * keyframes, after which scrubbing, exporting and undo all work because there is nothing left to
 * simulate. {@code PuppetPoseResolver} already calls this the bake-to-parameter-track doctrine;
 * this is the same doctrine applied to pins.
 *
 * <h3>What counts as a dangle chain</h3>
 * <p>A run of DANGLE pins hanging off something that is not one. Walking from each dangle pin that
 * has no dangle child back towards the root, the chain is every DANGLE pin plus the FIRST pin that
 * is not — the anchor, whose own animation is the excitation. Move the head and the hair follows,
 * with nothing plumbed between them.
 *
 * <p>Plain Java with no annotations, so this runs on the desktop harness where its proof
 * lives — the same reason PuppetPin and PuppetRig carry none.
 *
 * <p>A dangle pin with no bone at all hangs from the NEAREST non-dangle pin at rest (job 02): a
 * tail tip dropped next to the Waist pin swings when the Waist moves. With no such pin it is left
 * alone.
 *
 * <p>Every chain rests in the shape it was DRAWN (12-06): left alone a tail does not move, and
 * when its anchor moves it swings and settles back to the drawing. It used to drop straight
 * down at the first frame, and with one other pin holding the picture that turned the whole
 * figure onto its side.
 */
public final class PuppetDangleBake {

    private PuppetDangleBake() {}

    /**
     * Simulation step. 33ms is a frame at 30fps; the bake is the same on every phone because this
     * is fixed rather than taken from playback, which is what makes a reopened project produce the
     * performance that was approved rather than a new one.
     */
    private static final int STEP_MS = 33;

    /** Longest span worth baking, so a dangle on an hour-long still cannot lock the UI. */
    private static final long MAX_SPAN_MS = 60_000L;

    /**
     * Bake every dangle chain in {@code rig} into {@code spec}'s pose track.
     *
     * @param spanMs how long the item is on screen; the bake covers 0..spanMs in its own local time
     * @return how many chains were baked
     */
    public static int bakeAll(MeshWarpSpec spec, PuppetRig rig, long spanMs) {
        if (spec == null || rig == null) return 0;
        if (!(spec.topology() instanceof PuppetTopology)) return 0;
        PuppetTopology topo = (PuppetTopology) spec.topology();
        if (topo.handleCount() != rig.pinCount()) return 0;      // a stale mesh bakes nothing
        long span = Math.min(MAX_SPAN_MS, spanMs);
        if (span < STEP_MS * 2L) return 0;

        float[] rest = new float[rig.pinCount() * 2];
        for (int i = 0; i < rig.pinCount(); i++) {
            rest[i * 2] = topo.handleRestX(i);
            rest[i * 2 + 1] = topo.handleRestY(i);
        }
        strip(spec, rig);
        MeshPoseTrack track = spec.ensureTrack();
        if (track.arity() != topo.handleArity()) return 0;
        // The person's own keys, as they stand before the simulation writes over the tail's share.
        MeshPoseTrack own = track.copy();
        // A picture bent by hand with no keys: the simulation starts from that bend, not from flat.
        if (track.isEmpty()) track.put(0L, spec.handles(), LINEAR);

        int baked = 0;
        for (int i = 0; i < rig.pinCount(); i++) {
            if (rig.pin(i).type != PuppetPin.Type.DANGLE) continue;
            if (hasDangleChild(rig, i)) continue;                // only bake from the TIP
            int[] chain = dangleChain(rig, i);
            if (chain == null && !hasAnyBone(rig, i)) chain = loneChain(rig, rest, i);
            if (chain == null) continue;
            DangleSim.Params params = paramsFor(rig, rig.pin(i));
            PuppetRigSolver.Chain c = new PuppetRigSolver.Chain();
            c.pins = chain;
            if (PuppetRigSolver.bakeDangle(c, rest, track, 0L, span, STEP_MS, params) > 0) {
                settleOwnKeys(track, own, chain, span);
                baked++;
            }
        }
        if (baked == 0) spec.setTrack(own);
        else mark(track, own);
        return baked;
    }

    /**
     * The item may be longer than when its tail was baked: bake again if the swing stops short of the end, or starts
     * after the beginning. Never a first bake, and never for an item made shorter (its swing runs on past the edge,
     * unseen, and is there when it is made longer again).
     *
     * @return true when the swing was baked again
     */
    public static boolean cover(MeshWarpSpec spec, PuppetRig rig, long spanMs) {
        if (spec == null || rig == null || spec.track() == null) return false;
        boolean dangles = false;
        for (int i = 0; i < rig.pinCount(); i++) dangles |= rig.pin(i).type == PuppetPin.Type.DANGLE;
        if (!dangles) return false;
        adoptUnmarked(spec, rig);
        long first = Long.MAX_VALUE, last = Long.MIN_VALUE;
        for (MeshPoseTrack.Pose p : spec.track().poses()) {
            if (!p.derived && p.under == null) continue;
            first = Math.min(first, p.timeMs);
            last = Math.max(last, p.timeMs);
        }
        if (last == Long.MIN_VALUE) return false;
        if (first <= 0L && last + STEP_MS > Math.min(MAX_SPAN_MS, spanMs)) return false;
        return bakeAll(spec, rig, spanMs) > 0;
    }

    private static final String LINEAR = "LINEAR";

    /**
     * Take a bake away again: what is left is what the person keyed (or bent) by hand. EVERY edit
     * of the pins happens on this, with {@link #bakeAll} after it. An edit made on the baked track
     * met a key every 33 ms: a pin dragged by hand moved for one frame and jumped back, a take left
     * the old pose flickering through its end, and the tail never heard that its head had moved.
     *
     * @return true when there was a bake to take away
     */
    public static boolean strip(MeshWarpSpec spec, PuppetRig rig) {
        if (spec == null || spec.track() == null) return false;
        adoptUnmarked(spec, rig);
        return spec.track().stripDerived();
    }

    /** A bake saved before bakes were marked (12-23): a pose on every step that says nothing by itself is ours. */
    private static void adoptUnmarked(MeshWarpSpec spec, PuppetRig rig) {
        java.util.List<MeshPoseTrack.Pose> poses = spec.track().poses();
        int onStep = 0;
        for (MeshPoseTrack.Pose p : poses) {
            if (p.derived) return;
            if (p.timeMs % STEP_MS == 0) onStep++;
        }
        int n = poses.size();
        if (rig == null || n < 4 || spec.arity() != rig.pinCount() * 2) return;
        long length = poses.get(n - 1).timeMs - poses.get(0).timeMs;
        if (poses.get(0).timeMs != 0 || onStep < length / STEP_MS) return;     // not one on every step
        boolean dangles = false;
        for (int i = 0; i < rig.pinCount(); i++) dangles |= rig.pin(i).type == PuppetPin.Type.DANGLE;
        if (!dangles) return;
        float[] still = spec.handles();
        boolean[] ours = new boolean[n];
        for (int i = 0; i < n; i++) {
            MeshPoseTrack.Pose p = poses.get(i);
            if (p.timeMs % STEP_MS != 0 || p.autoEasing != null || p.presetOwned) continue;
            boolean says = false;
            for (int c = 0; c < p.values.length; c++) {
                if (rig.pin(c / 2).type == PuppetPin.Type.DANGLE) continue;
                float expect;
                if (i == 0 || i == n - 1) {
                    expect = still[c];                    // an end holds a value: only the resting one is nobody's
                } else {
                    MeshPoseTrack.Pose a = poses.get(i - 1), b = poses.get(i + 1);
                    float u = (p.timeMs - a.timeMs) / (float) Math.max(1L, b.timeMs - a.timeMs);
                    expect = a.values[c] + (b.values[c] - a.values[c]) * u;
                }
                says |= Math.abs(p.values[c] - expect) > 1e-4f;
            }
            ours[i] = !says;
        }
        for (int i = 0; i < n; i++) poses.get(i).derived = ours[i];
    }

    /**
     * A key of the person's own that falls BETWEEN two steps gets the tail's place at that moment
     * too; left alone it would hold the tail still for that one instant, which shows as a twitch.
     */
    private static void settleOwnKeys(MeshPoseTrack track, MeshPoseTrack own, int[] chain, long span) {
        long last = span / STEP_MS * STEP_MS;
        for (MeshPoseTrack.Pose k : own.poses()) {
            if (k.timeMs >= 0 && k.timeMs <= last && k.timeMs % STEP_MS == 0) continue;
            long lo = Math.max(0L, Math.min(last, Math.floorDiv(k.timeMs, STEP_MS) * (long) STEP_MS));
            long hi = k.timeMs < 0 ? lo : Math.min(last, lo + STEP_MS);
            MeshPoseTrack.Pose at = poseAt(track, k.timeMs), a = poseAt(track, lo), b = poseAt(track, hi);
            if (at == null || a == null || b == null) continue;
            float u = hi == lo ? 0f : (k.timeMs - lo) / (float) (hi - lo);
            for (int i = 1; i < chain.length; i++) for (int c = chain[i] * 2; c <= chain[i] * 2 + 1; c++) {
                at.values[c] = a.values[c] + (b.values[c] - a.values[c]) * u;
            }
        }
    }

    /** Say which poses the simulation made, and keep the person's values under the ones it wrote over. */
    private static void mark(MeshPoseTrack track, MeshPoseTrack own) {
        for (MeshPoseTrack.Pose p : track.poses()) {
            MeshPoseTrack.Pose k = poseAt(own, p.timeMs);
            if (k == null) {
                p.derived = true;
                p.easing = LINEAR;                        // (33 ms apart: anything else shimmers)
            } else {
                p.easing = k.easing;
                p.under = k.values.clone();
            }
        }
    }

    private static MeshPoseTrack.Pose poseAt(MeshPoseTrack track, long t) {
        for (MeshPoseTrack.Pose p : track.poses()) if (p.timeMs == t) return p;
        return null;
    }

    /** True when any bone starts or ends at this pin. */
    private static boolean hasAnyBone(PuppetRig rig, int pin) {
        for (int b = 0; b < rig.boneCount(); b++) {
            PuppetRig.Bone bone = rig.bone(b);
            if (bone.rootPin == pin || bone.tipPin == pin) return true;
        }
        return false;
    }

    /**
     * A Dangle pin with no bone hangs from the nearest non-dangle pin at rest, so dragging that
     * pin (the Waist) swings it. Null when the rig has no such pin.
     */
    private static int[] loneChain(PuppetRig rig, float[] rest, int pin) {
        int best = -1;
        float bestD = Float.MAX_VALUE;
        for (int j = 0; j < rig.pinCount(); j++) {
            if (rig.pin(j).type == PuppetPin.Type.DANGLE) continue;
            float dx = rest[j * 2] - rest[pin * 2], dy = rest[j * 2 + 1] - rest[pin * 2 + 1];
            float d = dx * dx + dy * dy;
            if (d < bestD) { bestD = d; best = j; }
        }
        return best < 0 ? null : new int[]{best, pin};
    }

    /** True when some other DANGLE pin hangs off this one, so this is not the end of the chain. */
    private static boolean hasDangleChild(PuppetRig rig, int pin) {
        for (int b = 0; b < rig.boneCount(); b++) {
            PuppetRig.Bone bone = rig.bone(b);
            if (bone.rootPin != pin) continue;
            if (bone.tipPin >= 0 && bone.tipPin < rig.pinCount()
                    && rig.pin(bone.tipPin).type == PuppetPin.Type.DANGLE) {
                return true;
            }
        }
        return false;
    }

    /**
     * The chain hanging off an anchor, ROOT FIRST — the order {@code PuppetRigSolver} expects.
     *
     * @return null when the pin has no anchor to hang from, or the chain is too short to swing
     */
    private static int[] dangleChain(PuppetRig rig, int tip) {
        int[] toRoot = rig.chainToRoot(tip);                     // tip .. root
        if (toRoot == null || toRoot.length < 2) return null;
        // Walk outward from the tip, keeping dangle pins, and stop on the FIRST that is not —
        // that one is the anchor and belongs in the chain as its fixed end.
        int keep = 1;
        while (keep < toRoot.length && rig.pin(toRoot[keep]).type == PuppetPin.Type.DANGLE) keep++;
        if (keep >= toRoot.length) return null;                  // all dangle, nothing anchors it
        keep++;                                                  // include the anchor itself
        int[] out = new int[keep];
        for (int i = 0; i < keep; i++) out[i] = toRoot[keep - 1 - i];
        return out.length >= 2 ? out : null;
    }

    /**
     * The drawer's sliders as physics. The tip pin's feel settings drive the whole chain, because
     * a tail with a different mass per segment is a control nobody asked for and four more sliders
     * to reconcile.
     */
    private static DangleSim.Params paramsFor(PuppetRig rig, PuppetPin tip) {
        DangleSim.Params p = PuppetRigSolver.paramsFor(rig.gravity, rig.wind, rig.windDirDeg,
                tip.spring, tip.settle, tip.mass, tip.maxStretch);
        // A puppet's tail is drawn the way it rests. Hanging it straight down at frame 0 turned
        // a whole figure onto its side when only one other pin held it (ANI-1, 12-05 Note 9).
        p.holdRestShape = true;
        return p;
    }
}
