package cc.joycreator.avatar.ui;

import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.RectF;
import android.graphics.Paint;
import android.util.Base64;

import cc.joycreator.avatar.file.CharacterDoc;

import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

/**
 * Draws a character standing still: the tree as the file has it, one drawing of each set, no bending.
 *
 * <p>This is the room's first picture, before the solver port (X2) and the GL drawing (X3) exist. It is deliberately
 * not the real pose: the stage says so nowhere to the user, but it is the only thing that draws a character until
 * {@code CharacterSolver} lands, and it is replaced then, not extended.</p>
 */
final class RestPose implements PoseRenderer {
    private CharacterDoc doc;
    private final Map<String, Bitmap> bitmaps = new HashMap<>();
    private final Paint paint = new Paint(Paint.FILTER_BITMAP_FLAG | Paint.ANTI_ALIAS_FLAG);

    /** Pictures decoded at 1 / {@code sample} of their pixels (a small preview), still drawn at their size on the character. */
    private final int sample;

    RestPose(CharacterDoc doc) {
        this(doc, 1);
    }

    RestPose(CharacterDoc doc, int sample) {
        this.doc = doc;
        this.sample = Math.max(1, sample);
    }

    /** Colour sets drawn on (AVA-j2, a look's card): stops from {@code Tone.stopsOn}; null or empty for the plain colours. */
    private java.util.List<double[]> tones;
    private final Map<String, Bitmap> toned = new HashMap<>();
    /** Inside a part that keeps its own colours ({@code noTone}, inherited down as on the stage). */
    private boolean keepColours;

    void tones(java.util.List<double[]> stops) {
        tones = stops == null || stops.isEmpty() ? null : stops;
        toned.clear();
    }

    private Bitmap tonedBitmap(String img, Bitmap b) {
        if (tones == null || keepColours) return b;
        Bitmap t = toned.get(img);
        if (t != null) return t;
        int w = b.getWidth(), h = b.getHeight();
        int[] px = new int[w * h];
        b.getPixels(px, 0, w, 0, 0, w, h);
        cc.joycreator.avatar.file.Tone.recolour(px, tones);
        t = Bitmap.createBitmap(px, w, h, Bitmap.Config.ARGB_8888);
        toned.put(img, t);
        return t;
    }

    /** The same character after an edit of its tree: the pictures are the same, so the decoded ones are kept. */
    @Override
    public void retarget(CharacterDoc d) {
        doc = d;
    }

    @Override
    public boolean samePictures(CharacterDoc d) {
        return doc.pictures == d.pictures || doc.pictures.size() == d.pictures.size() && doc.name.equals(d.name) && doc.pictures.keySet().equals(d.pictures.keySet());
    }

    /** One part drawn on its own, optionally tinted and see-through (the ghost of a neighbouring drawing while matching). */
    @Override
    public void drawSubtree(Canvas c, CharacterDoc.Node n, int tint, int alpha) {
        paint.setAlpha(alpha);
        if (tint != 0) paint.setColorFilter(new android.graphics.PorterDuffColorFilter(tint, android.graphics.PorterDuff.Mode.SRC_ATOP));
        drawNode(c, n);
        paint.setColorFilter(null);
        paint.setAlpha(255);
    }

    /** Draws into the rectangle at the origin of the canvas, sized doc.w x doc.h (the caller scales). */
    @Override
    public void draw(Canvas c) {
        drawNode(c, doc.root);
    }

    private void drawNode(Canvas c, CharacterDoc.Node n) {
        if (n.hidden) return;
        boolean was = keepColours;
        if (n.json.optBoolean("noTone", false)) keepColours = true;
        try {
            drawPlaced(c, n);
        } finally {
            keepColours = was;
        }
    }

    private void drawPlaced(Canvas c, CharacterDoc.Node n) {
        org.json.JSONObject j = n.json;
        if (j.has("dx") || j.has("dy") || j.has("rot") || j.has("sc")) {
            // a part nudged by hand (the transform box): moved, turned and resized about its pivot
            RectF b = bounds(n);
            if (b != null) {
                org.json.JSONObject pv = j.optJSONObject("pivot");
                float px = pv != null && pv.has("x") ? (float) pv.optDouble("x") : b.centerX();
                float py = pv != null && pv.has("y") ? (float) pv.optDouble("y") : b.centerY();
                int save = c.save();
                c.translate(px + (float) j.optDouble("dx", 0), py + (float) j.optDouble("dy", 0));
                c.rotate((float) j.optDouble("rot", 0));
                float sc = (float) j.optDouble("sc", 1);
                c.scale(sc, sc);
                c.translate(-px, -py);
                drawBody(c, n);
                c.restoreToCount(save);
                return;
            }
        }
        drawBody(c, n);
    }

