package cc.joycreator.avatar.ui;

import android.content.Context;
import android.opengl.GLES20;
import android.opengl.GLSurfaceView;
import android.util.Log;

import cc.joycreator.avatar.draw.CharacterGl;
import cc.joycreator.avatar.file.CharacterDoc;
import cc.joycreator.avatar.solve.BitmapPics;
import cc.joycreator.avatar.solve.CharacterSolver;
import cc.joycreator.avatar.solve.Signals;
import cc.joycreator.avatar.solve.SolveOut;

import org.json.JSONException;
import org.json.JSONObject;

import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;

import javax.microedition.khronos.egl.EGL10;
import javax.microedition.khronos.egl.EGLConfig;
import javax.microedition.khronos.egl.EGLDisplay;
import javax.microedition.khronos.opengles.GL10;

/**
 * The real character on glass: the pilot's solver ({@link CharacterSolver}) and its drawing ({@link CharacterGl}) on a GL
 * surface behind the stage's own overlay. Each frame the room hands over the signals (the take's lane names), the view
 * (zoom and pan) and whether things move (Motion and Perform) or hold still (building); the GL thread solves and draws.
 * Asks for 4x multisampling when the phone offers it, so outlines are as smooth as the pilot's.
 */
public final class SolverStage extends GLSurfaceView implements GLSurfaceView.Renderer {
    private static final String TAG = "AvatarRoom";

    /** Tells the room the GPU drawing could not start, so it falls back to the stand-in drawing. */
    public interface Failure {
        void gpuFailed();
    }

    // handed over by the UI thread
    private volatile JSONObject pendingCharacter;
    private boolean pendingNewPictures;
    private final Object handOver = new Object();
    private volatile Signals signals = new Signals();
    private volatile java.util.List<String> lastOrder = new java.util.ArrayList<>();
    private volatile Map<String, double[]> lastAnchor = new HashMap<>(), lastTips = new HashMap<>();
    private volatile Map<String, String> force = new HashMap<>();
    private volatile Map<String, Boolean> show = new HashMap<>();
    private volatile String onionSet;
    private volatile Map<String, Double> poses = new HashMap<>();
    private volatile Map<String, Double> tones = new HashMap<>();
    private volatile Map<String, Map<String, Double>> shapes = new HashMap<>();
    private volatile Map<String, double[]> lastM = new HashMap<>();
    private final Object solverLock = new Object();
    private volatile boolean live;
    private volatile double clock, breath, dt = 1 / 60.0;
    private volatile float viewS = 1, viewX, viewY;
    private Failure failure;
    // the frame's texture behind the character (scene slice): a null picture rectangle means the plain surface as always
    private final cc.joycreator.avatar.draw.BackdropGl backdrop = new cc.joycreator.avatar.draw.BackdropGl();
    private volatile float[] backdropPic;
    // the lobby's hero clip (HERO-1): the stage's last seconds, drawn once more only when a clip frame is due
    private final com.fadcam.ui.lobby.hero.HeroStageRecorder hero;
    private volatile String heroName, heroKey;
    // the plain stage (audit item 6): the pilot's radial dark and quiet grid, under the character whenever no frame texture is
    private final cc.joycreator.avatar.draw.StageGroundGl ground = new cc.joycreator.avatar.draw.StageGroundGl();
    private final float density;
    /** The quiet rings on what a finger can take (the pilot's live rings): {x, y, radius dp} in stage coordinates, last frame. */
    private volatile java.util.List<float[]> lastRings = new java.util.ArrayList<>();
    private java.util.Map<String, Boolean> ringKinds = new HashMap<>();
    // item 43 (lane O): the rings are drawn here, over the character, not by a view (the sway redrew the window every frame)
    private final cc.joycreator.avatar.draw.RingsGl ringsGl = new cc.joycreator.avatar.draw.RingsGl();
    private final cc.joycreator.avatar.draw.MeshGl meshGl = new cc.joycreator.avatar.draw.MeshGl();
    private volatile boolean meshOn;                        // AVA-p: the pilot's bend-mesh button
    private volatile java.util.Set<String> meshOnly;        // the drawings of the part in hand (building), null = none
    private volatile boolean ringsOn;
    /** Rings drawn on the last frame (what the checks read). */
    public volatile int ringsDrawn;
    /** Spotlight (audit item 7): the drawings of the part in hand stay lit, the rest of the stage steps back; null = off. */
    private volatile java.util.Set<String> spot;   // GL thread: part id -> true = a limb (its wrist), false = pins

