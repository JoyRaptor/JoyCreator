package cc.joycreator.avatar.solve;

import org.json.JSONObject;

/**
 * Mesh detail (P050): how fine the bending mesh of a character is. The pilot's drawing meshes are 16 px cells (9 px for a limb, a
 * pinned part or a ball wrap), capped at 20 (46) cells a side. A character may choose coarser (lighter on a slow phone, a little
 * stiffer in a hard bend) or finer (smoother bends, more to draw). It is the character's own setting, {@code settings.meshDetail},
 * so the room, Studio and an export all draw the same mesh; absent or unrecognised means {@link #STANDARD}, which is the pilot's own
 * numbers exactly (the golden parity checks run on it).
 */
public final class MeshDetail {
    public static final String COARSE = "coarse", STANDARD = "standard", FINE = "fine";
    /** In the order the room shows them. */
    public static final String[] ALL = {COARSE, STANDARD, FINE};
    public static final String KEY = "meshDetail";

    private MeshDetail() {}

    /** The detail a character asks for: its setting, else standard. */
    public static String of(JSONObject character) {
        JSONObject st = character == null ? null : character.optJSONObject("settings");
        return normal(st == null ? null : st.optString(KEY, null));
    }

    /** One of {@link #ALL}; anything else (null, a typo from a hand edit) is standard. */
    public static String normal(String d) {
        for (String k : ALL) if (k.equals(d)) return k;
        return STANDARD;
    }

    /**
     * Cells across and down for a drawing {@code iw} x {@code ih} px. {@code dense} is the pilot's: 0 a still drawing (one cell, whatever
     * the detail), 1 a drawing that bends, 2 a limb, a pinned part or a wrapped one.
     */
    public static int[] cells(int iw, int ih, int dense, String detail) {
        if (dense == 0) return new int[] {1, 1};
        String d = normal(detail);
        double cellPx = (dense == 2 ? 9 : 16) * (COARSE.equals(d) ? 1.7 : FINE.equals(d) ? 0.65 : 1);
        double cap = (dense == 2 ? 46 : 20) * (COARSE.equals(d) ? 0.6 : FINE.equals(d) ? 1.5 : 1);
        return new int[] {(int) Limbs.clamp(Math.round(iw / cellPx), 3, cap), (int) Limbs.clamp(Math.round(ih / cellPx), 3, cap)};
    }
}
