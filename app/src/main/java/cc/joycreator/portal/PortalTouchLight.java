package cc.joycreator.portal;

import android.graphics.Bitmap;
import android.graphics.BitmapShader;
import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.ComposeShader;
import android.graphics.LinearGradient;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.PorterDuff;
import android.graphics.RadialGradient;
import android.graphics.Shader;
import android.graphics.drawable.Drawable;
import android.os.SystemClock;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;

/**
 * What lights up under a finger, and what happens when it lifts: TOUCH and LETGO of portal/ui/kit.js, drawn natively, with the
 * strength, reach, speed and colors he set. It lies over the page (its overlay) and takes no touch. All sizes are in dp.
 */
final class PortalTouchLight extends Drawable {
    private static final long FADE_MS = 420;

    /** One finger: where it is, where it was, and since when. */
    private static final class Finger {
        float x, y;
        final long from = SystemClock.uptimeMillis();
        long end;
        /** What it holds: the middle of its key. */
        float tieX = Float.NaN, tieY;
        final List<float[]> trail = new ArrayList<>(), rings = new ArrayList<>();

        void at(float x, float y) {
            float t = SystemClock.uptimeMillis() - from;
            this.x = x;
            this.y = y;
            trail.add(new float[]{x, y, t});
            if (trail.size() > 70) trail.remove(0);
            float[] r = rings.isEmpty() ? null : rings.get(rings.size() - 1);
            if (r == null || Math.hypot(x - r[0], y - r[1]) > 34 || t - r[2] > 380) {
                rings.add(new float[]{x, y, t});
                if (rings.size() > 8) rings.remove(0);
            }
        }
    }

    /** Light on its way from the key that was let go to what it changed. */
    private static final class Pulse {
        final float[] a, b;
        final long from = SystemClock.uptimeMillis() + 30;
        final float lasts;

        Pulse(float[] a, float[] b, float lasts) {
            this.a = a;
            this.b = b;
            this.lasts = lasts;
        }
    }

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final Path path = new Path();
    private final Matrix size = new Matrix();
    private final float dp;
    private final boolean still;
    private final PortalLook look;
    private final int[] c3;
    @Nullable private final Bitmap wall;
    private final List<Finger> gone = new ArrayList<>();
    private final List<Pulse> pulses = new ArrayList<>();
    @Nullable private Finger finger;

    // the same maze of traces as on the pages, made once for a size of page
    private static List<float[]> maze;
    private static List<Path> mazeLines;
    private static int mazeW, mazeH;

    PortalTouchLight(PortalLook look, float dp, boolean still, @Nullable Bitmap wall) {
        this.look = look;
        this.dp = dp;
        this.still = still;
        this.wall = wall;
        c3 = look.colors;
        paint.setStrokeJoin(Paint.Join.ROUND);
    }

    void down(float x, float y, float tieX, float tieY) {
        lift();
        finger = new Finger();
        finger.tieX = tieX / dp;
        finger.tieY = tieY / dp;
        finger.at(x / dp, y / dp);
        invalidateSelf();
    }

    void move(float x, float y) {
        if (finger != null) finger.at(x / dp, y / dp);
        invalidateSelf();
    }

    void lift() {
        if (finger == null) return;
        finger.end = SystemClock.uptimeMillis();
        gone.add(finger);
        finger = null;
        invalidateSelf();
    }

    /** That counted: from where the finger was, or from the key itself, to what it changed. */
    void counts(float keyX, float keyY, float toX, float toY) {
        if (still || look.letgo.equals("fade") || look.letgo.equals("flash")) return;
        Finger f = finger != null ? finger : gone.isEmpty() ? null : gone.get(gone.size() - 1);
        float[] a = f == null ? new float[]{keyX / dp, keyY / dp} : new float[]{f.x, f.y}, b = {toX / dp, toY / dp};
        pulses.add(new Pulse(a, b, Math.hypot(b[0] - a[0], b[1] - a[1]) < 40 ? 160 : PortalLook.mix(1200, 240, look.speed)));
        invalidateSelf();
    }