    // owned by the GL thread
    private BitmapPics pics;
    private CharacterSolver solver;
    private CharacterGl gl;
    private int width, height;
    private boolean broken;

    public SolverStage(Context c) {
        super(c);
        hero = new com.fadcam.ui.lobby.hero.HeroStageRecorder(c, 3.0);
        density = c.getResources().getDisplayMetrics().density;
        setEGLContextClientVersion(2);
        setEGLConfigChooser(new Chooser());
        setRenderer(this);
        setRenderMode(RENDERMODE_WHEN_DIRTY);
    }

    public void setFailure(Failure f) {
        failure = f;
    }

    /**
     * A character, or the same one after an edit. {@code samePictures}: only the tree changed, so the decoded pictures (and
     * the textures made from them) are kept. The solver gets a copy of what it reads, so an edit in the room never races it.
     */
    public void setCharacter(CharacterDoc d, boolean samePictures) {
        JSONObject own = snapshot(d.json);
        synchronized (handOver) {
            pendingNewPictures |= !samePictures;                // (another character, then an edit of it before it was drawn: still another's pictures)
            pendingCharacter = own;
        }
        heroName = d.name;
        requestRender();
    }

    /**
     * Which file the character on the stage is (its place in the Joy Creator folder), so the lobby's card for that file
     * finds the clip; null: by the character's own name (before its first save).
     */
    public void heroKey(String folderPath) {
        heroKey = folderPath;
    }

    /** Video Studio's canvas texture behind the picture (pic = its rectangle in pixels), or none: {@code pic == null}. */
    public void setBackdrop(android.graphics.Bitmap texture, float[] pic) {
        if (texture != null) backdrop.setTexture(texture);
        backdropPic = pic;
        requestRender();
    }

    /** Everything but the pictures is copied; the pictures are only read, once, to make the bitmaps. */
    private static JSONObject snapshot(JSONObject j) {
        JSONObject s = new JSONObject();
        try {
            for (Iterator<String> it = j.keys(); it.hasNext(); ) {
                String k = it.next();
                Object v = j.opt(k);
                if (k.equals("pictures") && v instanceof JSONObject) {       // (a list of its own: the room adds to its one while this one is read)
                    JSONObject own = new JSONObject(), all = (JSONObject) v;
                    for (Iterator<String> p = all.keys(); p.hasNext(); ) {
                        String id = p.next();
                        own.put(id, all.opt(id));
                    }
                    s.put(k, own);
                } else if (k.equals("fine") || k.equals("take")) s.put(k, v);
                else if (v instanceof JSONObject) s.put(k, new JSONObject(v.toString()));
                else if (v instanceof org.json.JSONArray) s.put(k, new org.json.JSONArray(v.toString()));
                else s.put(k, v);
            }
        } catch (JSONException e) {
            Log.w(TAG, "snapshot failed", e);
        }
        return s;
    }

    /** The ids of what was drawn on the last frame, back to front, no ghosts: the picture's own draw order. */
    public java.util.List<String> drawOrder() {
        return lastOrder;
    }

    /** Where each limb grows from and where each hand is, from the last frame solved (what the walker needs). */
    public Map<String, double[]> anchors() {
        return lastAnchor;
    }

    /** Spotlight on the drawings of {@code nodeId} (every drawing under it; a mirror lights what it mirrors), or off with null. */
    public void setSpot(JSONObject root, String nodeId) {
        setSpot(root, nodeId == null ? null : java.util.Collections.singletonList(nodeId));
    }

