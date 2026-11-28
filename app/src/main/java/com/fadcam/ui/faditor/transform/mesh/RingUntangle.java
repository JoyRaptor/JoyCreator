package com.fadcam.ui.faditor.transform.mesh;

/**
 * Cuts the small loops out of a traced outline that crosses itself, so ear clipping can mesh it.
 *
 * <p>ANI-1 (Note 9, 2026-11-28): a figure drawn as pieces that touch (arms, body, legs) traces to
 * one outline, and where the grown outlines of two pieces meet, the simplified ring crosses itself
 * in little bow-tie loops. Ear clipping assumes a simple polygon: on a crossing ring it runs out of
 * ears, stops, and keeps a partial mesh. The owner's figure kept 44% of its area; the head, body
 * and legs had almost no triangles and the first pose dragged slivers across them.
 *
 * <p>Each crossing splits the ring into two loops at the crossing point. The loop with the smaller
 * area is the knot and is dropped; the crossing point joins the two ends of the larger one. Repeat
 * until no two edges cross. The loops are a few pixels wide, so the outline loses nothing visible.
 *
 * <p>Runs when a topology is built, never per frame. No Android imports.
 */
final class RingUntangle {

    private RingUntangle() { }

    /** The ring with every self-crossing cut out; the same array when it had none. */
    static float[] untangle(float[] ring) {
        if (ring == null) return null;
        float[] r = ring;
        int passes = r.length / 2;           // each pass removes at least one vertex
        while (passes-- > 0) {
            float[] next = cutFirstCrossing(r);
            if (next == null) return r;
            r = next;
            if (r.length < 6) return r;
        }
        return r;
    }

    /** Null when no two non-adjacent edges cross; otherwise the ring with one loop removed. */
    private static float[] cutFirstCrossing(float[] r) {
        int n = r.length / 2;
        for (int i = 0; i < n; i++) {
            int i1 = (i + 1) % n;
            for (int j = i + 2; j < n; j++) {
                if (i == 0 && j == n - 1) continue;        // adjacent across the wrap
                int j1 = (j + 1) % n;
                float ax = r[i * 2], ay = r[i * 2 + 1], bx = r[i1 * 2], by = r[i1 * 2 + 1];
                float cx = r[j * 2], cy = r[j * 2 + 1], dx = r[j1 * 2], dy = r[j1 * 2 + 1];
                float d1 = side(cx, cy, dx, dy, ax, ay), d2 = side(cx, cy, dx, dy, bx, by);
                float d3 = side(ax, ay, bx, by, cx, cy), d4 = side(ax, ay, bx, by, dx, dy);
                if (!((d1 > 0 && d2 < 0) || (d1 < 0 && d2 > 0))) continue;
                if (!((d3 > 0 && d4 < 0) || (d3 < 0 && d4 > 0))) continue;
                float t = d1 / (d1 - d2);
                float px = ax + (bx - ax) * t, py = ay + (by - ay) * t;

                // Loop A: the crossing point, then vertices i+1..j. Loop B: the crossing point,
                // then j+1..n-1 and 0..i. Keep the one that encloses more.
                float[] a = new float[(j - i + 1) * 2];
                a[0] = px; a[1] = py;
                System.arraycopy(r, (i + 1) * 2, a, 2, (j - i) * 2);
                float[] b = new float[(n - (j - i) + 1) * 2];
                b[0] = px; b[1] = py;
                int at = 2;
                for (int k = j + 1; k < n; k++) { b[at++] = r[k * 2]; b[at++] = r[k * 2 + 1]; }
                for (int k = 0; k <= i; k++) { b[at++] = r[k * 2]; b[at++] = r[k * 2 + 1]; }
                return Math.abs(AlphaContour.signedArea2(a)) > Math.abs(AlphaContour.signedArea2(b))
                        ? a : b;
            }
        }
        return null;
    }

    private static float side(float ax, float ay, float bx, float by, float px, float py) {
        return (bx - ax) * (py - ay) - (by - ay) * (px - ax);
    }
}