    /** Whether there is more to draw after this picture. */
    boolean busy() {
        return !gone.isEmpty() || !pulses.isEmpty() || finger != null && (!still || SystemClock.uptimeMillis() - finger.from < 120);
    }

    /** The keys' outlines on the page, in pixels: over them the light is faint, so that it does not hide what they say. */
    final android.graphics.Path keys = new android.graphics.Path();
    private final android.graphics.RectF over = new android.graphics.RectF();

    @SuppressWarnings("deprecation")
    @Override public void draw(@NonNull Canvas c) {
        if (keys.isEmpty()) {
            shine(c);
            return;
        }
        c.save();
        if (android.os.Build.VERSION.SDK_INT >= 26) c.clipOutPath(keys);
        else c.clipPath(keys, android.graphics.Region.Op.DIFFERENCE);
        shine(c);
        c.restore();
        keys.computeBounds(over, false);
        int all = c.save();
        c.clipPath(keys);
        c.saveLayerAlpha(over, 80);
        shine(c);
        c.restoreToCount(all);
    }

    private void shine(Canvas c) {
        long now = SystemClock.uptimeMillis();
        c.save();
        c.scale(dp, dp);
        if (finger != null) touch(c, finger, Math.min(1, (now - finger.from) / 110f + .25f), now);
        for (Iterator<Finger> i = gone.iterator(); i.hasNext(); ) {
            Finger f = i.next();
            float k = 1 - (now - f.end) / (float) FADE_MS;
            if (k <= 0) i.remove();
            else touch(c, f, k * k, now);
        }
        for (Iterator<Pulse> i = pulses.iterator(); i.hasNext(); ) {
            Pulse p = i.next();
            float u = (now - p.from) / p.lasts;
            if (u >= 1) i.remove();
            else if (u > 0) letGo(c, p.a, p.b, look.letgo.equals("pop") ? u : u * u * (1.6f - .6f * u));
        }
        c.restore();
        paint.setShader(null);
    }

    // ---------------------------------------------------------------- under the finger

    private void touch(Canvas c, Finger f, float k, long now) {
        float a = k * look.strength * 1.2f, r = PortalLook.mix(60, 190, look.reach), t = now - f.from;
        switch (look.touch) {
            case "connect":
                tie(c, f, a);
                core(c, f, a * .9f, 1);
                break;
            case "halo":
                glow(c, f.x, f.y, r * 1.15f, c3[2], .3f * a);
                glow(c, f.x, f.y, r * .75f, c3[1], .42f * a);
                glow(c, f.x, f.y, r * .38f, c3[0], .72f * a);
                glow(c, f.x, f.y, 12, 0xFFFFFFFF, a);
                break;
            case "rings":
                for (float[] g : f.rings) {
                    float u = (t - g[2]) / 1000;
                    if (u >= 0 && u <= 1) {
                        ring(c, g[0], g[1], 8 + r * (1 - (1 - u) * (1 - u)), 2.4f * (1 - u) + .4f, c3[u < .35f ? 0 : u < .7f ? 1 : 2], a * (1 - u));
                    }
                }
                core(c, f, a * .85f, .8f);
                break;
            case "comet":
                comet(c, f, a, t);
                core(c, f, a * .9f, 1);
                break;
            case "dots":
                dots(c, f, a);
                break;
            case "wall":
                wall(c, f, PortalLook.mix(70, 210, look.reach), a);
                core(c, f, a * .7f, .9f);
                break;
            default:
                circuit(c, f, r, a, still ? 0 : now);
                core(c, f, a * .85f, .9f);
        }
    }

    private void core(Canvas c, Finger f, float a, float s) {
        glow(c, f.x, f.y, 46 * s, c3[1], .4f * a);
        glow(c, f.x, f.y, 24 * s, c3[0], .75f * a);
        glow(c, f.x, f.y, 9 * s, 0xFFFFFFFF, a);
    }

