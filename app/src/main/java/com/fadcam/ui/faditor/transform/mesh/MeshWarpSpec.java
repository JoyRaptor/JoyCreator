package com.fadcam.ui.faditor.transform.mesh;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

/**
 * THE MODEL for one object's deformation: which topology, the authored pose, an optional pose
 * track, and the JSON that persists all three.
 *
 * <p>Self-serialising, like {@code CompositingSpec} — the in-tree precedent for a model class that
 * owns its own wire format and reads it tolerantly. {@code ProjectStorage} calls {@link #toJson} /
 * {@link #fromJson} and never needs to know a field name.</p>
 *
 * <h3>Absent means zero cost, and that is a guarantee, not a hope</h3>
 * <ul>
 *   <li><b>Read:</b> no {@code mesh} field means a null spec means no code path entered. Every
 *       project written before this feature existed takes that branch.</li>
 *   <li><b>Write:</b> {@link #toJson} returns null when the pose is identity and there is no track,
 *       so an object whose Shape tool was opened and closed without a drag writes a
 *       <b>byte-identical</b> file. Same omit-empty discipline {@code KeyframeCodec.toJson} uses.</li>
 *   <li><b>Render:</b> {@link #hasWarp} is the gate, and it is checked BEFORE any GL object is
 *       created — no framebuffer, no program, no extra pass.</li>
 * </ul>
 *
 * <h3>Wire format</h3>
 * <pre>
 * "mesh": {
 *   "k":  "lattice",
 *   "tp": [2],
 *   "h":  [0,0, 0,-0.06, 0,0,  0,0, 0,0, 0,0,  0,0, 0,0.06, 0,0],
 *   "keys": [ { "t": 0,    "e": "EASE_OUT", "h": [ ...18 floats... ] },
 *             { "t": 1200, "e": "LINEAR",   "h": [ ...18 floats... ] } ]
 * }
 * </pre>
 * <p><b>{@code k} plus {@code tp} is the whole reason this format survives puppeteering.</b> The
 * topology writes itself as a name and a float array, so a traced contour with three hundred points
 * lands in the same field a lattice level does, and this file needs no edit. {@code h} is
 * "the authored handle values", whatever those are for that kind — nudges for the grid, pin
 * positions for a puppet.</p>
 * <p>For the grid, {@code h} is <b>nudges</b>: see {@link LatticeDeformer} for why a nudge and not
 * an absolute point. SPEC_20260902 §3.5 sketched the field as {@code "pts"} with absolute
 * positions and a bare {@code "lvl"}; {@link #fromJson} accepts both spellings and converts, so a
 * file written against either reading of that spec loads. Only the format above is ever written.</p>
 *
 * <h3>Tolerance rules — what keeps the owner's existing projects working</h3>
 * <ol>
 *   <li>Unknown {@code k} → the whole spec is DROPPED and the object kept. A newer build's
 *       topology must not stop a project opening.</li>
 *   <li>{@code h} of the wrong arity → the spec is dropped, the object kept. Never thrown.</li>
 *   <li>A pose whose array disagrees with the topology → that pose is dropped, the rest kept. Same
 *       "one bad track does not cost the others" reasoning as {@code KeyframeCodec.fromJson}.</li>
 *   <li>Unknown easing → left as the stored string; {@code Easing.fromName} already falls back when
 *       the app installs its {@link MeshPoseTrack.Curve}. Not re-implemented here.</li>
 *   <li>Anything that throws → null spec, object intact.</li>
 * </ol>
 *
 * <p><b>Size.</b> Fifty floats is about 450 bytes of JSON per pose; a ten-pose animated 5x5 bend is
 * roughly 4.5 KB per object, twenty such objects 90 KB. Project files are already well past that,
 * so this stays plain diffable JSON rather than a binary blob nobody could repair by hand.</p>
 *
 * <p>gson only. No Android imports.</p>
 */
public final class MeshWarpSpec {

