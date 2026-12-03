package cc.joycreator.avatar.ui;

import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.util.Base64;

import cc.joycreator.avatar.file.Lids;

import org.json.JSONException;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.util.HashMap;
import java.util.Map;

/** Keeps the eyelid pictures {@link Lids} makes in the character's {@code pictures} (as PNG text) and reads skin colour from its drawings. */
public final class LidStore implements Lids.Store {
    private final JSONObject pictures;
    private final Map<String, Bitmap> seen = new HashMap<>();

    public LidStore(JSONObject character) throws JSONException {
        JSONObject p = character.optJSONObject("pictures");
        if (p == null) character.put("pictures", p = new JSONObject());
        pictures = p;
    }

    @Override
    public String put(int w, int h, int[] argb, String name) {
        Bitmap b = Bitmap.createBitmap(argb, w, h, Bitmap.Config.ARGB_8888);
        ByteArrayOutputStream o = new ByteArrayOutputStream();
        b.compress(Bitmap.CompressFormat.PNG, 100, o);
        b.recycle();
        String id = "lid" + Long.toString(System.nanoTime() % 100000000L, 36) + pictures.length();
        try {
            pictures.put(id, "data:image/png;base64," + Base64.encodeToString(o.toByteArray(), Base64.NO_WRAP));
        } catch (JSONException e) {
            throw new IllegalStateException(e);
        }
        return id;
    }

    @Override
    public int[] rgba(String img, int x, int y) {
        Bitmap b = seen.get(img);
        if (b == null && !seen.containsKey(img)) {
            String src = pictures.optString(img, "");
            int comma = src.indexOf(',');
            if (src.startsWith("data:") && comma > 0) {
                byte[] raw = Base64.decode(src.substring(comma + 1), Base64.DEFAULT);
                b = BitmapFactory.decodeByteArray(raw, 0, raw.length);
            }
            seen.put(img, b);
        }
        if (b == null || x < 0 || y < 0 || x >= b.getWidth() || y >= b.getHeight()) return null;
        int p = b.getPixel(x, y);
        return new int[]{(p >> 16) & 255, (p >> 8) & 255, p & 255, (p >>> 24) & 255};
    }
}
