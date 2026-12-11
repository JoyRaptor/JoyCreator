package cc.joycreator.avatar.solve;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.function.Supplier;

/**
 * AVA-z: the working space one {@link CharacterSolver} reuses from frame to frame instead of making it new every frame (the room
 * solves 60 times a second; ~67 KB of garbage a frame was ~4 MB/s of collector pauses while walking).
 *
 * <p>Only for what is used up inside one {@code eval}: nothing in here is ever handed out in a {@link SolveOut}, an {@link Item}
 * or the signals (a caller may keep those across frames: the GL thread's layer list, a take, the room's last matrices). One per
 * solver, so as safe as the solver itself: a solver's springs and fades are already one caller at a time (SolverStage locks
 * around eval and warpAt; SceneStage and SolverPoser use theirs from one thread).</p>
 */
final class Scratch {
    /** the drawing's own matrix of one part this frame ({@code local}), multiplied out at once */
    final double[] local = new double[6];
    /** the two chain segments a vertex of a bendy part follows ({@code seg}): x, y of each */
    final double[] seg = new double[4];
    /** that part's pivot, read for it */
    final double[] pivot = new double[2];
    /** a bendy part's own frame: its pivot and tip there, the matrix in and out, the chain's joints and turns ({@code bendy}) */
    final double[] bPivot = new double[2], bR = new double[2], bTp = new double[2], bMi = new double[6], bInv = new double[6];
    double[][] bPl = new double[0][];
    double[] bAng = new double[0];

    /** The chain's joints, {@code n} of them (each double[2]), grown when a longer chain needs more. */
    double[][] chainPl(int n) {
        if (bPl.length < n) { bPl = new double[n][]; for (int i = 0; i < n; i++) bPl[i] = new double[2]; }
        return bPl;
    }

    double[] chainAng(int n) {
        if (bAng.length < n) bAng = new double[n];
        return bAng;
    }

    /** the root's own matrices this frame: the placing, the flip, its inverse, and stage-to-character ({@code invRoot}) */
    final double[] rootTS = new double[6], rootFlip = new double[6], rootInv = new double[6], invRoot = new double[6];
    /** walkSet's reach: the hand's place taken back into the set's own space */
    final double[] reachInv = new double[6], reachAt = new double[2];

    /** warpMLS's weights, grown as needed */
    private double[] mlsW = new double[0];

    double[] mlsW(int n) {
        if (mlsW.length < n) mlsW = new double[n];
        return mlsW;
    }

    /** pinTargets' shape strengths, grown as needed */
    private double[] shapeW = new double[0];

    double[] shapeW(int n) {
        if (shapeW.length < n) shapeW = new double[n];
        return shapeW;
    }

    /** ride: the carry to the tip and the turn about the pivot, multiplied together before the part's own matrix */
    final double[] rideMove = new double[6], rideTurn = new double[6], rideBoth = new double[6], ridePw = new double[2];
    /** stepStiff: the part's pivot and tip, and where the parent carries them */
    final double[] stiffP = new double[2], stiffR = new double[2], stiffTp = new double[2];
    /** how many pieces the last frame drew (the next frame's list is made that big) */
    int lastItems;

    /** The frame's own lists and lookups: riders waiting for their limb, stances in play, worldOf's matrices, "over" orders. */
    final List<Object> late = new ArrayList<>();
    final List<Object[]> pz = new ArrayList<>();
    final FrameMap<double[]> wm = new FrameMap<>();
    final FrameMap<Item.Z> zf = new FrameMap<>();

    /** orderUnder's and orderStances' working lists (the frame's item list is filled again from them) */
    final List<Item> moved = new ArrayList<>(), keep = new ArrayList<>(), zm = new ArrayList<>();

    /** resolveMasks' working lists (a mask that is made gets copies of its own: the items keep it) */
    final List<List<Item>> cuts = new ArrayList<>(), more = new ArrayList<>();
    final StringBuilder maskKey = new StringBuilder();

    /** the elbow and wrist of the limb being drawn ({@code Limbs.solveLimb}) */
    final Limbs.Bend bend = new Limbs.Bend();