    public static final String KEY_KIND = "k";
    public static final String KEY_TOPO_PARAMS = "tp";
    public static final String KEY_HANDLES = "h";
    public static final String KEY_POSES = "keys";
    public static final String KEY_TIME = "t";
    public static final String KEY_EASING = "e";
    /** A key whose easing was picked by hand: the automatic guess it replaced (P053). Written only for such keys, so older files stay byte-identical. */
    public static final String KEY_EASING_AUTO = "ea";

    /** A pose a simulation wrote ({@link MeshPoseTrack.Pose#derived}), and the person's values under one it wrote over. Sparse. */
    public static final String KEY_DERIVED = "d";
    public static final String KEY_UNDER = "u";

    /** Accepted on read only — SPEC_20260902's spellings. */
    public static final String LEGACY_KEY_LEVEL = "lvl";
    public static final String LEGACY_KEY_OFFSETS = "off";
    /** Accepted on read only, in ABSOLUTE unit-square positions rather than nudges. */
    public static final String LEGACY_KEY_POINTS = "pts";

    /** Per-group depth, and its keyframes. Absent means every piece sits at zero. */
    public static final String KEY_GROUP_Z = "gz";
    public static final String KEY_GROUP_Z_KEYS = "gzk";
    /** Per-handle depth, and its keyframes. Absent means a flat picture. */
    public static final String KEY_HANDLE_Z = "hz";
    public static final String KEY_HANDLE_Z_KEYS = "hzk";
    /** NAME-2: the names of its points, {"4": "nose"}; absent while none has one. */
    public static final String KEY_HANDLE_NAMES = "hn";

    private MeshTopology topology;
    private float[] handles;
    private MeshPoseTrack track;
    /** One depth per draw group. Higher is nearer the viewer. */
    private float[] groupZ;
    /** Keyframed depth, arity == groupCount, one component per group. Null when nothing animates. */
    private MeshPoseTrack groupZTrack;
    /** One depth per HANDLE. Blended across the mesh to make a field — see {@link #handleZ()}. */
    private float[] handleZ;
    /** Keyframed per-handle depth, arity == handleCount. */
    private MeshPoseTrack handleZTrack;
    /** NAME-2: what the person calls a point of this bend ("nose"), by its number; null while none has a name. */
    private java.util.TreeMap<Integer, String> handleNames;
    private MeshDeformer probe;      // lazily made, only to answer isIdentity

    public MeshWarpSpec(MeshTopology topology) {
        this.topology = topology;
        this.handles = new float[topology == null ? 0 : topology.handleArity()];
        identityProbe().identityPose(topology, handles);
    }

    /** The grid-warp constructor the transform tool uses. */
    public static MeshWarpSpec lattice(int level) {
        return new MeshWarpSpec(new LatticeTopology(level));
    }

    public MeshTopology topology() { return topology; }

    /** The authored pose. Live — the edit seam writes into it and clamps through the deformer. */
    public float[] handles() { return handles; }

    public int arity() { return topology == null ? 0 : topology.handleArity(); }

    public MeshPoseTrack track() { return track; }

    /** What a point of this bend is called, or null. */
    public String handleName(int handle) { return handleNames == null ? null : handleNames.get(handle); }

    /** Name a point; null or blank takes the name off. */
    public void setHandleName(int handle, String name) {
        String n = name == null ? "" : name.trim();
        if (handleNames == null) handleNames = new java.util.TreeMap<>();
        if (n.isEmpty()) handleNames.remove(handle);
        else handleNames.put(handle, n);
        if (handleNames.isEmpty()) handleNames = null;
    }

    // ── draw order ──────────────────────────────────────────────────────────────────────────

    /**
     * WHICH PIECE IS IN FRONT. One number per draw group; higher is nearer the viewer.
     *
     * <p>Per GROUP, never per handle. Two pins on one arm cannot put it both in front of and
     * behind the body, so a pin-level depth would be a control that cannot express the thing it
     * looks like it expresses. A piece of artwork is the smallest thing that can have a depth.
     *
     * <p>Defaults to all zeros, which leaves the traced order alone — largest piece first.
     */
    public float[] groupZ() {
        int n = groupCount();
        if (groupZ == null || groupZ.length != n) {
            float[] grown = new float[n];
            if (groupZ != null) System.arraycopy(groupZ, 0, grown, 0, Math.min(n, groupZ.length));
            groupZ = grown;
        }
        return groupZ;
    }

