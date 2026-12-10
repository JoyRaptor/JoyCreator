package com.fadcam.ui.faditor.puppet;

import com.fadcam.ui.faditor.transform.mesh.MeshPoseTrack;
import com.fadcam.ui.faditor.transform.mesh.MeshWarpSpec;
import com.fadcam.ui.faditor.transform.mesh.PuppetPoseRemap;
import com.fadcam.ui.faditor.transform.mesh.PuppetTopology;

/**
 * OUTLINE IN, PUPPET OUT: the half of {@link PuppetMeshBuilder} that needs no picture.
 *
 * <p>Split out for P010 stage 2 (pins on video) so the picture path and the video path share it
 * line for line: a picture's outline is traced from its alpha ({@code PuppetMeshBuilder.build}),
 * a video frame's is the frame's own rectangle ({@link #frameRing}), and from there both go
 * through {@link #build} (the triangles, the weight table, every authored knob, the renderer's
 * budget) and {@link #carryPose} (a rebuild keeps the pose and every key). Platform-free, so the
 * harness runs the real thing ({@code tools/jvm-harness/run-pippuppet.sh}).
 *
 * <p>The budgets are parameters because they belong to the renderer ({@code MeshStampGl}); the
 * builder passes the renderer's own numbers so the two can never disagree.
 */
public final class PuppetRingMesh {

    private PuppetRingMesh() { }

    /** Below two pins there is nothing to solve: MLS needs two points to have a direction. */
    public static final int MIN_PINS = 2;

    /** How hard the outline is simplified, in unit space (the first coarsening step's base). */
    public static final float SIMPLIFY_EPS = 0.004f;

    /**
     * Interior seeding density, mapped from the rig's Mesh detail slider: points ALONG ONE AXIS,
     * not a total (see {@code PuppetTriangulator}); the history is in PuppetMeshBuilder.
     */
    static final int INTERIOR_MIN = 3;
    static final int INTERIOR_MAX = 10;

    /** Points per side of a video frame's outline. */
    public static final int FRAME_SIDE_STEPS = 8;

    /** Re-outlines at a coarser simplify tolerance, or returns null when it cannot. */
    public interface Coarser {
        float[][] at(float eps);
    }

    /**
     * The unit frame's outline in y-down unit space, clockwise from the top-left, with
     * {@link #FRAME_SIDE_STEPS} points along each side. A video frame is opaque edge to edge, so
     * this is what tracing it would find; the side points let the sides bend with the pins
     * instead of staying ruled lines between the corners.
     */
    public static float[] frameRing() {
        int n = FRAME_SIDE_STEPS;
        float[] ring = new float[n * 4 * 2];
        int k = 0;
        for (int side = 0; side < 4; side++) {
            for (int i = 0; i < n; i++) {
                float t = i / (float) n;
                float x, y;
                switch (side) {
                    case 0: x = t; y = 0f; break;          // top, left to right
                    case 1: x = 1f; y = t; break;          // right, top to bottom
                    case 2: x = 1f - t; y = 1f; break;     // bottom, right to left
                    default: x = 0f; y = 1f - t; break;    // left, bottom to top
                }
                ring[k++] = x;
                ring[k++] = y;
            }
        }
        return ring;
    }

    /** A video frame's puppet, or null below {@link #MIN_PINS} pins. */
    public static MeshWarpSpec buildFrame(PuppetRig rig, int vertBudget, int indexBudget) {
        if (rig == null || rig.pinCount() < MIN_PINS) return null;
        return build(new float[][]{frameRing()}, rig, vertBudget, indexBudget, null);
    }

    /** A video frame's puppet rebuilt after the pins changed, the pose and keys carried across. */
    public static MeshWarpSpec rebuildFrame(PuppetRig rig, MeshWarpSpec old, int removedPin,
                                            int vertBudget, int indexBudget) {
        MeshWarpSpec fresh = buildFrame(rig, vertBudget, indexBudget);
        if (fresh == null || rig == null) return fresh;
        if (old != null) carryPose(old, fresh, rig.pinCount(), removedPin);
        rig.meshSignature = signatureOf(rig);
        return fresh;
    }