    /** Objects one frame uses and drops: handed out in order, all taken back when the next frame starts (none outlives its frame). */
    static final class Pool<T> {
        private final List<T> all = new ArrayList<>();
        private final Supplier<T> make;
        private int used;

        Pool(Supplier<T> make) { this.make = make; }

        T get() {
            if (used == all.size()) all.add(make.get());
            return all.get(used++);
        }

        void free() { used = 0; }
    }

    private final Pool<Frame.Ctx> ctx = new Pool<>(Frame.Ctx::new);
    /** walkSet's closures (walkSet sets every field before use) */
    final Pool<Frame.SetCtx> sets = new Pool<>(Frame.SetCtx::new);
    private final Pool<SolveOut.Tip> tipPool = new Pool<>(SolveOut.Tip::new);
    /** pinTargets' pin warps (the frame's contexts and its drawings read them; nothing keeps them) */
    private final Pool<Frame.Wp> wps = new Pool<>(Frame.Wp::new);

    /** A pin warp as new, its point lists empty. */
    Frame.Wp wp() {
        Frame.Wp w = wps.get();
        if (w.P == null) { w.P = new ArrayList<>(); w.Q = new ArrayList<>(); }
        w.P.clear(); w.Q.clear(); w.K = null; w.par = null; w.flp = false; w.moved = false;
        return w;
    }

    /** points read only inside this frame: a turn's place ({@code one}), a reach's target, pin targets, tips no caller keeps */
    final Pool<double[]> pairs = new Pool<>(() -> new double[2]);
    /** worldOf's matrices (kept in its per-frame lookup; a part's own matrix multiplies them out new) */
    final Pool<double[]> mats = new Pool<>(() -> new double[6]);

    /** A context as new. */
    Frame.Ctx ctx() {
        Frame.Ctx k = ctx.get();
        k.set(Frame.Ctx.BLANK);
        return k;
    }

    /** A tip as new; a rest point goes into its own {@code restBuf}. */
    SolveOut.Tip tip() {
        SolveOut.Tip t = tipPool.get();
        t.p = null; t.restP = null; t.ang = 0; t.rest = 0; t.under = null; t.zo = null;
        return t;
    }

    /** {@code Frame.zrec}'s records of this frame (an IdentityHashMap cleared keeps its table; a new one makes it again). */
    final IdentityHashMap<JSONObject, Item.Z> zRec = new IdentityHashMap<>();

    /** The frame's own lookups by part id: where each limb or swinging part ends, each part's first and last drawn piece, each
        mask's pieces. Filled again every frame. */
    final FrameMap<SolveOut.Tip> tips = new FrameMap<>();
    final FrameMap<Item> first = new FrameMap<>(), last = new FrameMap<>();
    final FrameMap<List<Item>> masks = new FrameMap<>();

    /** A new frame: every context of the last one is free again, the lookups empty. */
    void frameStart() {
        ctx.free(); sets.free(); tipPool.free(); pairs.free(); mats.free(); wps.free();
        zRec.clear();
        tips.clear(); first.clear(); last.clear(); masks.clear();
        late.clear(); pz.clear(); wm.clear(); zf.clear();
    }

    /**
     * A map by part id for one frame that keeps its entries from frame to frame, so filling it again makes nothing once the
     * character has been drawn once (a HashMap cleared and filled makes a new entry for every put). An entry counts only if it
     * was written this frame. (What it holds from an older frame is only ever overwritten, never read.)
     */
    static final class FrameMap<V> {
        private static final class Slot<V> { V v; int gen; }

        private final HashMap<String, Slot<V>> m = new HashMap<>();
        private int gen;

        void clear() {
            gen++;
            if (m.size() > 4000) m.clear();                    // (ids of parts long gone, after much editing)
        }

        V get(String k) { Slot<V> s = m.get(k); return s != null && s.gen == gen ? s.v : null; }

        void put(String k, V v) {
            Slot<V> s = m.get(k);
            if (s == null) m.put(k, s = new Slot<>());
            s.v = v;
            s.gen = gen;
        }
    }