    public int groupCount() { return topology == null ? 1 : Math.max(1, topology.groupCount()); }

    /**
     * DEPTH PER HANDLE, blended into a field across the picture.
     *
     * <p>The finer half of the ordering, and the one a 3/4 stance needs: a shoulder behind the body
     * and a hand in front of it, with the change happening somewhere along the arm rather than at
     * the edge of the whole limb. {@link #groupZ()} moves a whole piece; this shapes the depth
     * INSIDE one.
     *
     * <p>They add. A piece can be sent behind wholesale and still have a hand reaching forward out
     * of it, which is exactly what the pose asks for.
     */
    public float[] handleZ() {
        int n = topology == null ? 0 : topology.handleCount();
        if (handleZ == null || handleZ.length != n) {
            float[] grown = new float[n];
            if (handleZ != null) System.arraycopy(handleZ, 0, grown, 0, Math.min(n, handleZ.length));
            handleZ = grown;
        }
        return handleZ;
    }

    public void setHandleZ(int handle, float z) {
        float[] h = handleZ();
        if (handle >= 0 && handle < h.length && !Float.isNaN(z)) h[handle] = z;
    }

    /** The keyframed per-handle depth, made on first ask. One float per handle. */
    public MeshPoseTrack handleZTrack() {
        int n = topology == null ? 0 : topology.handleCount();
        if (handleZTrack == null || handleZTrack.arity() != n) handleZTrack = new MeshPoseTrack(n);
        return handleZTrack;
    }

    public MeshPoseTrack handleZTrackOrNull() { return handleZTrack; }

    public void setHandleZTrack(MeshPoseTrack t) { this.handleZTrack = t; }

    /** The per-handle depth at an instant, animated where it is keyed. */
    public boolean handleZAt(long timeMs, float[] out) {
        float[] h = handleZ();
        if (out == null || out.length < h.length) return false;
        if (handleZTrack != null && !handleZTrack.isEmpty()
                && handleZTrack.arity() == h.length && handleZTrack.valueAt(timeMs, out)) {
            return true;
        }
        System.arraycopy(h, 0, out, 0, h.length);
        return true;
    }

    /** The per-group depth at an instant, animated where it is keyed. */
    public boolean groupZAt(long timeMs, float[] out) {
        float[] g = groupZ();
        if (out == null || out.length < g.length) return false;
        if (groupZTrack != null && !groupZTrack.isEmpty()
                && groupZTrack.arity() == g.length && groupZTrack.valueAt(timeMs, out)) {
            return true;
        }
        System.arraycopy(g, 0, out, 0, g.length);
        return true;
    }

    public void setGroupZ(int group, float z) {
        float[] g = groupZ();
        if (group >= 0 && group < g.length && !Float.isNaN(z)) g[group] = z;
    }

    /** The keyframed depth track, made on first ask. Arity is one float per group. */
    public MeshPoseTrack groupZTrack() {
        if (groupZTrack == null || groupZTrack.arity() != groupCount()) {
            groupZTrack = new MeshPoseTrack(groupCount());
        }
        return groupZTrack;
    }

    public MeshPoseTrack groupZTrackOrNull() { return groupZTrack; }

    public void setGroupZTrack(MeshPoseTrack t) { this.groupZTrack = t; }