    /** His colors around the finger, white in its middle and nothing at the reach. */
    private Shader around(Finger f, float r) {
        return new RadialGradient(f.x, f.y, r, new int[]{0xFFFFFFFF, c3[0], see(c3[1], .72f), see(c3[2], .26f), see(c3[2], 0)},
                new float[]{0, .16f, .45f, .75f, 1}, Shader.TileMode.CLAMP);
    }

    private void circuit(Canvas c, Finger f, float r, float a, long now) {
        maze(Math.max(1, Math.round(getBounds().width() / dp)), Math.max(1, Math.round(getBounds().height() / dp)));
        Shader g = around(f, r);
        paint.setStrokeCap(Paint.Cap.ROUND);
        for (int i = 0; i < maze.size(); i++) {
            float[] p = maze.get(i);
            float left = Float.MAX_VALUE, top = Float.MAX_VALUE, right = -1, bottom = -1;
            for (int j = 0; j < p.length; j += 2) {
                left = Math.min(left, p[j]);
                right = Math.max(right, p[j]);
                top = Math.min(top, p[j + 1]);
                bottom = Math.max(bottom, p[j + 1]);
            }
            if (left > f.x + r || right < f.x - r || top > f.y + r || bottom < f.y - r) continue;
            trace(c, paint, g, a, i);
        }
        paint.setShader(null);
        // and light that runs along those that begin near the finger
        for (int i = 0, n = 0; i < maze.size() && n < 14; i++) {
            float[] p = maze.get(i);
            float d = (float) Math.hypot(p[0] - f.x, p[1] - f.y), l = length(p);
            if (d > r * .72f || l < 30) continue;
            n++;
            float z = (float) ((now / 1100.0 + i * .377) % 1) * (l + 30);
            float[] b = along(p, Math.min(l, z)), e = along(p, Math.max(0, z - 14));
            stroke(c, e[0], e[1], b[0], b[1], 2, 0xFFFFFFFF, a * (1 - d / r));
        }
        paint.setStrokeCap(Paint.Cap.BUTT);
    }

    /** One line of the maze, with its ring at the start and its dot at the end. */
    private static void trace(Canvas c, Paint paint, Shader g, float a, int i) {
        float[] p = maze.get(i);
        paint.setShader(g);
        paint.setAlpha(PortalLook.byte_(a));
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(1.05f);
        c.drawPath(mazeLines.get(i), paint);
        c.drawCircle(p[0], p[1], 1.7f, paint);
        paint.setStyle(Paint.Style.FILL);
        c.drawCircle(p[p.length - 2], p[p.length - 1], 1.9f, paint);
    }

    /** All of it, for the background. */
    static void traces(Canvas c, Paint paint, Shader g, float a, int w, int h) {
        maze(w, h);
        for (int i = 0; i < maze.size(); i++) trace(c, paint, g, a, i);
    }

    private void tie(Canvas c, Finger f, float a) {
        if (Float.isNaN(f.tieX)) return;
        float d = (float) Math.hypot(f.tieX - f.x, f.tieY - f.y), far = PortalLook.mix(120, 420, look.reach);
        if (d < 20) return;
        a *= Math.min(1, (d - 20) / 16) * (d > far ? PortalLook.mix(1, .6f, Math.min(1, (d - far) / 160)) : 1);
        traced(route(f.x, f.y, f.tieX, f.tieY), 5, path);
        Shader g = new LinearGradient(f.x, f.y, f.tieX + .01f, f.tieY, c3, null, Shader.TileMode.CLAMP);
        paint.setStrokeCap(Paint.Cap.ROUND);
        look.halo(c, path, g, a);
        paint.setStyle(Paint.Style.STROKE);
        paint.setShader(g);
        paint.setStrokeWidth(1.9f);
        paint.setAlpha(PortalLook.byte_(a));
        c.drawPath(path, paint);
        paint.setShader(null);
        paint.setStrokeCap(Paint.Cap.BUTT);
        disc(c, f.tieX, f.tieY, 6.5f, 0xFFFFFFFF, a);
        ring(c, f.tieX, f.tieY, 6.5f, 1.8f, c3[2], a);
    }

