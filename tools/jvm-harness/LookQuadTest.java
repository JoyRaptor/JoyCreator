package com.fadcam.ui.faditor.export;

import java.util.Random;

/**
 * LookQuad (VisLab V2): the GPU route's frame-to-look map must invert the Canvas route's
 * placement exactly. Each case places a picture as CompositeExportOverlay does (translate to
 * (px, py), rotate about its centre, clockwise on a y-down canvas), sends look points forward to
 * the frame, and checks the map brings them back. Run: bash tools/jvm-harness/run-lookquad.sh
 */
public final class LookQuadTest {
    public static void main(String[] a) {
        Random rnd = new Random(7);
        int fails = 0, checks = 0;
        int[][] fixed = {{1280, 720, 100, 50, 640, 360, 0}, {1280, 720, 0, 0, 1280, 720, 90},
                {870, 1546, 35, 400, 800, 450, 30}, {1920, 1080, -200, 600, 900, 300, -45}};
        for (int k = 0; k < 204; k++) {
            int outW, outH, px, py, sw, sh;
            float rot;
            if (k < fixed.length) {
                int[] f = fixed[k];
                outW = f[0]; outH = f[1]; px = f[2]; py = f[3]; sw = f[4]; sh = f[5]; rot = f[6];
            } else {
                outW = 200 + rnd.nextInt(1800); outH = 200 + rnd.nextInt(1800);
                sw = 1 + rnd.nextInt(outW); sh = 1 + rnd.nextInt(outH);
                px = rnd.nextInt(outW) - sw / 2; py = rnd.nextInt(outH) - sh / 2;
                rot = rnd.nextFloat() * 720f - 360f;
            }
            float[] m = LookQuad.frameToLook(outW, outH, px, py, sw, sh, rot);
            double r = Math.toRadians(rot), c = Math.cos(r), s = Math.sin(r);
            double cx = px + sw / 2.0, cy = py + sh / 2.0;
            double[][] pts = {{0, 0}, {1, 0}, {0, 1}, {1, 1}, {0.5, 0.5}, {0.25, 0.8}};
            for (double[] p : pts) {
                double qx = px + p[0] * sw - cx, qy = py + p[1] * sh - cy;
                double sx = qx * c - qy * s + cx, sy = qx * s + qy * c + cy;   // Skia rotate, y down
                double u = sx / outW, v = 1 - sy / outH;
                double lu = m[0] * u + m[1] * v + m[2], lv = m[3] * u + m[4] * v + m[5];
                checks++;
                if (Math.abs(lu - p[0]) > 1e-4 || Math.abs(lv - (1 - p[1])) > 1e-4) {
                    fails++;
                    if (fails < 6) System.out.println("FAIL case " + k + " point " + p[0] + "," + p[1]
                            + " -> " + lu + "," + lv);
                }
            }
        }
        System.out.println("LookQuadTest: " + (checks - fails) + "/" + checks + " pass");
        if (fails > 0) System.exit(1);
    }
}