    /** True when the pieces do not all sit at the same depth, statically or over time. */
    /**
     * True when the depths would actually REORDER something.
     *
     * <p>Not "is a depth set" — a depth that is the same everywhere sorts the picture into the
     * order it was already in, and claiming that as a warp would drag every flat character onto
     * the mesh path for nothing. What matters is whether two depths DIFFER:
     * <ul>
     *   <li>per-handle depths that differ reorder within a piece, which is what a 3/4 stance
     *       needs and what one piece folding over itself needs too — so this does not require
     *       more than one island;</li>
     *   <li>per-group depths only matter when there is more than one group to put in an order.</li>
     * </ul>
     */
    public boolean hasGroupDepth() {
        if (groupZTrack != null && !groupZTrack.isEmpty()) return true;
        if (handleZTrack != null && !handleZTrack.isEmpty()) return true;
        if (handleZ != null && handleZ.length > 1) {
            for (int i = 1; i < handleZ.length; i++) if (handleZ[i] != handleZ[0]) return true;
        }
        if (groupCount() > 1 && groupZ != null && groupZ.length > 1) {
            for (int i = 1; i < groupZ.length; i++) if (groupZ[i] != groupZ[0]) return true;
        }
        return false;
    }

    /**
     * The order to composite the groups in at {@code timeMs}: BACK TO FRONT.
     *
     * <p>A stable sort on depth, so groups at the same depth keep the order they were traced in
     * and nothing flickers between two pieces that were never told which is in front. Stability is
     * the whole reason this is an insertion sort rather than a library call.
     *
     * @param out at least {@code groupCount()} long
     * @return false when {@code out} is too short; it is then untouched
     */
    public boolean groupOrderAt(long timeMs, int[] out) {
        int n = groupCount();
        if (out == null || out.length < n) return false;
        float[] z = groupZ();
        float[] at = z;
        if (groupZTrack != null && !groupZTrack.isEmpty() && groupZTrack.arity() == n) {
            float[] animated = new float[n];
            if (groupZTrack.valueAt(timeMs, animated)) at = animated;
        }
        sortGroups(at, n, out);
        return true;
    }

    static void sortGroups(float[] at, int n, int[] out) {
        for (int i = 0; i < n; i++) out[i] = i;
        for (int i = 1; i < n; i++) {
            int v = out[i];
            float key = at[v];
            int j = i - 1;
            while (j >= 0 && at[out[j]] > key) {     // strict: equal depths keep traced order
                out[j + 1] = out[j];
                j--;
            }
            out[j + 1] = v;
        }
    }

    /** Create the track on first keyframe. One diamond, whatever the topology. */
    public MeshPoseTrack ensureTrack() {
        if (track == null) track = new MeshPoseTrack(arity());
        return track;
    }

    public void setTrack(MeshPoseTrack t) { this.track = t; }

    /** Every key of the bend (its shape, and what lies in front of what) {@code byMs} later. */
    public void shiftKeys(long byMs) {
        if (byMs == 0) return;
        for (MeshPoseTrack t : new MeshPoseTrack[]{track, groupZTrack, handleZTrack}) if (t != null) t.shiftAll(byMs);
    }

    /**
     * THE GATE. False means "there is nothing here" — do not create a framebuffer, do not compile a
     * program, do not emit an effect, write nothing to the project file.
     */
    public boolean hasWarp() {
        if (topology == null) return false;
        if (track != null && !track.isEmpty()) return true;
        // ORDERED PIECES ARE A WARP even with no bend in them. A character whose arm has been put
        // behind its body is not the flat texture any more, and the reordering happens nowhere
        // else. Only ever true for a mesh with more than one piece, so "no deformation costs
        // exactly zero" still holds for every lattice and every ordinary picture.
        if (hasGroupDepth()) return true;
        return !identityProbe().isIdentity(handles);
    }

    /**
     * The pose at a timestamp, written into {@code out}. Falls back to the static pose when there
     * is no track. Allocation-free.
     */
    public boolean handlesAt(long timeMs, float[] out) {
        int n = arity();
        if (out == null || out.length < n) return false;
        if (track != null && track.valueAt(timeMs, out)) return true;
        System.arraycopy(handles, 0, out, 0, n);
        return true;
    }

    void handlesAtMicros(long timeUs, float[] out) {
        if (track != null && track.valueAtMicros(timeUs, out)) return;
        System.arraycopy(handles, 0, out, 0, arity());
    }