    /** Spotlight on the drawings of several parts at once (a face feature: both eyes, as the pilot's selIds), or off with null. */
    public void setSpot(JSONObject root, java.util.Collection<String> nodeIds) {
        java.util.Set<String> ids = null;
        if (root != null && nodeIds != null) for (String id : nodeIds) {
            JSONObject n = id == null ? null : findNode(root, id);
            if (n == null) continue;
            if (ids == null) ids = new java.util.HashSet<>();
            artUnder(root, n, ids, 0);
        }
        java.util.Set<String> was = spot;
        if (ids == null ? was == null : ids.equals(was)) return;
        spot = ids;
        requestRender();
    }

    private static JSONObject findNode(JSONObject n, String id) {
        if (n == null) return null;
        if (id.equals(n.optString("id"))) return n;
        org.json.JSONArray kids = n.optJSONArray("kids");
        if (kids != null) for (int i = 0; i < kids.length(); i++) {
            JSONObject f = findNode(kids.optJSONObject(i), id);
            if (f != null) return f;
        }
        return null;
    }

    private static void artUnder(JSONObject root, JSONObject n, java.util.Set<String> out, int depth) {
        if (n == null || depth > 40) return;
        if ("mirror".equals(n.optString("type"))) artUnder(root, findNode(root, n.optString("of")), out, depth + 1);
        if ("art".equals(n.optString("type"))) out.add(n.optString("id"));
        org.json.JSONArray kids = n.optJSONArray("kids");
        if (kids != null) for (int i = 0; i < kids.length(); i++) artUnder(root, kids.optJSONObject(i), out, depth + 1);
    }

    /** The rings on what a finger can take (the wrists of limbs, the pins of a pinned part): {x, y, radius dp}, stage coordinates. */
    public java.util.List<float[]> rings() {
        return lastRings;
    }

    /** Motion and Perform, nothing held: the quiet rings drawn on the stage over the character; off elsewhere. */
    /**
     * The pilot's bend mesh (AVA-p): on, the triangles each bending drawing is cut into show as thin violet lines. While building
     * only the drawings of {@code nodeIds} (the part in hand; none in hand = no mesh), while live (Motion, Perform) every one.
     */
    public void setMesh(boolean on, JSONObject root, java.util.Collection<String> nodeIds) {
        java.util.Set<String> ids = null;
        if (on && root != null && nodeIds != null) for (String id : nodeIds) {
            JSONObject n = id == null ? null : findNode(root, id);
            if (n == null) continue;
            if (ids == null) ids = new java.util.HashSet<>();
            artUnder(root, n, ids, 0);
        }
        java.util.Set<String> was = meshOnly;
        if (on == meshOn && (ids == null ? was == null : ids.equals(was))) return;
        meshOn = on;
        meshOnly = ids;
        requestRender();
    }

    public void setRings(boolean on) {
        if (on == ringsOn) return;
        ringsOn = on;
        requestRender();
    }

    /** Which parts get rings: a limb at its wrist (the pilot's {@code pins.c}), a part with live pins at each pin ({@code pins.mesh}). */
    static void ringParts(JSONObject n, java.util.Map<String, Boolean> out) {
        if (n == null) return;
        String id = n.optString("id", null);
        if (id != null && n.optJSONObject("limb") != null) out.put(id, true);
        else if (id != null) {
            JSONObject mesh = n.optJSONObject("mesh");
            if (mesh != null && !mesh.optBoolean("quiet") && mesh.optJSONArray("pins") != null && mesh.optJSONArray("pins").length() > 0) out.put(id, false);
        }
        org.json.JSONArray kids = n.optJSONArray("kids");
        if (kids != null) for (int i = 0; i < kids.length(); i++) ringParts(kids.optJSONObject(i), out);
    }