    private void comet(Canvas c, Finger f, float a, float t) {
        float life = PortalLook.mix(180, 760, look.reach);
        for (int pass = 0; pass < 2; pass++) {
            float[] last = null;
            for (float[] q : f.trail) {
                float u = 1 - (t - q[2]) / life;
                if (u > 0 && last != null) {
                    if (pass == 0) stroke(c, last[0], last[1], q[0], q[1], 17 * u + .3f, c3[u > .6f ? 0 : u > .3f ? 1 : 2], .34f * u * a);
                    else stroke(c, last[0], last[1], q[0], q[1], 3.4f * u + .3f, 0xFFFFFFFF, .9f * u * a);
                }
                last = u > 0 ? q : null;
            }
        }
    }

    private void dots(Canvas c, Finger f, float a) {
        float r = PortalLook.mix(50, 160, look.reach), g = 15;
        for (float x = (float) Math.floor((f.x - r) / g) * g; x <= f.x + r; x += g) {
            for (float y = (float) Math.floor((f.y - r) / g) * g; y <= f.y + r; y += g) {
                float n = 1 - (float) Math.hypot(x - f.x, y - f.y) / r;
                if (n > 0) disc(c, x, y, .7f + n * n * 4.6f, n > .82f ? 0xFFFFFFFF : c3[n > .55f ? 0 : n > .28f ? 1 : 2], a * Math.min(1, n * 1.7f));
            }
        }
    }

    private void wall(Canvas c, Finger f, float r, float a) {
        if (wall == null) return;
        BitmapShader lines = new BitmapShader(wall, Shader.TileMode.REPEAT, Shader.TileMode.REPEAT);
        size.setScale(430f / wall.getWidth(), 430f / wall.getHeight());
        size.postTranslate(-60, -40);                    // just where the background has it
        lines.setLocalMatrix(size);
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(0xFF000000);
        paint.setShader(new ComposeShader(lines, around(f, r), PorterDuff.Mode.SRC_IN));
        paint.setAlpha(PortalLook.byte_(a));
        c.drawCircle(f.x, f.y, r, paint);
        paint.setShader(null);
    }

    // ---------------------------------------------------------------- when it lifts: u runs 0 to 1

    private void letGo(Canvas c, float[] a, float[] b, float u) {
        switch (look.letgo) {
            case "drop":
                pop(c, a, Math.min(1, u * 1.6f), .62f);
                runs(c, new float[]{a[0], a[1], b[0], b[1]}, u);
                break;
            case "run":
                pop(c, a, Math.min(1, u * 1.6f), .5f);
                runs(c, route(a[0], a[1], b[0], b[1]), u);
                break;
            case "pop":
                pop(c, a, u, 1.5f);
                break;
            case "cubes":
                for (int i = 0; i < 8; i++) {
                    double t = i * .785 + .3;
                    float v = Math.max(0, Math.min(1, u * 1.25f - i * .03f)), e = v * v;
                    float r = (float) (34 * Math.sin(Math.min(1, v * 2) * Math.PI / 2)) * (1 - Math.max(0, Math.min(1, v * 1.4f - .4f)));
                    if (v > 0 && v < 1) {
                        cube(c, paint, PortalLook.mix(a[0], b[0], e) + (float) Math.cos(t) * r, PortalLook.mix(a[1], b[1], e) + (float) Math.sin(t) * r,
                                3.6f + i % 3, c3[i % 3], 1 - v * .35f);
                    }
                }
                break;
            default:
        }
    }

    private void pop(Canvas c, float[] a, float u, float s) {
        for (int i = 0; i < 2; i++) {
            float d = i * .16f, v = (u - d) / (1 - d);
            if (v > 0 && v < 1) ring(c, a[0], a[1], (14 + 46 * (1 - (1 - v) * (1 - v))) * s, 2.2f * (1 - v) + .3f, c3[i], 1 - v);
        }
    }