    void depthsAtMicros(long timeUs, float[] handlesOut, float[] groupsOut) {
        readDepthAtMicros(handleZTrack, handleZ(), timeUs, handlesOut);
        readDepthAtMicros(groupZTrack, groupZ(), timeUs, groupsOut);
    }

    private static void readDepthAtMicros(MeshPoseTrack track, float[] base,
                                          long timeUs, float[] out) {
        if (track != null && track.arity() == base.length && track.valueAtMicros(timeUs, out)) return;
        System.arraycopy(base, 0, out, 0, base.length);
    }

    /**
     * Move to a different topology, rewriting the static pose and EVERY keyframed pose together.
     *
     * <p>All-at-once is the invariant that makes a mixed-arity track unrepresentable. The rewriting
     * rule is the topology lane's — {@link LatticeDeformer#setLevel} supplies the grid's.</p>
     *
     * @return false when the remapper produced a pose of the wrong length; the spec is then left
     *         completely unchanged
     */
    public boolean retopologize(MeshTopology to, MeshPoseTrack.Remapper remapper) {
        if (to == null || remapper == null) return false;
        int newArity = to.handleArity();
        float[] newHandles = remapper.remap(handles);
        if (newHandles == null || newHandles.length != newArity) return false;
        if (track != null && !track.remap(newArity, remapper)) return false;
        int oldGroups = groupCount();
        int oldHandles = topology == null ? 0 : topology.handleCount();
        topology = to;
        handles = newHandles;
        probe = null;
        int handleN = to.handleCount();
        if (handleN != oldHandles) handleNames = null;      // they named points that are no longer there
        if (handleZ != null && handleZ.length != handleN) {
            // A depth per pin follows the pin, so it is remapped by the same rule as the pose:
            // kept where the pins line up, dropped where they do not.
            float[] fit = new float[handleN];
            System.arraycopy(handleZ, 0, fit, 0, Math.min(handleN, handleZ.length));
            handleZ = fit;
        }
        if (handleZTrack != null && handleZTrack.arity() != handleN) {
            final int keep = Math.min(handleN, oldHandles);
            final int nh = handleN;
            boolean ok = handleZTrack.remap(nh, new MeshPoseTrack.Remapper() {
                @Override public float[] remap(float[] pose) {
                    float[] o = new float[nh];
                    if (pose != null) System.arraycopy(pose, 0, o, 0, Math.min(keep, pose.length));
                    return o;
                }
            });
            if (!ok) handleZTrack = null;
        }
        int newGroups = groupCount();
        if (newGroups != oldGroups) {
            // The pieces changed, so a depth indexed by the old ones means nothing. Kept where the
            // groups still line up, dropped where they do not — the same rule as a pin's pose,
            // because the alternative is a limb silently jumping in front of the body on rebuild.
            float[] grown = new float[newGroups];
            if (groupZ != null) {
                System.arraycopy(groupZ, 0, grown, 0, Math.min(newGroups, groupZ.length));
            }
            groupZ = grown;
            if (groupZTrack != null) {
                final int keep = Math.min(newGroups, oldGroups);
                boolean ok = groupZTrack.remap(newGroups, new MeshPoseTrack.Remapper() {
                    @Override public float[] remap(float[] pose) {
                        float[] o = new float[newGroups];
                        if (pose != null) System.arraycopy(pose, 0, o, 0, Math.min(keep, pose.length));
                        return o;
                    }
                });
                if (!ok) groupZTrack = null;
            }
        }
        return true;
    }

    public MeshWarpSpec copy() {
        MeshWarpSpec s = new MeshWarpSpec(topology);
        s.handles = handles.clone();
        s.track = track == null ? null : track.copy();
        s.groupZ = groupZ == null ? null : groupZ.clone();
        s.groupZTrack = groupZTrack == null ? null : groupZTrack.copy();
        s.handleZ = handleZ == null ? null : handleZ.clone();
        s.handleZTrack = handleZTrack == null ? null : handleZTrack.copy();
        s.handleNames = handleNames == null ? null : new java.util.TreeMap<>(handleNames);
        return s;
    }

