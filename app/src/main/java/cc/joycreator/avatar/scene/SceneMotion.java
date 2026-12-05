package cc.joycreator.avatar.scene;

import org.json.JSONObject;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Send to Studio with the scene's movement (item 4): the camera lane played the way the room plays it (Play the whole scene: the
 * same {@link SceneClock}, the same shots, cuts and glides), sampled at Studio's frame rate and written as position and size keys on
 * every layer, so Studio's preview and its export frame the scene as the room does. Swaying objects lean in the wind as rotation
 * keys about their foot. Haze is each layer's air colour and how much of it (Studio carries it as a Solid Color effect).
 *
 * <p>What is approximate, said plainly: the room BENDS a swaying object (its top leans, its foot stays, the middle curves); Studio
 * turns the whole picture about its foot, so the top lands where the room's does and the middle is straight. A close-up follows the
 * character's place on the stage, as the room does (both use the drawing's resting box, not its walk).</p>
 */
public final class SceneMotion {
    private SceneMotion() {
    }

    /** Studio's export frame rate: one sample, and so at most one key, per exported frame. */
    public static final double FPS = 30;
    /** A key is kept only where a straight line from the last one would miss by more than this (frame fractions; degrees for turns). */
    public static final double EPS = 0.0004, EPS_DEG = 0.05;

    /** One property's keys: times in ms from the layer's start, values, and whether the value holds until the next key (a cut). */
    public static final class Track {
        public final List<Long> ms = new ArrayList<>();
        public final List<Double> v = new ArrayList<>();
        public final List<Boolean> hold = new ArrayList<>();

        public boolean isEmpty() {
            return ms.isEmpty();
        }

        /** The value at {@code t} ms, read the way Studio reads its keys (linear, or held before a cut); {@code base} when there are none. */
        public double at(double t, double base) {
            if (ms.isEmpty()) return base;
            if (t <= ms.get(0)) return v.get(0);
            for (int i = 0; i + 1 < ms.size(); i++) {
                if (t < ms.get(i + 1)) {
                    if (hold.get(i)) return v.get(i);
                    double u = (t - ms.get(i)) / (double) (ms.get(i + 1) - ms.get(i));
                    return v.get(i) + (v.get(i + 1) - v.get(i)) * u;
                }
            }
            return v.get(v.size() - 1);
        }
    }

    /** One layer's movement: where it is at the start (Studio's still values) and its keys (empty when that property never moves). */
    public static final class Moving {
        public String id;
        public double cx, cy, height, rot;
        public final Track x = new Track(), y = new Track(), size = new Track(), turn = new Track();
        /** The air's colour and how much of it covers this layer {r, g, b, amount} (0..1), or null when the set has no haze for it. */
        public float[] haze;
    }

    /** The whole send: how long the scene runs (s) and each layer's movement by item id. */
    public static final class Result {
        public double length;
        public final Map<String, Moving> layers = new LinkedHashMap<>();
        /** How many camera cuts were found (for the checks). */
        public int cuts;
    }

