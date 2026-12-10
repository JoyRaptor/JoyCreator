package cc.joycreator.avatar.intake;

import cc.joycreator.avatar.ui.RoomEdit;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.Random;

/**
 * AVA-k, "Edit in JoyBrush": one part's picture goes out to JoyBrush and the painted one comes back. Pure Java (tested on the PC).
 *
 * <p>Out: {@link #token} names the character file, the part and its picture; JoyBrush hands the token back unchanged
 * (the contract with JoyBrush's {@code PartReturn}: extras {@link #EXTRA_RECEIVER}, {@link #EXTRA_TOKEN}, {@link #EXTRA_LABEL} out,
 * {@link #EXTRA_PNG} and the token back). Back: {@link #check} refuses a picture that cannot be a part (not a PNG, too big, nothing
 * see-through, empty, another shape), and {@link #apply} puts it in as the part's picture under a NEW picture id, so the room's one
 * undo step (which keeps the tree, not the pictures) brings the old drawing back. The part keeps the size it took up in the character.</p>
 */
public final class PartReturnSwap {
    public static final String EXTRA_RECEIVER = "joybrush_return_receiver";
    public static final String EXTRA_TOKEN = "joybrush_return_token";
    public static final String EXTRA_LABEL = "joybrush_return_label";
    public static final String EXTRA_PNG = "joybrush_return_png";
    public static final String RECEIVER = "cc.joycreator.avatar.intake.JoyBrushPartReturnActivity";
    public static final String LABEL = "Avatar";

    /** The room's own extras when the receiver reopens it: the validated copy of the PNG, and the token. */
    public static final String EXTRA_ROOM_PNG = "avatar_room_part_png";
    public static final String EXTRA_ROOM_TOKEN = "avatar_room_part_token";

    /** The longest side a returned picture may have (a part is never this big; a phone would struggle to keep it). */
    public static final int MAX_SIDE = 4096;
    /** How far the returned picture's shape may differ from the part's (a page of the drawing is not always exact). */
    public static final double SHAPE_SLACK = 0.03;

    public enum Problem { NONE, NO_PART, PART_CHANGED, NO_OLD_PICTURE, UNREADABLE, TOO_BIG, NO_ALPHA, BLANK, SHAPE }

    /** Turns bytes into base64 text and back (android.util.Base64 on the phone, java.util.Base64 on the PC). */
    public interface Codec {
        String encode(byte[] bytes);

        byte[] decode(String text);
    }

    private PartReturnSwap() {}

    // ── the token ────────────────────────────────────────────────────────────────────────────────

    /** What JoyBrush hands back: where the character file is, which part, and which of its pictures went out. */
    public static final class Token {
        public final String character, part, img;

        public Token(String character, String part, String img) {
            this.character = character;
            this.part = part;
            this.img = img;
        }
    }

    public static String token(String character, String part, String img) {
        try {
            return new JSONObject().put("c", character).put("p", part).put("i", img).toString();
        } catch (JSONException e) {
            throw new IllegalArgumentException(e);
        }
    }

    /** The token read back, or null when it is not one of ours (empty, mangled, a piece missing). */
    public static Token parse(String text) {
        if (text == null || text.isEmpty()) return null;
        try {
            JSONObject o = new JSONObject(text);
            String c = o.optString("c", ""), p = o.optString("p", ""), i = o.optString("i", "");
            return c.isEmpty() || p.isEmpty() || i.isEmpty() ? null : new Token(c, p, i);
        } catch (JSONException e) {
            return null;
        }
    }

    // ── which picture a part is ──────────────────────────────────────────────────────────────────

    /** The node with this id anywhere under {@code n}, or null. */
    public static JSONObject find(JSONObject n, String id) {
        if (n == null) return null;
        if (id.equals(n.optString("id", null))) return n;
        JSONArray kids = n.optJSONArray("kids");
        if (kids != null) {
            for (int i = 0; i < kids.length(); i++) {
                JSONObject hit = find(kids.optJSONObject(i), id);
                if (hit != null) return hit;
            }
        }
        return null;
    }

    /**
     * The art node whose picture is this part's: the part itself when it is a drawing, or the first drawing in a set (the one on
     * show at rest). Null when the part holds no drawing.
     */
    public static JSONObject artOf(JSONObject part) {
        if (part == null) return null;
        if ("art".equals(part.optString("type", "")) && !part.optString("img", "").isEmpty()) return part;
        JSONArray kids = part.optJSONArray("kids");
        if (kids != null) {
            for (int i = 0; i < kids.length(); i++) {
                JSONObject k = kids.optJSONObject(i);
                if (k != null && !"mirror".equals(k.optString("type", ""))) {
                    JSONObject a = artOf(k);
                    if (a != null) return a;
                }
            }
        }
        return null;
    }

