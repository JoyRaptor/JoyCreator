package cc.joycreator.avatar.file;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.List;
import java.util.Random;

/**
 * The "separate pictures" door (spec A4): a new character whose layers are the pictures the person picked, each one
 * landing in Extras on a tidy grid, ready to be told what it is. Pure JSON, so the same file opens in the pilot.
 */
public final class LooseCharacter {
    /** One picture: its name, how big it was drawn (the picture itself may be coarser), and the picture itself as a {@code data:image/png;base64,...} text. */
    public static final class Pic {
        public final String name, dataUrl;
        public final int w, h;

        public Pic(String name, int w, int h, String dataUrl) {
            this.name = name;
            this.w = w;
            this.h = h;
            this.dataUrl = dataUrl;
        }
    }

    private static final int CELL = 256, COLUMNS = 4;

    private LooseCharacter() {}

    /** The biggest of them is no bigger than {@code w} x {@code h}, all shrunk alike: parts keep their proportions. */
    static double fit(List<Pic> pics, double w, double h) {
        double s = 1;
        for (Pic p : pics) s = Math.min(s, Math.min(w / Math.max(1, p.w), h / Math.max(1, p.h)));
        return s;
    }

    /** One picture alone, bigger than a cell, gets a page of this size. */
    static final int ALONE = 512;

    static int cell(List<Pic> pics) {
        return pics.size() == 1 && Math.max(pics.get(0).w, pics.get(0).h) > CELL ? ALONE : CELL;
    }

    public static JSONObject build(String name, List<Pic> pics) throws JSONException {
        Random r = new Random();
        JSONObject doc = new JSONObject();
        JSONArray extras = new JSONArray();
        JSONObject pictures = new JSONObject();
        JSONObject fine = new JSONObject();
        int cell = cell(pics);
        double s = fit(pics, cell, cell);
        int rows = Math.max(1, (pics.size() + COLUMNS - 1) / COLUMNS);
        for (int i = 0; i < pics.size(); i++) {
            Pic p = pics.get(i);
            String imgId = "i" + Integer.toString(r.nextInt(Integer.MAX_VALUE), 36) + i;
            pictures.put(imgId, p.dataUrl);
            int col = i % COLUMNS, row = i / COLUMNS;
            double pw = Math.max(1, Math.round(p.w * s)), ph = Math.max(1, Math.round(p.h * s));      // (its detail is kept: "fine")
            fine.put(imgId, new JSONArray().put(pw).put(ph));
            double x = col * cell + (cell - pw) / 2.0, y = row * cell + (cell - ph) / 2.0;
            extras.put(new JSONObject().put("type", "art").put("id", "a" + i + Integer.toString(r.nextInt(46656), 36))
                    .put("name", p.name).put("x", x).put("y", y).put("img", imgId));
        }
        JSONObject extrasGroup = new JSONObject().put("type", "group").put("id", "extras").put("name", "Extras").put("kids", extras);
        JSONObject root = new JSONObject().put("type", "group").put("id", "root").put("name", name)
                .put("kids", new JSONArray().put(extrasGroup));
        doc.put("format", CharacterFile.CHARACTER).put("name", name).put("w", cell == CELL ? COLUMNS * CELL : cell).put("h", rows * cell)
                .put("root", root).put("triggers", new JSONArray()).put("settings", new JSONObject().put("facing", "front"))
                .put("poses", new JSONArray()).put("palettes", new JSONArray()).put("pictures", pictures).put("fine", fine);
        return doc;
    }
}