    private MeshDeformer identityProbe() {
        if (probe == null) probe = MeshTopologies.deformerFor(topology);
        return probe == null ? ZERO_PROBE : probe;
    }

    /** Last resort when a kind has no registered deformer: all-zero means identity. */
    private static final MeshDeformer ZERO_PROBE = new MeshDeformer() {
        @Override public boolean supports(MeshTopology t) { return true; }
        @Override public boolean isIdentity(float[] v) { return LatticeDeformer.isIdentityPose(v); }
        @Override public void identityPose(MeshTopology t, float[] out) {
            if (out != null) java.util.Arrays.fill(out, 0f);
        }
        @Override public float clampComponent(float v) { return v; }
        @Override public boolean solve(MeshTopology t, MeshBuffers b, float[] v) { return false; }
    };

    // ── Serialisation ───────────────────────────────────────────────────

    /** @return null when there is nothing to persist — see the byte-identical-save guarantee */
    public JsonObject toJson() {
        if (!hasWarp()) return null;
        JsonObject o = new JsonObject();
        o.addProperty(KEY_KIND, topology.kind());
        o.add(KEY_TOPO_PARAMS, floats(topology.params()));
        o.add(KEY_HANDLES, floats(handles));
        if (track != null && !track.isEmpty()) {
            JsonArray keys = new JsonArray();
            for (MeshPoseTrack.Pose p : track.poses()) {
                JsonObject k = new JsonObject();
                k.addProperty(KEY_TIME, p.timeMs);
                k.addProperty(KEY_EASING, p.easing);
                if (p.autoEasing != null) k.addProperty(KEY_EASING_AUTO, p.autoEasing);
                if (p.derived) k.addProperty(KEY_DERIVED, 1);
                if (p.under != null) k.add(KEY_UNDER, floats(p.under));
                k.add(KEY_HANDLES, floats(p.values));
                keys.add(k);
            }
            o.add(KEY_POSES, keys);
        }
        // SPARSE: written only when a piece has actually been moved in depth, so every existing
        // project's JSON is byte-identical to what it was.
        if (groupZ != null && hasGroupDepth()) {
            o.add(KEY_GROUP_Z, floats(groupZ));
        }
        if (groupZTrack != null && !groupZTrack.isEmpty()) {
            JsonArray keys = new JsonArray();
            for (MeshPoseTrack.Pose p : groupZTrack.poses()) {
                JsonObject k = new JsonObject();
                k.addProperty(KEY_TIME, p.timeMs);
                k.addProperty(KEY_EASING, p.easing);
                k.add(KEY_HANDLES, floats(p.values));
                keys.add(k);
            }
            o.add(KEY_GROUP_Z_KEYS, keys);
        }
        if (handleZ != null) {
            boolean any = false;
            for (float z : handleZ) if (z != 0f) any = true;
            if (any) o.add(KEY_HANDLE_Z, floats(handleZ));
        }
        if (handleZTrack != null && !handleZTrack.isEmpty()) {
            JsonArray keys = new JsonArray();
            for (MeshPoseTrack.Pose p : handleZTrack.poses()) {
                JsonObject k = new JsonObject();
                k.addProperty(KEY_TIME, p.timeMs);
                k.addProperty(KEY_EASING, p.easing);
                k.add(KEY_HANDLES, floats(p.values));
                keys.add(k);
            }
            o.add(KEY_HANDLE_Z_KEYS, keys);
        }
        if (handleNames != null) {
            JsonObject names = new JsonObject();
            for (java.util.Map.Entry<Integer, String> e : handleNames.entrySet()) {
                names.addProperty(String.valueOf(e.getKey()), e.getValue());
            }
            o.add(KEY_HANDLE_NAMES, names);
        }
        return o;
    }