    private void drawBody(Canvas c, CharacterDoc.Node n) {
        switch (n.type) {
            case "art": {
                if (blinkHides(n)) break;
                Bitmap b = bitmap(n.img);
                if (b == null) break;
                float[] sz = shownSize(n.img, b);
                b = tonedBitmap(n.img, b);
                if (sz[0] == b.getWidth() && sz[1] == b.getHeight()) c.drawBitmap(b, n.x, n.y, paint);
                else c.drawBitmap(b, null, new RectF(n.x, n.y, n.x + sz[0], n.y + sz[1]), paint);      // finer art: more pixels, the same size on the character
                break;
            }
            case "set": {
                CharacterDoc.Node k = pick(n);
                if (k != null) drawNode(c, k);
                break;
            }
            case "mirror":
                break; // an angle that is another one flipped: the solver's job
            default:                                                           // (the first in the list is in front, as on the stage: the last is drawn first)
                for (int i = n.kids.size() - 1; i >= 0; i--) if (!restingLid(n.kids.get(i))) drawNode(c, n.kids.get(i));
        }
    }

    /** An eyelid waits outside its eye and only shows inside it (the stage cuts it there): standing still, the eye is drawn without it. */
    private static boolean restingLid(CharacterDoc.Node n) {
        return "lidU".equals(n.role) || "lidL".equals(n.role);
    }

    /** "Try this drawing": the drawing the person chose to look at for a set, kept only while they look. */
    private final Map<String, String> tried = new HashMap<>();

    @Override
    public void tryDrawing(String setId, String kidId) {
        if (kidId == null) tried.remove(setId);
        else tried.put(setId, kidId);
    }

    /** What the live hands and the take say now (the take's own lane names); empty until Perform or Motion drives it. */
    private Map<String, Object> sig = new HashMap<>();

    @Override
    public void setSignals(Map<String, Object> s) {
        sig = s == null ? new HashMap<>() : s;
    }

    private double num(String k) {
        Object v = sig.get(k);
        return v instanceof Number ? ((Number) v).doubleValue() : 0;
    }

    /**
     * The drawing a set shows. A crude stand-in for the solver until X2 lands: a turning head shows the angle nearest to
     * where the pad is (a hard swap, no bending), a mouth of shapes shows the shape, a set with buttons shows the one a
     * button switched on, otherwise the resting drawing.
     */
    private CharacterDoc.Node pick(CharacterDoc.Node set) {
        String t = tried.get(set.id);
        if (t != null) for (CharacterDoc.Node k : set.kids) if (k.id.equals(t) && !k.hidden) return k;
        if ("turn".equals(set.pickBy)) {
            CharacterDoc.Node best = null;
            double bd = 1e9;
            for (CharacterDoc.Node k : set.kids) {
                if (k.hidden || "mirror".equals(k.type)) continue;
                org.json.JSONArray at = k.json.optJSONArray("at");
                if (at == null || at.length() < 2) continue;
                double dx = at.optDouble(0) - num("turnX"), dy = at.optDouble(1) - num("turnY"), d = dx * dx + dy * dy;
                if (d < bd) {
                    bd = d;
                    best = k;
                }
            }
            if (best != null) return best;
        } else if ("viseme".equals(set.pickBy)) {
            Object v = sig.get("vis");
            for (CharacterDoc.Node k : set.kids) if (!k.hidden && v != null && v.equals(k.json.optString("shape", null))) return k;
        } else {
            for (CharacterDoc.Node k : set.kids) {
                String trig = k.json.optString("trig", "");
                if (!k.hidden && !trig.isEmpty() && num("g:" + trig) > 0.5) return k;
            }
            String rest = set.json.optJSONObject("pick") == null ? "" : set.json.optJSONObject("pick").optString("rest", "");
            if (!rest.isEmpty()) for (CharacterDoc.Node k : set.kids) if (k.id.equals(rest)) return k;
        }
        CharacterDoc.Node first = null;
        for (CharacterDoc.Node k : set.kids) {
            if (k.hidden) continue;
            if (first == null) first = k;
            if ("turn".equals(set.pickBy) && k.name.toLowerCase(Locale.ROOT).contains("front")) return k;
        }
        return first;
    }

    /** An eye drawn closed shows only while the eyes are shut, and the open ones hide then. */
    private boolean blinkHides(CharacterDoc.Node n) {
        String b = n.json.optString("blink", "");
        if (b.isEmpty()) return false;
        boolean shut = num("blinkL") > 0.5 || num("blinkR") > 0.5;
        return "closed".equals(b) ? !shut : shut;
    }

    private Bitmap bitmap(String img) {
        if (img.isEmpty()) return null;
        Bitmap b = bitmaps.get(img);
        if (b != null) return b;
        String src = doc.pictures.get(img);
        if (src == null) return null;
        int comma = src.indexOf(',');
        if (!src.startsWith("data:") || comma < 0) return null; // a picture beside the file: the folder reader's job
        try {
            byte[] raw = Base64.decode(src.substring(comma + 1), Base64.DEFAULT);
            BitmapFactory.Options o = new BitmapFactory.Options();
            o.inSampleSize = sample;
            b = BitmapFactory.decodeByteArray(raw, 0, raw.length, o);
        } catch (IllegalArgumentException e) {
            b = null;
        }
        if (b != null) bitmaps.put(img, b);
        return b;
    }

