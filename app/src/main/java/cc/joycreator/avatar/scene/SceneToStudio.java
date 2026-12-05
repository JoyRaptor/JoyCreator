package cc.joycreator.avatar.scene;

import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Send to Studio, not flattened (slice 3): where each thing of a scene lands in a Studio project made at the scene's frame.
 * Pure maths over the room's own ({@link SceneDraw}, {@link SceneGeometry}), so Studio matches the room: the same sizes, the
 * same feet, the same back-to-front order. Studio places a sprite by its centre as a fraction of the frame and its HEIGHT as a
 * fraction of the frame's height. The camera lane, haze and the wind on objects are not carried (a still view of the scene).
 */
public final class SceneToStudio {
    private SceneToStudio() {
    }

    /**
     * Studio's canvas key for a scene's shape ("16:9" is Studio's "16_9"). Studio does not know "16:9": it fell back to the first clip's
     * own shape, so every scene sent before this was exported upright (an emulator export of a 16:9 scene came out 594x1056).
     */
    public static String studioCanvas(String shape) {
        for (String s : SceneGeometry.SHAPES) if (s.equals(shape)) return s.replace(':', '_');
        return "16_9";
    }

    /** One layer for Studio, back to front. */
    public static final class Layer {
        /** The scene item's id, its kind ({@code back}, {@code stand}, {@code front}, {@code cast}) and its picture id (null for cast). */
        public String id, kind, img;
        /** The centre in the frame (0..1 across, 0..1 down) and the height as a fraction of the frame's height. */
        public double cx, cy, height;
        public boolean flip;
    }

    /** A cast member's drawing: its size, the box it fills at rest (null = the whole drawing) and its file's settings (or null). */
    public static final class Cast {
        public final int w, h;
        public final double[] box;
        public final JSONObject settings;

        public Cast(int w, int h, double[] box, JSONObject settings) {
            this.w = w;
            this.h = h;
            this.box = box;
            this.settings = settings;
        }
    }

    /**
     * @param pictures picture id to {width, height}; a thing whose picture is missing is left out
     * @param cast cast item id to its drawing; a member that cannot be read is left out
     */
    public static List<Layer> plan(Scene sc, Map<String, int[]> pictures, Map<String, Cast> cast) {
        SceneDraw.Layers l = SceneDraw.layers(sc);
        List<Layer> out = new ArrayList<>();
        double[] fr = SceneGeometry.frame(sc.shape());
        for (JSONObject it : l.backs) pane(out, fr, it, "back", pictures);
        for (JSONObject it : l.stand) {
            if ("cast".equals(it.optString("kind"))) actor(out, fr, sc, it, cast);
            else object(out, fr, sc, it, pictures);
        }
        for (JSONObject it : l.fronts) pane(out, fr, it, "front", pictures);
        return out;
    }

    private static int[] size(Map<String, int[]> pictures, JSONObject it) {
        String img = it.optString("img", "");
        org.json.JSONArray loop = it.optJSONArray("frames");
        if (!pictures.containsKey(img) && loop != null && loop.length() > 0) img = loop.optString(0, img);
        return pictures.get(img);
    }

    private static String imgOf(Map<String, int[]> pictures, JSONObject it) {
        String img = it.optString("img", "");
        org.json.JSONArray loop = it.optJSONArray("frames");
        if (!pictures.containsKey(img) && loop != null && loop.length() > 0) img = loop.optString(0, img);
        return img;
    }

    private static void pane(List<Layer> out, double[] fr, JSONObject it, String kind, Map<String, int[]> pictures) {
        int[] wh = size(pictures, it);
        if (wh == null || wh[0] <= 0 || wh[1] <= 0) return;
        out.add(layer(fr, it, kind, imgOf(pictures, it), SceneDraw.pane(it, wh[0], wh[1]).box));
    }

    private static void object(List<Layer> out, double[] fr, Scene sc, JSONObject it, Map<String, int[]> pictures) {
        int[] wh = size(pictures, it);
        if (wh == null || wh[0] <= 0 || wh[1] <= 0) return;
        out.add(layer(fr, it, "stand", imgOf(pictures, it), SceneDraw.object(sc, it, wh[0], wh[1], 0).box));
    }

    private static void actor(List<Layer> out, double[] fr, Scene sc, JSONObject it, Map<String, Cast> cast) {
        Cast c = cast.get(it.optString("id"));
        if (c == null || c.w <= 0 || c.h <= 0) return;
        double[] box = c.box != null ? c.box : new double[]{0, 0, c.w, c.h};
        SceneGeometry.Place p = SceneDraw.place(sc, it, box, c.settings);
        // the whole drawing (0,0)-(w,h) is the sprite's picture, so that is the rectangle that lands on the stage
        out.add(layer(fr, it, "cast", null, new double[]{p.tx, p.ty, p.tx + c.w * p.k, p.ty + c.h * p.k}));
    }

    private static Layer layer(double[] fr, JSONObject it, String kind, String img, double[] b) {
        Layer a = new Layer();
        a.id = it.optString("id");
        a.kind = kind;
        a.img = img;
        a.flip = it.optBoolean("flip");
        a.cx = ((b[0] + b[2]) / 2 - fr[0]) / fr[2];
        a.cy = ((b[1] + b[3]) / 2) / SceneGeometry.H;
        a.height = (b[3] - b[1]) / SceneGeometry.H;
        return a;
    }
}