    /**
     * Build a drawable spec from outlines, or null (too few pins, nothing to triangulate, or a
     * mesh that cannot be brought under the renderer's budget).
     *
     * @param coarser re-outlines at a coarser tolerance once the interior is at its minimum, or
     *                null when the outline cannot be thinned (a video frame's four sides)
     */
    public static MeshWarpSpec build(float[][] rings, PuppetRig rig, int vertBudget,
                                     int indexBudget, Coarser coarser) {
        if (rings == null || rings.length == 0 || rig == null) return null;
        if (rig.pinCount() < MIN_PINS) return null;
        int interior = INTERIOR_MIN
                + Math.round(clamp01(rig.meshDetail) * (INTERIOR_MAX - INTERIOR_MIN));

        // EVERY AUTHORED KNOB, not just the positions. Softness, each pin's stiff patch and
        // each pin's mute all shape the weight table rather than the triangles, so they belong
        // here at build time — a slider that only reaches the model is a dead knob, which is
        // precisely what the engine lane found five of.
        int n = rig.pinCount();
        float[] pins = new float[n * 2];
        float[] stiffArea = new float[n];
        float[] stiffStrength = new float[n];
        // 1 is automatic — the density-adaptive falloff, untouched. PuppetPin.weight stores -1
        // for "auto", which is the value the model has always used and nothing has ever read.
        float[] weightScale = new float[n];
        boolean[] muted = new boolean[n];
        for (int i = 0; i < n; i++) {
            PuppetPin p = rig.pin(i);
            pins[i * 2] = clamp01(p.restX);
            pins[i * 2 + 1] = clamp01(p.restY);
            // Only a Stiff pin has a stiff patch. Sending a Free pin's defaults would starch
            // the whole character, which is the opposite of what Free means.
            boolean stiff = p.type == PuppetPin.Type.STIFF;
            stiffArea[i] = stiff ? clamp01(p.stiffArea) : 0f;
            stiffStrength[i] = stiff ? clamp01(p.stiffStrength) : 0f;
            muted[i] = p.muted;
            weightScale[i] = p.weightIsAuto() ? 1f : Math.max(0f, p.weight);
        }

        // BUILD SOMETHING THE RENDERER WILL ACTUALLY DRAW. A mesh over budget is not an error
        // anywhere -- the topology accepts it, the item stores it, and MeshStampGl then drops it
        // at draw time. So the whole check belongs here, where there is still something to do
        // about it. Two dials, in the order that matters: the interior density first (it costs
        // the least), then the OUTLINES, which with several islands are most of the count.
        float eps = SIMPLIFY_EPS;
        try {
            for (int attempt = 0; attempt < 7; attempt++) {
                PuppetTopology topo = new PuppetTopology(
                        rings, interior, pins, rig.softness, stiffArea, stiffStrength, muted,
                        weightScale);
                if (topo.handleCount() != rig.pinCount() || topo.vertexCount() < 3) return null;
                if (topo.vertexCount() <= vertBudget && topo.indexCount() <= indexBudget) {
                    return withDepth(new MeshWarpSpec(topo), rig);
                }
                if (interior > 2) {
                    interior = Math.max(2, interior / 2);
                } else {
                    if (coarser == null) break;
                    eps *= 2f;
                    float[][] thinner = coarser.at(eps);
                    if (thinner == null || thinner.length == 0) break;
                    rings = thinner;
                }
            }
            return null;    // a picture this busy stays straight rather than silently broken
        } catch (Exception e) {
            // A picture that cannot be triangulated costs the RIG, never the overlay. The pins
            // stay, the drawer stays, and the user sees an un-bent picture rather than a crash.
            return null;
        }
    }