    /** @return null for absent, malformed or unknown-kind data. Never throws. */
    public static MeshWarpSpec fromJson(JsonObject o) {
        if (o == null) return null;
        try {
            MeshTopology topo = readTopology(o);
            if (topo == null) return null;
            MeshWarpSpec s = new MeshWarpSpec(topo);
            float[] h = readPose(o, topo);
            if (h == null) return null;
            s.handles = h;
            if (o.has(KEY_POSES) && o.get(KEY_POSES).isJsonArray()) {
                JsonArray keys = o.getAsJsonArray(KEY_POSES);
                MeshPoseTrack t = new MeshPoseTrack(topo.handleArity());
                for (int i = 0; i < keys.size(); i++) {
                    try {
                        JsonObject k = keys.get(i).getAsJsonObject();
                        float[] pv = readPose(k, topo);
                        if (pv == null) continue;                       // rule 3: drop that pose only
                        String e = k.has(KEY_EASING) && !k.get(KEY_EASING).isJsonNull()
                                ? k.get(KEY_EASING).getAsString() : MeshPoseTrack.DEFAULT_EASING;
                        long at = k.get(KEY_TIME).getAsLong();
                        t.put(at, pv, e);
                        boolean derived = k.has(KEY_DERIVED);
                        float[] under = k.has(KEY_UNDER) ? readFloats(k.get(KEY_UNDER)) : null;
                        if (derived || under != null) {
                            for (MeshPoseTrack.Pose q : t.poses()) if (q.timeMs == at) {
                                q.derived = derived;
                                if (under != null && under.length == q.values.length) q.under = under;
                            }
                        }
                        if (k.has(KEY_EASING_AUTO) && !k.get(KEY_EASING_AUTO).isJsonNull()) {
                            String was = k.get(KEY_EASING_AUTO).getAsString();
                            if (was != null && !was.isEmpty() && t.overrideEasing(at, e)) {      // (the pose now remembers its automatic guess)
                                for (MeshPoseTrack.Pose q : t.poses()) if (q.timeMs == at) q.autoEasing = was;
                            }
                        }
                    } catch (RuntimeException ignored) {
                        // one bad pose does not cost the others
                    }
                }
                if (!t.isEmpty()) s.track = t;
            }
            int groups = s.groupCount();
            if (o.has(KEY_GROUP_Z)) {
                float[] z = readFloats(o.get(KEY_GROUP_Z));
                // A depth list from a different number of pieces is not this puppet's. Kept where
                // the pieces line up and dropped where they do not, rather than refusing the whole
                // warp over it: a wrong order is a visible annoyance, no warp at all is lost work.
                if (z != null) {
                    float[] fit = new float[groups];
                    System.arraycopy(z, 0, fit, 0, Math.min(groups, z.length));
                    s.groupZ = fit;
                }
            }
            if (o.has(KEY_GROUP_Z_KEYS) && o.get(KEY_GROUP_Z_KEYS).isJsonArray()) {
                JsonArray keys = o.getAsJsonArray(KEY_GROUP_Z_KEYS);
                MeshPoseTrack zt = new MeshPoseTrack(groups);
                for (int i = 0; i < keys.size(); i++) {
                    try {
                        JsonObject k = keys.get(i).getAsJsonObject();
                        float[] zv = readFloats(k.get(KEY_HANDLES));
                        if (zv == null || zv.length != groups) continue;
                        String e = k.has(KEY_EASING) && !k.get(KEY_EASING).isJsonNull()
                                ? k.get(KEY_EASING).getAsString() : MeshPoseTrack.DEFAULT_EASING;
                        zt.put(k.get(KEY_TIME).getAsLong(), zv, e);
                    } catch (RuntimeException ignored) {
                        // one bad depth key does not cost the others
                    }
                }
                if (!zt.isEmpty()) s.groupZTrack = zt;
            }
            int handles = topo.handleCount();
            if (o.has(KEY_HANDLE_Z)) {
                float[] hz = readFloats(o.get(KEY_HANDLE_Z));
                if (hz != null) {
                    float[] fit = new float[handles];
                    System.arraycopy(hz, 0, fit, 0, Math.min(handles, hz.length));
                    s.handleZ = fit;
                }
            }
            if (o.has(KEY_HANDLE_Z_KEYS) && o.get(KEY_HANDLE_Z_KEYS).isJsonArray()) {
                JsonArray keys = o.getAsJsonArray(KEY_HANDLE_Z_KEYS);
                MeshPoseTrack ht = new MeshPoseTrack(handles);
                for (int i = 0; i < keys.size(); i++) {
                    try {
                        JsonObject k = keys.get(i).getAsJsonObject();
                        float[] hv = readFloats(k.get(KEY_HANDLES));
                        if (hv == null || hv.length != handles) continue;
                        String e = k.has(KEY_EASING) && !k.get(KEY_EASING).isJsonNull()
                                ? k.get(KEY_EASING).getAsString() : MeshPoseTrack.DEFAULT_EASING;
                        ht.put(k.get(KEY_TIME).getAsLong(), hv, e);
                    } catch (RuntimeException ignored) {
                        // one bad depth key does not cost the others
                    }
                }
                if (!ht.isEmpty()) s.handleZTrack = ht;
            }
            if (o.has(KEY_HANDLE_NAMES) && o.get(KEY_HANDLE_NAMES).isJsonObject()) {
                for (java.util.Map.Entry<String, JsonElement> e : o.getAsJsonObject(KEY_HANDLE_NAMES).entrySet()) {
                    try {
                        int point = Integer.parseInt(e.getKey());
                        if (point >= 0 && point < handles) s.setHandleName(point, e.getValue().getAsString());
                    } catch (RuntimeException ignored) {
                        // one bad name does not cost the others
                    }
                }
            }
            return s;
        } catch (RuntimeException e) {
            return null;                                                // rule 5
        }
    }