    /**
     * @param pictures picture id to {width, height}, as for {@link SceneToStudio#plan}
     * @param cast cast item id to its drawing
     * @param takeLength cast item id to its take's length in seconds (missing = no take)
     */
    public static Result bake(Scene sc, Map<String, int[]> pictures, Map<String, SceneToStudio.Cast> cast, Map<String, Double> takeLength) {
        final Map<String, double[]> rest = new HashMap<>();
        for (JSONObject it : sc.cast()) {
            SceneToStudio.Cast c = cast.get(it.optString("id"));
            if (c == null || c.w <= 0 || c.h <= 0) continue;
            double[] b = c.box != null ? c.box : new double[]{0, 0, c.w, c.h};
            SceneGeometry.Place p = SceneDraw.place(sc, it, b, c.settings);
            rest.put(it.optString("id"), new double[]{b[0] * p.k + p.tx, b[1] * p.k + p.ty, b[2] * p.k + p.tx, b[3] * p.k + p.ty});
        }
        Players who = new Players(sc, rest, takeLength);
        SceneClock clock = new SceneClock(sc);
        double[] fr = sc.frame();
        Result out = new Result();
        out.length = clock.length(who);
        double len = out.length > 0 ? out.length : 0;
        int n = Math.max(1, (int) Math.ceil(len * FPS - 1e-9));
        if (len > 0) clock.playAll(who);
        List<SceneClock.Cam> cams = new ArrayList<>();
        boolean[] cutBefore = new boolean[n];
        for (int i = 0; i < n; i++) {
            double dt = i == 0 ? 0 : 1 / FPS;
            if (len > 0) clock.tick(who, null, dt);
            cutBefore[i] = i > 0 && clock.cutPending();
            SceneClock.Cam c = clock.camNow(who, fr, dt);
            cams.add(new SceneClock.Cam(c.x, c.y, c.z));
            if (cutBefore[i]) out.cuts++;
        }

        double[] f = SceneGeometry.frame(sc.shape());
        SceneDraw.Layers L = SceneDraw.layers(sc);
        List<JSONObject[]> order = new ArrayList<>();
        for (JSONObject it : L.backs) order.add(new JSONObject[]{it, null});
        for (JSONObject it : L.stand) order.add(new JSONObject[]{it, null});
        for (JSONObject it : L.fronts) order.add(new JSONObject[]{it, null});
        for (JSONObject[] o : order) {
            JSONObject it = o[0];
            String kind = it.optString("kind");
            boolean isCast = "cast".equals(kind), isBack = L.backs.contains(it), isFront = L.fronts.contains(it);
            double[][] s = new double[n][];
            for (int i = 0; i < n; i++) {
                s[i] = isCast ? actor(sc, it, cast, cams.get(i), f) : isBack || isFront ? pane(it, pictures, cams.get(i), f, isBack ? 0.22 : -0.15)
                        : object(sc, it, pictures, cams.get(i), f, i / FPS);
                if (s[i] == null) break;
            }
            if (s[0] == null) continue;
            Moving m = new Moving();
            m.id = it.optString("id");
            m.cx = s[0][0];
            m.cy = s[0][1];
            m.height = s[0][2];
            m.rot = s[0][3];
            keys(m.x, s, 0, cutBefore, EPS);
            keys(m.y, s, 1, cutBefore, EPS);
            keys(m.size, s, 2, cutBefore, EPS);
            keys(m.turn, s, 3, cutBefore, EPS_DEG);
            if (!isBack && !isFront) m.haze = SceneDraw.haze(sc, it.optDouble("y"));
            out.layers.put(m.id, m);
        }
        return out;
    }

    // ── where one thing is in the frame for one camera: {cx, cy, height, turn} (cx of the frame's width, cy and height of its height)

    private static double[] actor(Scene sc, JSONObject it, Map<String, SceneToStudio.Cast> cast, SceneClock.Cam cam, double[] f) {
        SceneToStudio.Cast c = cast.get(it.optString("id"));
        if (c == null || c.w <= 0 || c.h <= 0) return null;
        double[] box = c.box != null ? c.box : new double[]{0, 0, c.w, c.h};
        SceneGeometry.Place p = SceneDraw.place(sc, it, box, c.settings);
        return framed(new double[]{p.tx, p.ty, p.tx + c.w * p.k, p.ty + c.h * p.k}, cam, f, 0);
    }

    private static double[] object(Scene sc, JSONObject it, Map<String, int[]> pictures, SceneClock.Cam cam, double[] f, double t) {
        int[] wh = size(pictures, it);
        if (wh == null || wh[0] <= 0 || wh[1] <= 0) return null;
        double k = sizeOf(it) * sc.depth(it.optDouble("y")), w = wh[0] * k, h = wh[1] * k, x = it.optDouble("x"), y = it.optDouble("y");
        double sw = SceneDraw.sway(sc, it, h, t);
        if (sw == 0) return framed(new double[]{x - w / 2, y - h, x + w / 2, y}, cam, f, 0);
        double th = Math.asin(SceneGeometry.clamp(sw / h, -1, 1));                 // turned about its foot so its top lands where the room's does
        double mx = x + h / 2 * Math.sin(th), my = y - h / 2 * Math.cos(th);
        return framed(new double[]{mx - w / 2, my - h / 2, mx + w / 2, my + h / 2}, cam, f, Math.toDegrees(th));
    }

