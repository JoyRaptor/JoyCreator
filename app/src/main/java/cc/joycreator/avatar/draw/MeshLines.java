package cc.joycreator.avatar.draw;

import java.util.List;
import java.util.Set;

import cc.joycreator.avatar.solve.Item;

/** The bend mesh's lines (AVA-p), for {@link MeshGl}: pure Java, so the rule is checked on the PC (MeshLinesTest). */
public final class MeshLines {
    private MeshLines() {}

    /**
     * The mesh's lines in drawing space, two points a line ({x0, y0, x1, y1, ...}): three a triangle. {@code only} = the drawings to
     * show (the part in hand while building), null = every bending drawing.
     */
    public static float[] edges(List<Item> items, Set<String> only) {
        int n = 0;
        for (Item it : items) if (shows(it, only)) n += it.idx.length / 3 * 3;
        float[] out = new float[n * 4];
        int k = 0;
        for (Item it : items) {
            if (!shows(it, only)) continue;
            for (int t = 0; t + 2 < it.idx.length; t += 3) {
                int a = it.idx[t] * 2, b = it.idx[t + 1] * 2, c = it.idx[t + 2] * 2;
                k = line(out, k, it.v, a, b);
                k = line(out, k, it.v, b, c);
                k = line(out, k, it.v, c, a);
            }
        }
        return out;
    }

    private static boolean shows(Item it, Set<String> only) {
        return !it.ghost && it.nx >= 2 && it.idx != null && it.v != null && (only == null || only.contains(it.id));
    }

    private static int line(float[] out, int k, float[] v, int a, int b) {
        out[k++] = v[a];
        out[k++] = v[a + 1];
        out[k++] = v[b];
        out[k++] = v[b + 1];
        return k;
    }

}
