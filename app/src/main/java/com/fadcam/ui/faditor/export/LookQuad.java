package com.fadcam.ui.faditor.export;

/**
 * Where a visualizer's picture lands in the export frame, as the GPU samples it (V2): the affine
 * map from a frame position (u, v), 0..1 with v UP (GL's frame coordinates), to the position in
 * the look's texture (lu, lv), 0..1 with lv UP (a texture VisLab drew, row 0 at the bottom).
 *
 * <p>It is the inverse of what the Canvas route does in {@link CompositeExportOverlay}: in the
 * canvas's {@code outW x outH} space, y down, the picture is drawn at {@code (px, py)},
 * {@code sw x sh}, after {@code canvas.rotate(rot, px + sw / 2, py + sh / 2)} (clockwise for a
 * positive angle). Pure arithmetic: tested off the phone (tools/jvm-harness/LookQuadTest.java).</p>
 */
final class LookQuad {

    private LookQuad() {}

    /**
     * @return {a, b, c, d, e, f}: lu = a*u + b*v + c, lv = d*u + e*v + f
     */
    static float[] frameToLook(int outW, int outH, int px, int py, int sw, int sh, float rotDeg) {
        double r = Math.toRadians(rotDeg);
        double c = Math.cos(r), s = Math.sin(r);
        double cx = px + sw / 2.0, cy = py + sh / 2.0;
        return new float[]{
                (float) (c * outW / sw), (float) (-s * outH / sw),
                (float) ((sw / 2.0 - c * cx + s * (outH - cy)) / sw),
                (float) (s * outW / sh), (float) (c * outH / sh),
                (float) (1.0 - (sh / 2.0 + s * cx + c * (outH - cy)) / sh)
        };
    }
}