    private void runs(Canvas c, float[] p, float u) {
        float l = length(p), h = Math.min(1, u * 1.18f) * l, t = Math.max(0, u * 1.18f - .34f) * l;
        if (h - t < .5f) return;
        for (int i = 0; i < 14; i++) {
            float[] a = along(p, PortalLook.mix(t, h, i / 14f)), b = along(p, PortalLook.mix(t, h, (i + 1) / 14f));
            float k = (i + 1) / 14f;
            stroke(c, a[0], a[1], b[0], b[1], 10, c3[1], .16f * k * k);
            stroke(c, a[0], a[1], b[0], b[1], 5, c3[0], .4f * k * k);
            stroke(c, a[0], a[1], b[0], b[1], 2.2f, 0xFFFFFFFF, k * k);
        }
        float[] e = along(p, h);
        if (u < .85f) glow(c, e[0], e[1], 17, c3[0], .9f);
    }

    static void cube(Canvas c, Paint paint, float x, float y, float s, int h, float a) {
        side(c, paint, x, y, s, PortalInk.mix(h, 0xFFFFFFFF, .45f), a, 0, -.6f, 1, -.1f, 0, .4f, -1, -.1f);
        side(c, paint, x, y, s, h, a, -1, -.1f, 0, .4f, 0, 1, -1, .5f);
        side(c, paint, x, y, s, PortalInk.mix(h, 0xFF1A0F50, .5f), a, 1, -.1f, 0, .4f, 0, 1, 1, .5f);
    }

    private static void side(Canvas c, Paint paint, float x, float y, float s, int color, float a, float... p) {
        Path path = new Path();
        path.moveTo(x + p[0] * s, y + p[1] * s);
        for (int i = 2; i < p.length; i += 2) path.lineTo(x + p[i] * s, y + p[i + 1] * s);
        path.close();
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(color);
        paint.setAlpha(PortalLook.byte_(a));
        c.drawPath(path, paint);
    }

    // ---------------------------------------------------------------- the maze, and lines with bends of 45 degrees

    private static long seed;

    private static double next() {
        seed = seed * 16807 % 2147483647L;
        return seed / 2147483647.0;
    }

    /** `lattice` of kit.js, number for number, so that it is the same maze. */
    static List<float[]> lattice(int w, int h) {
        final float g = 11;
        int nx = (int) Math.ceil(w / g), ny = (int) Math.ceil(h / g);
        int[][] way = {{1, 0}, {1, 1}, {0, 1}, {-1, 1}, {-1, 0}, {-1, -1}, {0, -1}, {1, -1}};
        boolean[] taken = new boolean[nx * ny];
        List<float[]> all = new ArrayList<>();
        seed = 11;
        for (int n = 0; n < nx * ny * .34; n++) {
            int x = (int) (next() * nx), y = (int) (next() * ny);
            if (taken[y * nx + x]) continue;
            int d = (int) (next() * 4) * 2;
            List<int[]> p = new ArrayList<>();
            p.add(new int[]{x, y});
            taken[y * nx + x] = true;
            for (int k = 0, m = 1 + (int) (next() * 4); k < m; k++) {
                boolean moved = false;
                for (int j = 0, l = 2 + (int) (next() * 9); j < l; j++) {
                    int a = x + way[d][0], b = y + way[d][1];
                    if (a < 0 || b < 0 || a >= nx || b >= ny || taken[b * nx + a]) break;
                    x = a;
                    y = b;
                    taken[y * nx + x] = true;
                    moved = true;
                }
                if (!moved) break;
                p.add(new int[]{x, y});
                d = (d + (next() < .5 ? 1 : 7)) % 8;
            }
            if (p.size() < 2) continue;
            float[] out = new float[p.size() * 2];
            for (int i = 0; i < p.size(); i++) {
                out[2 * i] = (p.get(i)[0] + .5f) * g;
                out[2 * i + 1] = (p.get(i)[1] + .5f) * g;
            }
            all.add(out);
        }
        return all;
    }

    private static void maze(int w, int h) {
        if (maze != null && mazeW == w && mazeH == h) return;
        maze = lattice(w, h);
        mazeLines = new ArrayList<>();
        for (float[] p : maze) {
            Path l = new Path();
            traced(p, 3, l);
            mazeLines.add(l);
        }
        mazeW = w;
        mazeH = h;
    }