    /** The rings of one solved frame ({x, y, radius dp} in the solver's own coordinates), for the parts {@link #ringParts} found. */
    static java.util.List<float[]> ringsOf(SolveOut out, java.util.Map<String, Boolean> kinds) {
        java.util.List<float[]> rings = new java.util.ArrayList<>();
        for (Map.Entry<String, double[][]> e : out.pins.entrySet()) {
            Boolean limb = kinds.get(e.getKey());
            double[][] q = e.getValue();
            if (limb == null || q == null) continue;
            if (limb) { if (q.length >= 3 && q[2] != null) rings.add(new float[]{(float) q[2][0], (float) q[2][1], 13f}); }
            else for (double[] k : q) if (k != null) rings.add(new float[]{(float) k[0], (float) k[1], 9f});
        }
        return rings;
    }

    public Map<String, double[]> tips() {
        return lastTips;
    }

    // The head as it was last drawn, for a finger that takes it (LiveGrab). GL thread writes, the main thread reads.
    private java.util.Set<String> headIds = new java.util.HashSet<>();
    private final float[][] headBoxes = new float[2][4];
    private int headBoxAt;
    private volatile float[] lastHeadBox, lastBodyBox;
    private final float[][] bodyBoxes = new float[2][4];

    /** The whole character on the last frame: left, top, right, bottom (stage coordinates); null before the first. */
    public float[] bodyBox() {
        return lastBodyBox;
    }

    /** The head on the last frame: left, top, right, bottom (stage coordinates); null when the character has none. */
    public float[] headBox() {
        return lastHeadBox;
    }

    /** The ids of every drawing inside the part whose role is "head". */
    static void headParts(JSONObject n, boolean inside, java.util.Set<String> out) {
        if (n == null) return;
        boolean in = inside || "head".equals(n.optString("role"));
        if (in && "art".equals(n.optString("type"))) out.add(n.optString("id"));
        org.json.JSONArray kids = n.optJSONArray("kids");
        for (int i = 0; kids != null && i < kids.length(); i++) headParts(kids.optJSONObject(i), in, out);
    }

    private void keepHeadBox(SolveOut out) {
        headBoxAt ^= 1;                                           // two of each in turn: nothing made per frame
        float[] h = headBoxes[headBoxAt], all = bodyBoxes[headBoxAt];
        h[0] = h[1] = all[0] = all[1] = Float.MAX_VALUE;
        h[2] = h[3] = all[2] = all[3] = -Float.MAX_VALUE;
        for (cc.joycreator.avatar.solve.Item it : out.items) {
            if (it.ghost || it.v == null) continue;
            float[] b = headIds.contains(it.id) ? h : null;
            for (int i = 0; i + 1 < it.v.length; i += 2) {
                float x = it.v[i], y = it.v[i + 1];
                if (x < all[0]) all[0] = x;
                if (x > all[2]) all[2] = x;
                if (y < all[1]) all[1] = y;
                if (y > all[3]) all[3] = y;
                if (b == null) continue;
                if (x < b[0]) b[0] = x;
                if (x > b[2]) b[2] = x;
                if (y < b[1]) b[1] = y;
                if (y > b[3]) b[3] = y;
            }
        }
        lastHeadBox = h[2] < h[0] ? null : h;
        lastBodyBox = all[2] < all[0] ? null : all;
    }