    /** bendy's key for a chain's shape shared across a turn's drawings ({@code vs:role:name}), made once a part. */
    private final IdentityHashMap<JSONObject, String[]> nameKeys = new IdentityHashMap<>();

    String nameKey(JSONObject n, String vs, String role, String name) {
        String[] k = nameKeys.get(n);
        if (k != null && k[0].equals(vs) && k[1].equals(role) && k[2].equals(name)) return k[3];
        if (nameKeys.size() > 900) nameKeys.clear();
        String key = vs + ":" + role + ":" + name;
        nameKeys.put(n, new String[] {vs, role, name, key});
        return key;
    }

    /** geoFor's key for each pinned drawing, joined again only when its picture, its place or a pin (rounded) has changed. */
    private final IdentityHashMap<JSONObject, GeoKey> geoKeys = new IdentityHashMap<>();

    private static final class GeoKey { int ver; double x, y; String[] ids; long[] rx, ry; String key; }

    /** The key geoFor joins: {@code ver|x,y|} then {@code id:rx,ry;} for each pin. */
    String geoKey(JSONObject n, JSONArray pins, int ver, double x, double y) {
        GeoKey k = geoKeys.get(n);
        int np = pins.length();
        same:
        if (k != null && k.ver == ver && Double.doubleToLongBits(k.x) == Double.doubleToLongBits(x) && Double.doubleToLongBits(k.y) == Double.doubleToLongBits(y) && k.ids.length == np) {
            for (int i = 0; i < np; i++) {
                JSONObject p = pins.optJSONObject(i);
                if (!k.ids[i].equals(p.optString("id", "")) || k.rx[i] != Math.round(J.x(p)) || k.ry[i] != Math.round(J.y(p))) break same;
            }
            return k.key;
        }
        StringBuilder b = new StringBuilder().append(ver).append('|').append(x).append(',').append(y).append('|');
        GeoKey nk = new GeoKey();
        nk.ver = ver; nk.x = x; nk.y = y; nk.ids = new String[np]; nk.rx = new long[np]; nk.ry = new long[np];
        for (int i = 0; i < np; i++) {
            JSONObject p = pins.optJSONObject(i);
            nk.ids[i] = p.optString("id", ""); nk.rx[i] = Math.round(J.x(p)); nk.ry[i] = Math.round(J.y(p));
            b.append(nk.ids[i]).append(':').append(nk.rx[i]).append(',').append(nk.ry[i]).append(';');
        }
        nk.key = b.toString();
        if (geoKeys.size() > 900) geoKeys.clear();
        geoKeys.put(n, nk);
        return nk.key;
    }

    /** gridOf's cache key for each drawing and density, made once instead of joined from five parts every frame. */
    private final IdentityHashMap<JSONObject, GridKey[]> gridKeys = new IdentityHashMap<>();

    static final class GridKey { String id, detail, key; int ver; double x, y; }

    /** The key gridOf would build for these parts: the one made last time when nothing in it has changed. */
    String gridKey(JSONObject n, String id, int ver, double x, double y, int dense, String detail) {
        GridKey[] ks = gridKeys.get(n);
        if (ks == null) {
            if (gridKeys.size() > 900) gridKeys.clear();      // (drawings that went away: as gridOf's own cache)
            gridKeys.put(n, ks = new GridKey[3]);
        }
        GridKey k = dense >= 0 && dense < 3 ? ks[dense] : null;
        if (k != null && k.ver == ver && Double.doubleToLongBits(k.x) == Double.doubleToLongBits(x) && Double.doubleToLongBits(k.y) == Double.doubleToLongBits(y)
            && k.id.equals(id) && k.detail.equals(detail)) return k.key;
        String key = id + "|" + ver + "|" + x + "," + y + "|" + dense + "|" + detail;
        if (dense >= 0 && dense < 3) {
            k = new GridKey();
            k.id = id; k.detail = detail; k.ver = ver; k.x = x; k.y = y; k.key = key;
            ks[dense] = k;
        }
        return key;
    }
}
