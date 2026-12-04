import android.graphics.RectF;

import com.fadcam.ui.faditor.overlay.PreviewHandlesOverlay;
import com.fadcam.ui.faditor.transform.AffineTransformHost;
import com.fadcam.ui.faditor.transform.TransformQuad;

/**
 * Owner 10-15: "the sprite warp net looks detached from the sprite". The handle box (and so the
 * bend net, which is projected through it) has to sit where the picture is DRAWN. Every renderer
 * draws a sprite as: rotate about the centre, then mirror about the centre, then the corner pin,
 * then the bend. The affine host left the mirror out, so on a flipped sprite or title the net was
 * the mirror image of the picture. The real AffineTransformHost is under test.
 */
public class FlippedHandlesTest {
    static int fails = 0;

    static void check(boolean ok, String name) {
        System.out.println((ok ? "PASS  " : "FAIL  ") + name);
        if (!ok) fails++;
    }

    static final class Sprite implements PreviewHandlesOverlay.Target, AffineTransformHost.PinChannel {
        float cx = 0.4f, cy = 0.55f, size = 0.3f, rot = 0f;
        boolean flipH, flipV;
        final float[] pin = new float[8];
        final RectF video = new RectF(0, 0, 1000, 800);
        static final float ASPECT = 1.5f;

        @Override public boolean frame(long t, RectF r) {
            float h = size * video.height(), w = h * ASPECT;
            float x = cx * video.width(), y = cy * video.height();
            r.set(x - w / 2, y - h / 2, x + w / 2, y + h / 2);
            return true;
        }
        @Override public float rotationDeg(long t) { return rot; }
        @Override public float centerX(long t) { return cx; }
        @Override public float centerY(long t) { return cy; }
        @Override public float sizeFraction(long t) { return size; }
        @Override public RectF videoRect() { return video; }
        @Override public void beginGesture() { }
        @Override public void moveTo(float x, float y, long t) { cx = x; cy = y; }
        @Override public void scaleTo(float s, long t) { size = s; }
        @Override public void rotateTo(float d, long t) { rot = d; }
        @Override public void commit(String what) { }

        @Override public void readPins(long t, float[] out) { System.arraycopy(pin, 0, out, 0, 8); }
        @Override public boolean writePins(float[] p, long t) { System.arraycopy(p, 0, pin, 0, 8); return true; }
        // No @Override: so this file also compiles against the host as it was before the fix.
        public boolean mirrored() { return flipH || flipV; }
        public float mirrorSignX() { return flipH ? -1f : 1f; }
        public float mirrorSignY() { return flipV ? -1f : 1f; }

        /** Where the renderers put the picture's own corners: the canvas stack, written out. */
        float[] drawnCorners() {
            RectF r = new RectF();
            frame(0, r);
            float[] xs = {r.left, r.right, r.right, r.left}, ys = {r.top, r.top, r.bottom, r.bottom};
            float mx = r.centerX(), my = r.centerY();
            double a = Math.toRadians(rot);
            float c = (float) Math.cos(a), s = (float) Math.sin(a);
            float[] out = new float[8];
            for (int i = 0; i < 4; i++) {
                float x = xs[i] + pin[i * 2] * r.width() - mx;        // corner pin (innermost)
                float y = ys[i] + pin[i * 2 + 1] * r.height() - my;
                x *= mirrorSignX();                                    // then the mirror
                y *= mirrorSignY();
                out[i * 2] = mx + x * c - y * s;                       // then the rotation
                out[i * 2 + 1] = my + x * s + y * c;
            }
            return out;
        }
    }

    static AffineTransformHost host(Sprite s) {
        return new AffineTransformHost(s, () -> 0L, () -> { }, 0.01f, () -> { }, s);
    }

    static float worst(float[] a, float[] b) {
        float m = 0;
        for (int i = 0; i < 8; i++) m = Math.max(m, Math.abs(a[i] - b[i]));
        return m;
    }

    public static void main(String[] args) {
        boolean[][] flips = {{false, false}, {true, false}, {false, true}, {true, true}};
        for (boolean[] f : flips) {
            String tag = (f[0] ? "H" : "-") + (f[1] ? "V" : "-");
            Sprite s = new Sprite();
            s.flipH = f[0];
            s.flipV = f[1];
            s.rot = 25f;
            AffineTransformHost h = host(s);
            float[] q = new float[8];

            h.readQuad(q);
            check(worst(q, s.drawnCorners()) < 0.01f, tag + " plain: handle corners sit on the drawn corners");

            // A plain move through writeQuad must move it and change nothing else (no half-turn).
            h.beginGesture();
            float[] moved = q.clone();
            for (int i = 0; i < 4; i++) { moved[i * 2] += 40; moved[i * 2 + 1] += 16; }
            boolean ok = h.writeQuad(moved);
            check(ok && Math.abs(TransformQuad.norm180(s.rot - 25f)) < 0.05f
                            && Math.abs(s.size - 0.3f) < 0.001f
                            && Math.abs(s.cx - 0.44f) < 0.001f && Math.abs(s.cy - 0.57f) < 0.001f,
                    tag + " move: position moves, turn and size stay (rot=" + s.rot + ")");
            h.readQuad(q);
            check(worst(q, moved) < 0.1f, tag + " move: no snap on release");

            // Pull each corner out in turn: it must be accepted, and the handle must stay under the finger.
            String[] names = {"top-left", "top-right", "bottom-right", "bottom-left"};
            for (int corner = 0; corner < 4; corner++) {
                Sprite p = new Sprite();
                p.flipH = f[0];
                p.flipV = f[1];
                p.rot = 25f;
                AffineTransformHost ph = host(p);
                ph.beginGesture();
                ph.readQuad(q);
                float[] pulled = q.clone();
                pulled[corner * 2] += corner == 0 || corner == 3 ? -30 : 30;
                pulled[corner * 2 + 1] += corner < 2 ? -22 : 22;
                if (!TransformQuad.isValid(pulled)) {
                    continue;
                }
                ok = ph.writeQuad(pulled);
                ph.readQuad(q);
                check(ok && worst(q, pulled) < 0.1f, tag + " pull " + names[corner]
                        + ": the handle stays under the finger (off by " + worst(q, pulled) + " px)");
                check(Math.abs(p.size - 0.3f) < 0.001f && Math.abs(p.cx - 0.4f) < 0.001f,
                        tag + " pull " + names[corner] + ": stored as a distortion, not a resize or a move");
                check(worst(q, p.drawnCorners()) < 0.01f, tag + " pull " + names[corner]
                        + ": handles still sit on the picture");
            }
        }
        System.out.println(fails == 0 ? "ALL PASS" : fails + " FAILED");
        if (fails != 0) System.exit(1);
    }
}