    // W1-P055: live motion blur on the puppet (PuppetBlur decides; on unless the room Menu's tick is cleared)
    private volatile boolean blurOn;
    private SolveOut blurPrev;                  // GL thread: the last frame's pose, kept only while the setting is on and the character moves
    private long blurLastNs;
    // GL thread: what the faint poses are refilled into each frame (see blurUnder)
    private final java.util.HashMap<String, cc.joycreator.avatar.solve.Item> blurWas = new HashMap<>();
    private final SolveOut[] blurOut = new SolveOut[cc.joycreator.avatar.draw.PuppetBlur.MAX_GHOSTS];
    @SuppressWarnings("unchecked")
    private final java.util.ArrayList<cc.joycreator.avatar.solve.Item>[] blurPool = new java.util.ArrayList[cc.joycreator.avatar.draw.PuppetBlur.MAX_GHOSTS];
    @SuppressWarnings("unchecked")
    private final java.util.ArrayList<float[]>[] blurBufs = new java.util.ArrayList[cc.joycreator.avatar.draw.PuppetBlur.MAX_GHOSTS];
    {
        for (int g = 0; g < blurPool.length; g++) { blurPool[g] = new java.util.ArrayList<>(); blurBufs[g] = new java.util.ArrayList<>(); }
    }
    /** Extra poses laid on the last frame (what the checks read). */
    public volatile int blurGhosts;
    /** Optional timing for a phone check: CPU time the character's drawing took (nanoseconds) over how many frames. */
    public volatile boolean blurTiming;
    public volatile long blurDrawNs;
    public volatile int blurFrames;

    /** "Motion blur on the puppet" (the room Menu's tick): off lets go of everything it kept. */
    public void setMotionBlur(boolean on) {
        if (on == blurOn) return;
        blurOn = on;
        requestRender();
    }

    public boolean motionBlur() {
        return blurOn;
    }

    private void blurUnder(SolveOut out, CharacterGl.View view) {
        if (!blurOn) { blurPrev = null; blurGhosts = 0; blurWas.clear(); return; }
        long now = System.nanoTime();
        float gap = blurLastNs == 0 ? 1f : (now - blurLastNs) / 1e9f;
        blurLastNs = now;
        SolveOut before = blurPrev;
        blurPrev = live ? out : null;
        blurGhosts = 0;
        if (before == null || !live) return;
        java.util.Map<String, cc.joycreator.avatar.solve.Item> was = blurWas;
        was.clear();
        for (cc.joycreator.avatar.solve.Item it : before.items) if (!it.ghost && it.mask == null) was.put(it.id, it);
        float moved = 0f;
        for (cc.joycreator.avatar.solve.Item it : out.items) {
            cc.joycreator.avatar.solve.Item p = it.ghost || it.mask != null ? null : was.get(it.id);
            if (p != null) moved = Math.max(moved, cc.joycreator.avatar.draw.PuppetBlur.movedPx(p.v, it.v, view.s));
        }
        cc.joycreator.avatar.draw.PuppetBlur.Plan plan = cc.joycreator.avatar.draw.PuppetBlur.plan(true, moved, gap);
        // Cheap: the faint poses, their pieces and their vertex lists are kept between frames and refilled, never made anew
        // (a fast swing used to make up to 3 poses x every piece x a vertex list each, 60 times a second).
        for (int g = 0; g < plan.ghosts; g++) {
            if (blurOut[g] == null) blurOut[g] = new SolveOut();
            SolveOut ghost = blurOut[g];
            ghost.items.clear();
            ghost.toneStops = out.toneStops;
            ghost.toneBox = out.toneBox;
            ghost.toneDir = out.toneDir;
            java.util.ArrayList<cc.joycreator.avatar.solve.Item> pool = blurPool[g];
            java.util.ArrayList<float[]> bufs = blurBufs[g];
            int k = 0;
            for (cc.joycreator.avatar.solve.Item it : out.items) {
                if (it.ghost || it.mask != null) continue;          // (a masked piece is left out of the faint poses: its mask is of the true pose)
                cc.joycreator.avatar.solve.Item p = was.get(it.id);
                if (k == pool.size()) { pool.add(new cc.joycreator.avatar.solve.Item()); bufs.add(null); }
                cc.joycreator.avatar.solve.Item c = pool.get(k);
                c.id = it.id; c.img = it.img; c.tag = it.tag; c.under = it.under; c.uv = it.uv; c.idx = it.idx; c.a = it.a; c.nc = it.nc; c.nx = it.nx; c.ny = it.ny;
                if (p != null && p.v.length == it.v.length) {
                    float[] own = cc.joycreator.avatar.draw.PuppetBlur.toward(it.v, p.v, plan.back[g], bufs.get(k));   // (its own list, never the solver's)
                    bufs.set(k, own);
                    c.v = own;
                } else {
                    c.v = it.v;
                }
                ghost.items.add(c);
                k++;
            }
            gl.fade = plan.alpha[g];
            gl.draw(ghost, pics, view, null, 0, width, height);
            gl.fade = 1f;
        }
        blurGhosts = plan.ghosts;
    }