    private static double[] pane(JSONObject it, Map<String, int[]> pictures, SceneClock.Cam cam, double[] f, double dpar) {
        int[] wh = size(pictures, it);
        if (wh == null || wh[0] <= 0 || wh[1] <= 0) return null;
        double par = it.has("par") ? it.optDouble("par") : dpar;
        return framed(SceneDraw.pane(it, wh[0], wh[1]).box, SceneDraw.paneCam(cam, par), f, 0);
    }

    /** A box on the stage seen through a camera, as Studio places a picture: its centre in the frame and its height. */
    static double[] framed(double[] b, SceneClock.Cam cam, double[] f, double deg) {
        double W = SceneGeometry.W, H = SceneGeometry.H, z = cam.z;
        double mx = ((b[0] + b[2]) / 2 - cam.x) * z + W / 2, my = ((b[1] + b[3]) / 2 - cam.y) * z + H / 2;
        return new double[]{(mx - f[0]) / f[2], my / H, (b[3] - b[1]) * z / H, deg};
    }

    private static int[] size(Map<String, int[]> pictures, JSONObject it) {
        String img = it.optString("img", "");
        org.json.JSONArray loop = it.optJSONArray("frames");
        if (!pictures.containsKey(img) && loop != null && loop.length() > 0) img = loop.optString(0, img);
        return pictures.get(img);
    }

    private static double sizeOf(JSONObject it) {
        double s = it.optDouble("s", 1);
        return s == 0 || Double.isNaN(s) ? 1 : s;
    }

    /** Keys for one property: the fewest that a straight line between them reproduces within {@code eps}; a cut holds the frame before it. */
    static void keys(Track tr, double[][] s, int p, boolean[] cutBefore, double eps) {
        int n = 0;
        while (n < s.length && s[n] != null) n++;
        boolean moves = false;
        for (int i = 1; i < n && !moves; i++) moves = Math.abs(s[i][p] - s[0][p]) > eps;
        if (!moves) return;
        int a = 0;
        add(tr, 0, s[0][p], false);
        while (a < n - 1) {
            if (cutBefore[a + 1]) {                                               // the frame before a cut holds until the cut
                tr.hold.set(tr.hold.size() - 1, true);
                add(tr, a + 1, s[a + 1][p], false);
                a++;
                continue;
            }
            int b = a + 1;
            while (b + 1 < n && !cutBefore[b + 1] && straight(s, p, a, b + 1, eps)) b++;
            add(tr, b, s[b][p], false);
            a = b;
        }
    }

    private static boolean straight(double[][] s, int p, int a, int b, double eps) {
        for (int i = a + 1; i < b; i++) {
            double u = (i - a) / (double) (b - a), want = s[a][p] + (s[b][p] - s[a][p]) * u;
            if (Math.abs(want - s[i][p]) > eps) return false;
        }
        return true;
    }

    private static void add(Track tr, int i, double v, boolean hold) {
        tr.ms.add(Math.round(i * 1000 / FPS));
        tr.v.add(v);
        tr.hold.add(hold);
    }

    /** What the clock asks about the cast, with nobody in hand: each one's take length and its resting box on the stage. */
    private static final class Players implements SceneClock.Cast {
        private final Scene sc;
        private final Map<String, double[]> rest;
        private final Map<String, Double> takes;

        Players(Scene sc, Map<String, double[]> rest, Map<String, Double> takes) {
            this.sc = sc;
            this.rest = rest;
            this.takes = takes;
        }

        @Override
        public List<String> ids() {
            List<String> l = new ArrayList<>();
            for (JSONObject it : sc.cast()) if (rest.containsKey(it.optString("id"))) l.add(it.optString("id"));
            return l;
        }

        @Override
        public double duration(String id) {
            Double d = takes.get(id);
            return d == null ? 0 : d;
        }

        @Override
        public boolean hasTake(String id) {
            return duration(id) > 0;
        }

        @Override
        public boolean recording(String id) {
            return false;
        }

        @Override
        public boolean playing(String id) {
            return false;
        }

        @Override
        public boolean scrubbing(String id) {
            return false;
        }

        @Override
        public double phase(String id) {
            return 0;
        }

        @Override
        public void follow(String id, double ph) {
        }

        @Override
        public void unfollow(String id) {
        }

        @Override
        public void sceneLength(String id, double len) {
        }

        @Override
        public double[] box(String id) {
            return rest.get(id);
        }

        @Override
        public double[] headBox(String id) {
            return null;
        }
    }
}