    /**
     * Copy each pin's DEPTH onto the spec, mapping the drawer's 0..1 onto the engine's -1..+1.
     * 0.5 is flat, which is what every rig made before depth existed carries.
     */
    static MeshWarpSpec withDepth(MeshWarpSpec spec, PuppetRig rig) {
        for (int i = 0; i < rig.pinCount(); i++) {
            spec.setHandleZ(i, (clamp01(rig.pin(i).depth) - 0.5f) * 2f);
        }
        return spec;
    }

    /**
     * Move the old pose onto the new topology — the STATIC handles and every KEYFRAME.
     *
     * <p>{@code MeshWarpSpec.retopologize} rewrites every pose in the track through one remapper,
     * which is what that method exists for.
     *
     * @param removedPin the index that was just deleted, or -1. After a deletion every pin above
     *                   it shifted down by one, so copying straight across would give each
     *                   surviving pin its NEIGHBOUR's offset.
     */
    public static void carryPose(MeshWarpSpec old, MeshWarpSpec fresh, int newPinCount,
                                 int removedPin) {
        int oldPins = old.topology() == null ? 0 : old.topology().handleCount();
        int[] newToOld = new int[Math.max(0, newPinCount)];
        for (int i = 0; i < newToOld.length; i++) {
            if (removedPin >= 0 && i >= removedPin) newToOld[i] = i + 1;   // everything shifted
            else newToOld[i] = i;
            if (newToOld[i] >= oldPins) newToOld[i] = -1;                  // a brand new pin
        }
        try {
            MeshPoseTrack.Remapper remap = PuppetPoseRemap.byPinIndex(newToOld, 2);
            // Static handles first, then the track, both through the SAME map so a bent rig and
            // an animated one survive a pin change identically.
            float[] before = old.handles();
            float[] after = fresh.handles();
            if (before != null && after != null) {
                float[] moved = remap.remap(before);
                if (moved != null && moved.length == after.length) {
                    System.arraycopy(moved, 0, after, 0, after.length);
                }
            }
            MeshPoseTrack track = old.track();
            if (track != null && !track.isEmpty()) {
                fresh.setTrack(track);
                fresh.retopologize(fresh.topology(), remap);
            }
        } catch (Exception ignored) {
            // A pose that cannot be carried costs the POSE, never the rig.
        }
    }

    /**
     * Everything about a rig that changes what the mesh looks like. Pin count alone is not
     * enough: softness, a stiff patch and a mute change the WEIGHT TABLE without changing a
     * single triangle. Depth is deliberately left out (it reorders triangles; see
     * {@code PuppetMeshBuilder.applyDepth}).
     */
    public static long signatureOf(PuppetRig rig) {
        if (rig == null) return 0L;
        long h = 1469598103934665603L;
        h = mix(h, rig.pinCount());
        h = mix(h, Math.round(rig.softness * 1000f));
        h = mix(h, Math.round(rig.meshDetail * 1000f));
        h = mix(h, Math.round(rig.edgeThreshold * 1000f));
        h = mix(h, Math.round(rig.edgeExpansion * 1000f));
        for (int i = 0; i < rig.pinCount(); i++) {
            PuppetPin p = rig.pin(i);
            h = mix(h, p.type.ordinal());
            h = mix(h, p.muted ? 1 : 0);
            // The override is part of what the mesh IS, so a change to one must invalidate the
            // cached topology — otherwise the slider moves and nothing bends any differently.
            h = mix(h, Math.round((p.weightIsAuto() ? 1f : p.weight) * 1000f));
            h = mix(h, Math.round(p.restX * 4096f));
            h = mix(h, Math.round(p.restY * 4096f));
            if (p.type == PuppetPin.Type.STIFF) {
                h = mix(h, Math.round(p.stiffArea * 1000f));
                h = mix(h, Math.round(p.stiffStrength * 1000f));
            }
        }
        return h;
    }

    private static long mix(long h, int v) { return (h ^ v) * 1099511628211L; }

    static float clamp01(float v) { return v < 0f ? 0f : (v > 1f ? 1f : v); }
}