    private volatile double[] lastRootM;

    /** Stage coordinates back to the character's own (where it walked to and its turn taken off), from the last frame. */
    public double[] toInner(double[] p) {
        double[] m = lastRootM;
        return m == null ? p : cc.joycreator.avatar.solve.Mat.ap(cc.joycreator.avatar.solve.Mat.inv(m), p[0], p[1]);
    }

    private Signals frameSig;

    /** One frame's worth of everything the drawing needs. */
    public void frame(Signals sig, boolean moving, double dtSeconds, float scale, float ox, float oy) {
        // item 43: a still stage handed the same still pose and view again draws nothing new (Pause, a building stage left alone)
        boolean same = !moving && !live && sig == frameSig && scale == viewS && ox == viewX && oy == viewY;
        frameSig = sig;
        if (same) return;
        signals = sig == null ? new Signals() : sig;
        live = moving;
        dt = dtSeconds;
        viewS = scale;
        viewX = ox;
        viewY = oy;
        requestRender();
    }

    /** A stance forced to a level while it is being worked on (stance id to 0..1); empty lets the buttons decide. */
    public void setPoses(Map<String, Double> p) {
        poses = p == null ? new HashMap<>() : p;
        requestRender();
    }

    /** A colour set shown at a given level while it is being worked on (set id to 0..1); empty lets the buttons decide. */
    public void setTones(Map<String, Double> t) {
        tones = t == null ? new HashMap<>() : t;
        requestRender();
    }

    /** Shapes worn at a given strength whatever the signals say ({part id: {shape id: 0..1}}): what reshaping shows. */
    public void setShapes(Map<String, Map<String, Double>> s) {
        shapes = s == null ? new HashMap<>() : s;
        requestRender();
    }

    /** The drawing of a set that was on show on the last frame (its id), or null. */
    public String picked(String setId) {
        return lastPicks.get(setId);
    }

    private volatile Map<String, String> lastPicks = new HashMap<>();

    /** A part's matrix as drawn on the last frame (part space to stage space: x' = a x + c y + e, y' = b x + d y + f), or null. */
    public double[] matrix(String id) {
        return lastM.get(id);
    }

    /** Where one spot of a part with pins goes with its shapes worn at these strengths (the solver's warpAt). */
    public double[] warpAt(String nodeId, double x, double y, Map<String, Double> weights) {
        synchronized (solverLock) {
            CharacterSolver s = solver;
            return s == null ? new double[]{x, y} : s.warpAt(nodeId, x, y, weights);
        }
    }

    /** Onion skin: the other drawings of this set drawn faintly beside the one shown (null = off). */
    public void setOnion(String setId) {
        if (setId == null ? onionSet == null : setId.equals(onionSet)) return;
        onionSet = setId;
        requestRender();
    }

    /** Parts drawn that normally are not (the pilot's opt.show): the invisible lids as their shapes, while Show the lids is on. Only while still. */
    public void setShow(Map<String, Boolean> s) {
        show = s == null ? new HashMap<>() : s;
        requestRender();
    }

    /** "Try this drawing": a drawing of a set shown whatever the signals say (set id to drawing id). */
    public void setForce(Map<String, String> f) {
        force = f == null ? new HashMap<>() : f;
        requestRender();
    }

    // ── the GL thread ─────────────────────────────────────────────────────────────────────────────

