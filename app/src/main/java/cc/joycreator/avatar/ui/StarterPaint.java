package cc.joycreator.avatar.ui;

import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.util.Base64;

import java.io.ByteArrayOutputStream;
import java.util.LinkedHashMap;
import java.util.Map;

import cc.joycreator.avatar.file.StarterOps;

/**
 * The phone's half of the walk-through's colours (AVA-i): a drawing's picture decoded, its hue turned by {@link StarterOps#hueShift}
 * (pure Java, checked on the PC) and written back as a PNG. Off the main thread; a picture kept beside the file (not inside it) or
 * one that will not decode is left out, and its drawing keeps its colours.
 */
final class StarterPaint {
    private StarterPaint() {}

    /** Each new id to its turned picture (from {@link StarterOps#needed}); the ones that could not be turned are left out. */
    static Map<String, String> turnAll(Map<String, String> need, int hue) {
        Map<String, String> out = new LinkedHashMap<>();
        for (Map.Entry<String, String> e : need.entrySet()) {
            String t = turn(e.getValue(), hue);
            if (t != null) out.put(e.getKey(), t);
        }
        return out;
    }

    /** Each new id to its dyed picture (from {@link StarterOps#neededHair}). */
    static Map<String, String> dyeAll(Map<String, StarterOps.Dye> need, int colour) {
        Map<String, String> out = new LinkedHashMap<>();
        for (Map.Entry<String, StarterOps.Dye> e : need.entrySet()) {
            String t = painted(e.getValue().picture, px -> StarterOps.dye(px, e.getValue().from, colour));
            if (t != null) out.put(e.getKey(), t);
        }
        return out;
    }

    /** One picture ("data:image/...;base64,...") turned {@code hue} degrees, or null. */
    static String turn(String picture, int hue) {
        return painted(picture, px -> StarterOps.hueShift(px, hue));
    }

    private static String painted(String picture, java.util.function.Consumer<int[]> paint) {
        if (picture == null || !picture.startsWith("data:")) return null;
        int comma = picture.indexOf(',');
        if (comma < 0) return null;
        try {
            byte[] raw = Base64.decode(picture.substring(comma + 1), Base64.DEFAULT);
            Bitmap b = BitmapFactory.decodeByteArray(raw, 0, raw.length);
            if (b == null) return null;
            int w = b.getWidth(), h = b.getHeight();
            int[] px = new int[w * h];
            b.getPixels(px, 0, w, 0, 0, w, h);
            b.recycle();
            paint.accept(px);
            Bitmap o = Bitmap.createBitmap(px, w, h, Bitmap.Config.ARGB_8888);
            ByteArrayOutputStream png = new ByteArrayOutputStream();
            o.compress(Bitmap.CompressFormat.PNG, 100, png);
            o.recycle();
            return "data:image/png;base64," + Base64.encodeToString(png.toByteArray(), Base64.NO_WRAP);
        } catch (IllegalArgumentException | OutOfMemoryError e) {
            return null;
        }
    }
}