    static float[] route(float ax, float ay, float bx, float by) {
        float dx = bx - ax, dy = by - ay, x = Math.abs(dx), y = Math.abs(dy), s = dy < 0 ? -1 : 1, q = dx < 0 ? -1 : 1;
        if (y >= x) {
            float m = (y - x) / 2;
            return new float[]{ax, ay, ax, ay + s * m, bx, ay + s * (m + x), bx, by};
        }
        float m = (x - y) / 2;
        return new float[]{ax, ay, ax + q * m, ay, ax + q * (m + y), by, bx, by};
    }

    private static void traced(float[] p, float r, Path out) {
        out.rewind();
        out.moveTo(p[0], p[1]);
        for (int i = 2; i < p.length - 2; i += 2) {
            float ax = p[i - 2] - p[i], ay = p[i - 1] - p[i + 1], bx = p[i + 2] - p[i], by = p[i + 3] - p[i + 1];
            float a = (float) Math.hypot(ax, ay), b = (float) Math.hypot(bx, by), d = Math.min(r * .42f, Math.min(a, b) / 2);
            if (a < .01f || b < .01f) continue;
            out.lineTo(p[i] + ax / a * d, p[i + 1] + ay / a * d);
            out.quadTo(p[i], p[i + 1], p[i] + bx / b * d, p[i + 1] + by / b * d);
        }
        out.lineTo(p[p.length - 2], p[p.length - 1]);
    }

    static float length(float[] p) {
        float l = 0;
        for (int i = 2; i < p.length; i += 2) l += (float) Math.hypot(p[i] - p[i - 2], p[i + 1] - p[i - 1]);
        return l;
    }

    static float[] along(float[] p, float d) {
        for (int i = 2; i < p.length; i += 2) {
            float l = (float) Math.hypot(p[i] - p[i - 2], p[i + 1] - p[i - 1]);
            if (d <= l || i == p.length - 2) {
                float t = l > 0 ? Math.max(0, Math.min(1, d / l)) : 0;
                return new float[]{PortalLook.mix(p[i - 2], p[i], t), PortalLook.mix(p[i - 1], p[i + 1], t)};
            }
            d -= l;
        }
        return new float[]{p[0], p[1]};
    }

    // ---------------------------------------------------------------- small things

    private static int see(int color, float a) {
        return color & 0xFFFFFF | PortalLook.byte_(a) << 24;
    }

    /** A soft light: strong in the middle and gone at r, as glowAt of kit.js. */
    private void glow(Canvas c, float x, float y, float r, int color, float a) {
        if (a <= .004f || r <= 0) return;
        int[] stops = new int[11];
        for (int i = 0; i < 11; i++) stops[i] = see(color, (float) Math.pow(Math.max(0, Math.cos(i / 10.0 * Math.PI / 2)), 2.2));
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(0xFF000000);
        paint.setShader(new RadialGradient(x, y, r, stops, null, Shader.TileMode.CLAMP));
        paint.setAlpha(PortalLook.byte_(a));
        c.drawCircle(x, y, r, paint);
        paint.setShader(null);
    }

    private void disc(Canvas c, float x, float y, float r, int color, float a) {
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(color);
        paint.setAlpha(PortalLook.byte_(a));
        c.drawCircle(x, y, r, paint);
    }

    private void ring(Canvas c, float x, float y, float r, float wide, int color, float a) {
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(wide);
        paint.setColor(color);
        paint.setAlpha(PortalLook.byte_(a));
        c.drawCircle(x, y, r, paint);
    }

    private void stroke(Canvas c, float ax, float ay, float bx, float by, float wide, int color, float a) {
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(wide);
        paint.setColor(color);
        paint.setAlpha(PortalLook.byte_(a));
        c.drawLine(ax, ay, bx, by, paint);
    }

    @Override public void setAlpha(int alpha) { }

    @Override public void setColorFilter(@Nullable ColorFilter f) { }

    @Override public int getOpacity() {
        return PixelFormat.TRANSLUCENT;
    }
}