    /** Where a part is on the picture (the drawings it shows now), or null when it shows nothing. */
    /** The size a drawing takes up on the character: its own pixels, unless it is finer art ({@code fine} in the file). */
    private float[] shownSize(String img, Bitmap b) {
        org.json.JSONObject fine = doc.json.optJSONObject("fine");
        org.json.JSONArray f = fine == null ? null : fine.optJSONArray(img);
        return f != null && f.length() >= 2 ? new float[]{(float) f.optDouble(0), (float) f.optDouble(1)} : new float[]{b.getWidth() * sample, b.getHeight() * sample};
    }

    @Override
    public RectF bounds(CharacterDoc.Node n) {
        if (n == null) return null;                                            // (the part in hand went with an Undo or another character: Fit then frames the whole one)
        RectF out = new RectF();
        boolean[] any = {false};
        grow(n, out, any);
        return any[0] ? out : null;
    }

    private void grow(CharacterDoc.Node n, RectF out, boolean[] any) {
        if (n.hidden) return;
        switch (n.type) {
            case "art": {
                Bitmap b = bitmap(n.img);
                if (b == null) return;
                float[] sz = shownSize(n.img, b);
                RectF r = new RectF(n.x, n.y, n.x + sz[0], n.y + sz[1]);
                if (any[0]) out.union(r);
                else out.set(r);
                any[0] = true;
                return;
            }
            case "set": {
                CharacterDoc.Node k = pick(n);
                if (k != null) grow(k, out, any);
                return;
            }
            case "mirror":
                return;
            default:
                for (CharacterDoc.Node k : n.kids) grow(k, out, any);
        }
    }

    @Override
    public java.util.List<CharacterDoc.Node> shown(CharacterDoc.Node n) {
        java.util.List<CharacterDoc.Node> out = new java.util.ArrayList<>();
        collectShown(n, out);
        return out;
    }

    private void collectShown(CharacterDoc.Node n, java.util.List<CharacterDoc.Node> out) {
        if (n.hidden) return;
        out.add(n);
        switch (n.type) {
            case "set": {
                CharacterDoc.Node k = pick(n);
                if (k != null) collectShown(k, out);
                return;
            }
            case "art":
            case "mirror":
                return;
            default:
                for (CharacterDoc.Node k : n.kids) collectShown(k, out);
        }
    }

    @Override
    public cc.joycreator.avatar.solve.Pics pics() {
        return new cc.joycreator.avatar.solve.Pics() {
            private final Map<String, byte[]> alphas = new HashMap<>();

            @Override
            public boolean has(String img) {
                return bitmap(img) != null;
            }

            @Override
            public int w(String img) {
                return Math.round(shownSize(img, bitmap(img))[0]);
            }

            @Override
            public int h(String img) {
                return Math.round(shownSize(img, bitmap(img))[1]);
            }

            @Override
            public int ver(String img) {
                return 1;
            }

            @Override
            public byte[] alpha(String img) {
                byte[] a = alphas.get(img);
                if (a != null) return a;
                Bitmap b = bitmap(img);
                int bw = b.getWidth(), bh = b.getHeight(), w = w(img), h = h(img);
                int[] px = new int[bw * bh];
                b.getPixels(px, 0, bw, 0, 0, bw, bh);
                a = new byte[w * h];
                for (int y = 0; y < h; y++) for (int x = 0; x < w; x++) a[y * w + x] = (byte) (px[Math.min(bh - 1, y * bh / h) * bw + Math.min(bw - 1, x * bw / w)] >>> 24);
                alphas.put(img, a);
                return a;
            }
        };
    }

    @Override
    public double[] restBounds(CharacterDoc.Node n) {
        double[] b = {1e9, 1e9, -1e9, -1e9};
        growAll(n, b);
        return b[0] > b[2] ? null : b;
    }

    private void growAll(CharacterDoc.Node n, double[] b) {
        if ("art".equals(n.type)) {
            Bitmap bm = bitmap(n.img);
            if (bm != null) {
                float[] sz = shownSize(n.img, bm);
                b[0] = Math.min(b[0], n.x);
                b[1] = Math.min(b[1], n.y);
                b[2] = Math.max(b[2], n.x + sz[0]);
                b[3] = Math.max(b[3], n.y + sz[1]);
            }
        }
        for (CharacterDoc.Node k : n.kids) growAll(k, b);
    }

    @Override
    public CharacterDoc.Node hit(float x, float y) {
        java.util.List<CharacterDoc.Node> all = shown(doc.root);
        for (int i = all.size() - 1; i >= 0; i--) {
            CharacterDoc.Node n = all.get(i);
            if (!"art".equals(n.type)) continue;
            Bitmap b = bitmap(n.img);
            if (b == null) continue;
            float[] sz = shownSize(n.img, b);
            int px = Math.round((x - n.x) * b.getWidth() / sz[0]), py = Math.round((y - n.y) * b.getHeight() / sz[1]);
            if (px < 0 || py < 0 || px >= b.getWidth() || py >= b.getHeight()) continue;
            if (android.graphics.Color.alpha(b.getPixel(px, py)) > 40) return n;
        }
        return null;
    }

    @Override
    public void release() {
        for (Bitmap b : bitmaps.values()) b.recycle();
        bitmaps.clear();
    }
}