    @Override
    public void onSurfaceCreated(GL10 g, EGLConfig c) {
        if (gl != null) gl.release();
        hero.lost();                       // a new context: the clip's texture went with the old one
        gl = new CharacterGl();
        backdrop.release();
        ground.release();
        ringsGl.release();
        meshGl.release();
        if (pics != null) gl.forget();
        broken = false;
    }

    @Override
    public void onSurfaceChanged(GL10 g, int w, int h) {
        width = w;
        height = h;
    }

    @Override
    public void onDrawFrame(GL10 g) {
        if (broken || gl == null) return;
        try {
            JSONObject next;
            boolean newPictures;
            synchronized (handOver) {
                next = pendingCharacter;
                newPictures = pendingNewPictures;
                pendingCharacter = null;
                if (next != null) pendingNewPictures = false;
            }
            if (next != null) {
                blurPrev = null;                                   // (a new character: nothing of the old one to smear from)
                if (pics == null || newPictures) {
                    pics = new BitmapPics(next, null);
                    gl.forget();
                } else pics.catchUp(next);
                synchronized (solverLock) {
                    solver = new CharacterSolver(next, pics);
                }
                java.util.Map<String, Boolean> kinds = new HashMap<>();
                ringParts(next.optJSONObject("root"), kinds);
                ringKinds = kinds;
                java.util.Set<String> hp = new java.util.HashSet<>();
                headParts(next.optJSONObject("root"), false, hp);
                headIds = hp;
            }
            if (solver == null) return;
            Signals s = signals;
            CharacterSolver.Opt opt = new CharacterSolver.Opt();
            opt.live = live;
            opt.dt = dt;
            Map<String, String> f = force;
            if (!f.isEmpty()) opt.force = f;
            Map<String, Boolean> sw = show;
            if (!sw.isEmpty() && !live) opt.show = sw;                  // (the pilot: show only while building)
            String on = onionSet;
            if (on != null) { opt.onion = on; opt.onionAlpha = 0.3; }
            Map<String, Double> ps = poses;
            if (!ps.isEmpty()) opt.poses = ps;
            Map<String, Double> tn = tones;
            if (!tn.isEmpty()) opt.tones = tn;
            Map<String, Map<String, Double>> sh = shapes;
            if (!sh.isEmpty()) opt.shapes = sh;
            SolveOut out;
            synchronized (solverLock) {
                out = solver.eval(s, opt);
            }
            lastM = new HashMap<>(out.m);
            lastPicks = new HashMap<>(out.picks);
            java.util.List<String> ord = new java.util.ArrayList<>();
            for (cc.joycreator.avatar.solve.Item it : out.items) if (!it.ghost) ord.add(it.id);
            lastOrder = ord;
            lastAnchor = new HashMap<>(s.anchor);
            lastTips = new HashMap<>(s.tips);
            lastRootM = out.rootM;
            keepHeadBox(out);
            lastRings = ringsOf(out, ringKinds);
            float[] bp = backdropPic;
            if (bp != null) backdrop.draw(width, height, bp);
            else ground.draw(width, height, density);                 // the plain stage: the pilot's radial dark and grid (item 6)
            gl.keep = true;
            CharacterGl.View view = new CharacterGl.View(viewS, viewX, viewY);
            long drawStart = System.nanoTime();
            blurUnder(out, view);                                  // W1-P055: faint earlier poses first, only while moving fast and the setting is on
            gl.draw(out, pics, view, null, 0, width, height);
            if (blurTiming) { blurDrawNs += System.nanoTime() - drawStart; blurFrames++; }
            java.util.Set<String> lit = spot;
            if (lit != null && !lit.isEmpty()) {                 // the pilot's 'spot' look: black at 58% over all, the part drawn again on top
                SolveOut only = new SolveOut();
                for (cc.joycreator.avatar.solve.Item it : out.items) if (!it.ghost && lit.contains(it.id)) only.items.add(it);
                only.toneStops = out.toneStops;
                only.toneBox = out.toneBox;
                only.toneDir = out.toneDir;
                if (!only.items.isEmpty()) ground.veilHole(width, height, 0.58f, () -> {   // AVA-q1: a hole in the veil, as the pilot's (the skin round a picked eye stays lit)
                    gl.keep = true;
                    gl.draw(only, pics, view, null, 0, width, height);
                });
                else ground.veil(width, height, 0.58f);
            }
            if (meshOn) {                                         // AVA-p: over the character and its spotlight, under the rings (the pilot's overlay order)
                java.util.Set<String> only = live ? null : meshOnly;
                if (live || only != null) meshGl.draw(cc.joycreator.avatar.draw.MeshLines.edges(out.items, only), view, width, height, density);
            }
            float[] circles = ringsOn ? cc.joycreator.avatar.draw.RingPlace.place(lastRings, viewS, viewX, viewY, density) : new float[0];
            ringsGl.draw(gl, view, width, height, density, circles);           // (over everything, as the view drew them; never in the hero clip)
            ringsDrawn = circles.length / 3;
            if (heroName != null && !heroName.isEmpty()) {
                // the window is multisampled and keeps its look: the clip gets the character drawn once more, plain
                // (no ground, grid or Spotlight in the clip: its own clear)
                hero.frame(width, height, (fb, w, h) -> {
                    GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, fb);
                    GLES20.glViewport(0, 0, w, h);
                    GLES20.glClearColor(0.051f, 0.051f, 0.063f, 1f);
                    GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT);
                    gl.keep = true;
                    gl.draw(out, pics, view, null, fb, w, h);
                });
            }
        } catch (RuntimeException e) {
            Log.w(TAG, "the GPU drawing stopped", e);
            broken = true;
            Failure f = failure;
            if (f != null) post(f::gpuFailed);
        }
    }

    @Override
    public void onPause() {
        String name = heroKey != null && !heroKey.isEmpty() ? heroKey : heroName;
        java.io.File clip = name == null || name.isEmpty() ? null
                : com.fadcam.ui.lobby.hero.HeroStageRecorder.avatarClip(getContext(), name);
        // queued before the pause, so it runs while the stage's context is still there
        queueEvent(() -> {
            if (clip != null) hero.takeTo(clip);
            else hero.release();
        });
        super.onPause();
        queueEvent(() -> {
            if (gl != null) gl.release();
            backdrop.release();
            gl = null;
        });
    }

    /** 4x multisampling when the phone has it, else the plain configuration. */
    static final class Chooser implements EGLConfigChooser {
        @Override
        public EGLConfig chooseConfig(EGL10 egl, EGLDisplay display) {
            int[] withMsaa = {EGL10.EGL_RED_SIZE, 8, EGL10.EGL_GREEN_SIZE, 8, EGL10.EGL_BLUE_SIZE, 8, EGL10.EGL_ALPHA_SIZE, 8,
                    EGL10.EGL_DEPTH_SIZE, 0, EGL10.EGL_RENDERABLE_TYPE, 4, EGL10.EGL_SAMPLE_BUFFERS, 1, EGL10.EGL_SAMPLES, 4, EGL10.EGL_NONE};
            int[] plain = {EGL10.EGL_RED_SIZE, 8, EGL10.EGL_GREEN_SIZE, 8, EGL10.EGL_BLUE_SIZE, 8, EGL10.EGL_ALPHA_SIZE, 8,
                    EGL10.EGL_DEPTH_SIZE, 0, EGL10.EGL_RENDERABLE_TYPE, 4, EGL10.EGL_NONE};
            EGLConfig[] out = new EGLConfig[1];
            int[] n = new int[1];
            if (egl.eglChooseConfig(display, withMsaa, out, 1, n) && n[0] > 0) return out[0];
            if (egl.eglChooseConfig(display, plain, out, 1, n) && n[0] > 0) return out[0];
            throw new IllegalArgumentException("no GL configuration");
        }
    }
}
