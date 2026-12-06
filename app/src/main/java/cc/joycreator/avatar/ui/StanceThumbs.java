package cc.joycreator.avatar.ui;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.RectF;
import android.util.LruCache;

import cc.joycreator.avatar.file.CharacterDoc;

import org.json.JSONObject;

/**
 * The little picture on a stance's button (lane F, checklist 28 and 29): the character itself in that stance, as the pilot's
 * stages.poseThumb ("the thing itself, not a sign for it"); Standing shows it as drawn. Each part the stance moves is drawn at the
 * stance's move, turn and size about its pivot (the stance's numbers, as the Arrange box writes them); the rest as drawn. Limbs
 * are not bent to reach here (the solver's job): at button size the stance reads.
 */
final class StanceThumbs {
    private final LruCache<String, Bitmap> cache = new LruCache<>(12);
    private RestPose drawer;
    private CharacterDoc doc;

    /** The character in {@code pose} (null = Standing), fitted in a square {@code px} on a side; null when it shows nothing. */
    Bitmap of(CharacterDoc d, JSONObject pose, int px) {
        if (d == null) return null;
        if (drawer == null || !drawer.samePictures(d)) {
            drawer = new RestPose(d, 4);
            cache.evictAll();
        } else if (doc != d) drawer.retarget(d);
        doc = d;
        JSONObject dd = pose == null ? null : pose.optJSONObject("d");
        String key = (pose == null ? "stand" : pose.optString("id")) + "#" + d.json.optJSONObject("root").toString().hashCode()
                + "#" + (dd == null ? 0 : dd.toString().hashCode()) + "@" + px;
        Bitmap b = cache.get(key);
        if (b != null) return b;
        RectF r = drawer.bounds(d.root);
        if (r == null || r.width() < 1 || r.height() < 1) return null;
        float side = Math.max(r.width(), r.height()) * (dd == null ? 1f : 1.25f);   // (room for a stance that reaches past the drawing)
        float s = px / side;
        b = Bitmap.createBitmap(px, px, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(b);
        c.translate(px / 2f, px / 2f);
        c.scale(s, s);
        c.translate(-r.centerX(), -r.centerY());
        for (CharacterDoc.Node k : d.root.kids) draw(c, k, dd);
        cache.put(key, b);
        return b;
    }

    private void draw(Canvas c, CharacterDoc.Node n, JSONObject dd) {
        if (n.hidden) return;
        JSONObject e = dd == null ? null : dd.optJSONObject(n.id);
        if (e == null) {
            if (dd != null && "group".equals(n.type) && movesBelow(n, dd)) {
                for (CharacterDoc.Node k : n.kids) draw(c, k, dd);
            } else drawer.drawSubtree(c, n, 0, 255);
            return;
        }
        RectF b = drawer.bounds(n);
        if (b == null) return;
        JSONObject pv = n.json.optJSONObject("pivot");
        float px = pv != null && pv.has("x") ? (float) pv.optDouble("x") : b.centerX();
        float py = pv != null && pv.has("y") ? (float) pv.optDouble("y") : b.centerY();
        int save = c.save();
        c.translate(px + (float) e.optDouble("x", 0), py + (float) e.optDouble("y", 0));
        c.rotate((float) e.optDouble("rot", 0));
        float sc = (float) e.optDouble("sc", 1);
        c.scale(sc, sc);
        c.translate(-px, -py);
        drawer.drawSubtree(c, n, 0, 255);
        c.restoreToCount(save);
    }

    private static boolean movesBelow(CharacterDoc.Node n, JSONObject dd) {
        for (CharacterDoc.Node k : n.kids) if (dd.has(k.id) || movesBelow(k, dd)) return true;
        return false;
    }
}