    private static MeshTopology readTopology(JsonObject o) {
        if (o.has(KEY_KIND) && !o.get(KEY_KIND).isJsonNull()) {
            String kind = o.get(KEY_KIND).getAsString();
            float[] params = readFloats(o.get(KEY_TOPO_PARAMS));
            return MeshTopologies.create(kind, params);                 // null for unknown: rule 1
        }
        if (o.has(LEGACY_KEY_LEVEL) && !o.get(LEGACY_KEY_LEVEL).isJsonNull()) {
            return new LatticeTopology(o.get(LEGACY_KEY_LEVEL).getAsInt());
        }
        return null;
    }

    /**
     * Read one pose, accepting the legacy {@code off} (nudges) and {@code pts} (absolute) spellings.
     *
     * <p>{@code pts} is converted by subtracting the handle's rest position, which is the definition
     * of a nudge and is asked of the TOPOLOGY rather than computed from a row and column — so the
     * conversion is not a lattice special case either.</p>
     */
    private static float[] readPose(JsonObject o, MeshTopology topo) {
        int arity = topo.handleArity();
        JsonElement el = o.has(KEY_HANDLES) ? o.get(KEY_HANDLES)
                : (o.has(LEGACY_KEY_OFFSETS) ? o.get(LEGACY_KEY_OFFSETS) : null);
        boolean absolute = false;
        if (el == null || el.isJsonNull()) {
            el = o.has(LEGACY_KEY_POINTS) ? o.get(LEGACY_KEY_POINTS) : null;
            absolute = true;
        }
        if (el == null || !el.isJsonArray()) return null;
        float[] v = readFloats(el);
        if (v == null || v.length != arity) return null;                // rule 2
        if (absolute && topo.handleComponents() == 2) {
            for (int i = 0; i < topo.handleCount(); i++) {
                v[i * 2] -= topo.handleRestX(i);
                v[i * 2 + 1] -= topo.handleRestY(i);
            }
        }
        return v;
    }

    private static float[] readFloats(JsonElement el) {
        if (el == null || !el.isJsonArray()) return null;
        JsonArray a = el.getAsJsonArray();
        float[] out = new float[a.size()];
        for (int i = 0; i < out.length; i++) out[i] = a.get(i).getAsFloat();
        return out;
    }

    private static JsonArray floats(float[] a) {
        JsonArray j = new JsonArray();
        if (a != null) for (float v : a) j.add(v);
        return j;
    }
}