    /** The picture id a part shows, or null. */
    public static String imgOf(JSONObject doc, String partId) {
        JSONObject a = artOf(find(doc.optJSONObject("root"), partId));
        return a == null ? null : a.optString("img", null);
    }

    /** The picture's bytes when it is kept in the file as a data URL; null for a path or a missing picture. */
    public static byte[] pictureBytes(JSONObject doc, String img, Codec codec) {
        JSONObject pics = doc.optJSONObject("pictures");
        String u = pics == null ? null : pics.optString(img, null);
        int comma = u == null || !u.startsWith("data:") ? -1 : u.indexOf(',');
        if (comma < 0) return null;
        try {
            return codec.decode(u.substring(comma + 1));
        } catch (RuntimeException e) {
            return null;
        }
    }

    /** The size the part's picture takes up in the character: the file's "fine" entry, else the picture's own pixels. Null when unknown. */
    public static int[] workingSize(JSONObject doc, String img, Codec codec) {
        JSONObject fine = doc.optJSONObject("fine");
        JSONArray f = fine == null ? null : fine.optJSONArray(img);
        if (f != null && f.optInt(0) > 0 && f.optInt(1) > 0) return new int[]{f.optInt(0), f.optInt(1)};
        byte[] old = pictureBytes(doc, img, codec);
        return old == null ? null : PngPeek.size(old);
    }

    // ── going out ────────────────────────────────────────────────────────────────────────────────

    /** The bytes of the PNG to hand JoyBrush for this part, or null (no drawing, or kept as a path). */
    public static byte[] outgoing(JSONObject doc, String partId, Codec codec) {
        String img = imgOf(doc, partId);
        return img == null ? null : pictureBytes(doc, img, codec);
    }

    // ── coming back ──────────────────────────────────────────────────────────────────────────────

    /** Whether this PNG can be the part's picture, given the size the part's picture takes up ({@code old}, null = unknown). */
    public static Problem check(byte[] png, int[] old) {
        PngPeek.Info in = PngPeek.read(png, MAX_SIDE);
        switch (in.status) {
            case NOT_PNG: case CORRUPT: case UNSUPPORTED: return Problem.UNREADABLE;
            case TOO_BIG: return Problem.TOO_BIG;
            default: break;
        }
        if (!in.hasAlpha) return Problem.NO_ALPHA;
        if (in.visible < Math.max(1L, (long) in.w * in.h / 2000)) return Problem.BLANK;
        if (old != null && old[0] > 0 && old[1] > 0) {
            double was = (double) old[0] / old[1], now = (double) in.w / in.h;
            if (Math.abs(now - was) / was > SHAPE_SLACK) return Problem.SHAPE;
        }
        return Problem.NONE;
    }

    /**
     * Puts the returned picture in as the part's own, on the live JSON (call it inside one {@code RoomEdit.apply}). Nothing is
     * changed unless the answer is NONE. The part must still show the picture that went out ({@code token.img}).
     */
    public static Problem apply(JSONObject doc, Token token, byte[] png, Codec codec, Random random) throws JSONException {
        JSONObject art = artOf(find(doc.optJSONObject("root"), token.part));
        if (art == null) return Problem.NO_PART;
        String img = art.optString("img", "");
        if (!img.equals(token.img)) return Problem.PART_CHANGED;
        int[] old = workingSize(doc, img, codec);
        if (old == null) return Problem.NO_OLD_PICTURE;
        Problem p = check(png, old);
        if (p != Problem.NONE) return p;
        int[] now = PngPeek.size(png);
        JSONObject pics = doc.optJSONObject("pictures");
        if (pics == null) doc.put("pictures", pics = new JSONObject());
        String fresh;
        do {
            fresh = "i" + Integer.toString(random.nextInt(Integer.MAX_VALUE), 36) + "r";
        } while (pics.has(fresh));
        pics.put(fresh, "data:image/png;base64," + codec.encode(png));
        art.put("img", fresh);
        if (now[0] != old[0] || now[1] != old[1]) {                       // painted finer or coarser: it still takes up the room it did
            JSONObject fine = doc.optJSONObject("fine");
            if (fine == null) doc.put("fine", fine = new JSONObject());
            fine.put(fresh, new JSONArray().put(old[0]).put(old[1]));
        }
        return Problem.NONE;
    }

    /** The room's way in: the whole swap as ONE named undo step (a refused picture leaves no step). Returns what was found. */
    public static Problem applyStep(RoomEdit edit, String stepName, Token token, byte[] png, Codec codec, Random random) {
        final Problem[] said = {Problem.NONE};
        edit.apply(stepName, d -> {
            said[0] = apply(d.json, token, png, codec, random);
            if (said[0] != Problem.NONE) throw new JSONException(said[0].name());
        });
        return said[0];
    }
}
