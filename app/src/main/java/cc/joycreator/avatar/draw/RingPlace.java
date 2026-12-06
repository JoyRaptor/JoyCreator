package cc.joycreator.avatar.draw;

import java.util.List;

/** Where the quiet rings go on the glass (item 43, lane O): pure Java, so the JVM checks it (ChangesTest). See {@link RingsGl}. */
public final class RingPlace {
    private RingPlace() {}

    /**
     * Rings {x, y, radius dp} in a drawing space shown at {@code scale} with its origin at {@code ox, oy} (glass pixels) as circles
     * on the glass {x, y, radius px}: the place scales with the view, the radius stays the same size on screen (as the view's
     * {@code radius * dp / s} under a {@code scale(s)} canvas).
     */
    public static float[] place(List<float[]> rings, float scale, float ox, float oy, float density) {
        if (rings == null) return new float[0];
        float[] out = new float[rings.size() * 3];
        int n = 0;
        for (float[] q : rings) {
            if (q == null || q.length < 3) continue;
            out[n++] = ox + q[0] * scale;
            out[n++] = oy + q[1] * scale;
            out[n++] = q[2] * density;
        }
        return n == out.length ? out : java.util.Arrays.copyOf(out, n);
    }

}
