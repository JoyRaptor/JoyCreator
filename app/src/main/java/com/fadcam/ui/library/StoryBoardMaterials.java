package com.fadcam.ui.library;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.BitmapShader;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffXfermode;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import android.view.View;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.io.File;
import java.io.FileOutputStream;
import java.nio.ByteBuffer;
import java.util.Collections;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * FLD-d3 (owner 12-25: "actual materials"): what the Story Board's pinboard is made of. Everything is drawn by us in
 * code, once, and kept as pictures to be shared by every card: the cork, the wood of the frame, paper grain, the crepe
 * of masking tape (four tiles that repeat), and the pieces (a sheet of photo paper with its shadow, a sticky note with
 * its curled corner, five pieces of tape, a binder clip, push pins, the film's base with its holes, a tape splice).
 * A card on the screen then costs a few picture draws: no blur, no filter and no layer while scrolling.
 *
 * <p>One light, from the upper left: every shadow falls to the lower right. All measures are dp; pieces are made at the
 * screen's own sharpness, the tiles at no more than 2.5 dots a dp (they are made dot by dot).</p>
 *
 * <p>Making runs on one worker, never on the screen's thread. Until a picture is ready, {@link #piece} and the tile
 * getters give null (the caller draws a plain colour), and every view that asked is drawn again when it is.</p>
 */
final class StoryBoardMaterials {

    private static final String TAG = "StoryBoard";
    /** Raise when a tile's recipe changes: the copies kept on the phone are then made afresh. */
    private static final int RECIPE = 3;

    /** A sticky note's paper: light, body, shade. Four colours, picked by the card's own id. */
    static final int[][] NOTE = {
            {0xFFF6E58D, 0xFFECD468, 0xFFC9AB3C}, {0xFFF7C3BD, 0xFFEEA79F, 0xFFC67C74},
            {0xFFCFE3A4, 0xFFB9D284, 0xFF8CA656}, {0xFFBFDCEA, 0xFFA3CBDD, 0xFF74A2B6}};
    static final int NOTE_INK = 0xFF2C2A3E;

    /** A made picture and where its own 0,0 lies inside it (px). */
    static final class Piece {
        final Bitmap bmp;
        final float ox, oy;

        Piece(@NonNull Bitmap bmp, float ox, float oy) {
            this.bmp = bmp;
            this.ox = ox;
            this.oy = oy;
        }

        void draw(@NonNull Canvas c, float x, float y, @Nullable Paint p) {
            c.drawBitmap(bmp, x - ox, y - oy, p);
        }
    }

    /** Draws one piece: the canvas is in dp, 0,0 is the piece's own origin. */
    interface Recipe {
        void draw(@NonNull Bake b);
    }

    private static StoryBoardMaterials one;

    @NonNull
    static synchronized StoryBoardMaterials of(@NonNull Context c) {
        float d = c.getResources().getDisplayMetrics().density;
        if (one == null || one.d != d) one = new StoryBoardMaterials(c.getApplicationContext(), d);
        return one;
    }

    final float d;
    /** Dots a dp in the tiles. */
    final float tk;
    private final Context app;
    private final ExecutorService worker = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "storyboard-materials");
        t.setPriority(Thread.NORM_PRIORITY - 1);
        return t;
    });
    private final Handler main = new Handler(Looper.getMainLooper());
    private final Map<String, Piece> pieces = new ConcurrentHashMap<>();
    private final Set<String> making = Collections.newSetFromMap(new ConcurrentHashMap<>());
    private final Set<View> waiting = Collections.newSetFromMap(new WeakHashMap<>());
    private volatile Bitmap cork, wood, grain, crepe;
    private boolean tilesAsked;
    private int bytes;

    private StoryBoardMaterials(@NonNull Context app, float d) {
        this.app = app;
        this.d = d;
        this.tk = Math.min(d, 2.5f);
    }

    // ── asking ───────────────────────────────────────────────────────────

    /** The view is drawn again each time something new is ready. */
    void tell(@NonNull View v) {
        synchronized (waiting) { waiting.add(v); }
        tiles();
    }

    private void ready() {
        main.post(() -> {
            View[] all;
            synchronized (waiting) { all = waiting.toArray(new View[0]); }
            for (View v : all) if (v != null) v.invalidate();
        });
    }

    private synchronized void tiles() {
        if (tilesAsked) return;
        tilesAsked = true;
        worker.execute(() -> {
            long t0 = System.currentTimeMillis();
            grain = grainTile();
            crepe = crepeTile();
            cork = kept("cork", this::corkTile);
            ready();
            wood = kept("wood", this::woodTile);
            ready();
            Log.i(TAG, "materials: tiles made in " + (System.currentTimeMillis() - t0) + " ms");
        });
    }

    @Nullable Bitmap cork() { tiles(); return cork; }
    @Nullable Bitmap wood() { tiles(); return wood; }
    @Nullable Bitmap grain() { tiles(); return grain; }

    /** A made piece, or null while it is being made (the views that called {@link #tell} are then drawn again). */
    @Nullable
    Piece piece(@NonNull String key, float left, float top, float right, float bottom, @NonNull Recipe recipe) {
        Piece p = pieces.get(key);
        if (p != null) return p;
        if (making.add(key)) {
            tiles();
            worker.execute(() -> {
                try {
                    int w = Math.max(1, (int) Math.ceil((left + right) * d)), h = Math.max(1, (int) Math.ceil((top + bottom) * d));
                    Bitmap bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
                    Bake b = new Bake(this, bmp, Math.round(left * d), Math.round(top * d));
                    recipe.draw(b);
                    keep(key, new Piece(bmp, b.ox, b.oy));
                    making.remove(key);
                } catch (Throwable e) {
                    Log.w(TAG, "materials: " + key + " not made", e);   // and not tried again: it would fail the same way at every frame
                }
                ready();
            });
        }
        return null;
    }

    /** Sheets are large: when the cards change size (the phone turned, the letters grew) those of the old size go. */
    private synchronized void keep(@NonNull String key, @NonNull Piece p) {
        bytes += p.bmp.getAllocationByteCount();
        pieces.put(key, p);
        if (bytes <= (40 << 20) || !sized(key)) return;
        String size = sizeOf(key);
        java.util.Iterator<Map.Entry<String, Piece>> it = pieces.entrySet().iterator();
        while (it.hasNext()) {
            Map.Entry<String, Piece> e = it.next();
            if (!sized(e.getKey()) || sizeOf(e.getKey()).equals(size)) continue;
            bytes -= e.getValue().bmp.getAllocationByteCount();
            it.remove();
        }
    }

    private static boolean sized(@NonNull String key) {
        return key.startsWith("sheet:") || key.startsWith("note:");
    }

    private static String sizeOf(@NonNull String key) {
        return key.substring(key.indexOf(':') + 1, key.lastIndexOf(':'));
    }

    // ── small tools ──────────────────────────────────────────────────────

    /** The same row of numbers for the same seed, on every phone. */
    static final class Rnd {
        private int a;

        Rnd(int seed) { a = seed; }

        float next() {
            a += 0x6D2B79F5;
            int t = (a ^ (a >>> 15)) * (1 | a);
            t = (t + ((t ^ (t >>> 7)) * (61 | t))) ^ t;
            return ((t ^ (t >>> 14)) & 0xFFFFFFFFL) / 4294967296f;
        }
    }

    private static float hash(int x, int y, int s) {
        int h = x * 374761393 + y * 668265263 + s * 1274126177;
        h = (h ^ (h >>> 13)) * 1274126177;
        return ((h ^ (h >>> 16)) & 0xFFFFFFFFL) / 4294967296f;
    }

    private static int mod(int a, int n) {
        return ((a % n) + n) % n;
    }

    /** Smooth noise that repeats after nx by ny cells, so a tile joins itself. */
    private static float vnoise(float x, float y, int s, int nx, int ny) {
        int i = (int) Math.floor(x), j = (int) Math.floor(y);
        float u = x - i, v = y - j;
        u = u * u * (3 - 2 * u);
        v = v * v * (3 - 2 * v);
        float a = hash(mod(i, nx), mod(j, ny), s), b = hash(mod(i + 1, nx), mod(j, ny), s),
                c = hash(mod(i, nx), mod(j + 1, ny), s), e = hash(mod(i + 1, nx), mod(j + 1, ny), s);
        return (a + (b - a) * u) * (1 - v) + (c + (e - c) * u) * v;
    }

    private static int clamp(float v) {
        return v < 0 ? 0 : v > 255 ? 255 : (int) v;
    }

    static int rgba(int r, int g, int b, float a) {
        return (Math.round(a * 255) << 24) | (r << 16) | (g << 8) | b;
    }

    @NonNull
    static LinearGradient lin(float x0, float y0, float x1, float y1, @NonNull float[] at, @NonNull int[] colours) {
        return new LinearGradient(x0, y0, x1, y1, colours, at, Shader.TileMode.CLAMP);
    }

    /** A tile kept on the phone after its first making (the cork takes a good part of a second to make). */
    @Nullable
    private Bitmap kept(@NonNull String name, @NonNull java.util.function.Supplier<Bitmap> maker) {
        File f = new File(app.getCacheDir(), "storyboard_" + name + "_" + RECIPE + "_" + Math.round(tk * 100) + ".png");
        try {
            if (f.length() > 0) {
                Bitmap b = BitmapFactory.decodeFile(f.getPath());
                if (b != null) return b;
            }
        } catch (Throwable ignored) { }
        Bitmap b = maker.get();
        try (FileOutputStream o = new FileOutputStream(f)) {
            b.compress(Bitmap.CompressFormat.PNG, 100, o);
        } catch (Throwable e) {
            Log.w(TAG, "materials: " + name + " not kept", e);
        }
        return b;
    }

    // ── the four tiles ───────────────────────────────────────────────────

    private static final int[][] CORK = {{158, 108, 64}, {168, 118, 72}, {149, 99, 57}, {178, 130, 82}, {138, 90, 51}, {163, 113, 68}};

    private static void worley(float x, float y, float size, int count, int s, float[] out) {
        int i = (int) Math.floor(x / size), j = (int) Math.floor(y / size);
        float f1 = 9e9f, f2 = 9e9f, id = 0;
        for (int b = -1; b < 2; b++) {
            for (int a = -1; a < 2; a++) {
                int p = mod(i + a, count), q = mod(j + b, count);
                float dx = (i + a + hash(p, q, s)) * size - x, dy = (j + b + hash(p, q, s + 1)) * size - y, dd = dx * dx + dy * dy;
                if (dd < f1) { f2 = f1; f1 = dd; id = hash(p, q, s + 2); } else if (dd < f2) f2 = dd;
            }
        }
        out[0] = (float) Math.sqrt(f1) / size;
        out[1] = (float) Math.sqrt(f2) / size;
        out[2] = id;
    }

    /**
     * Cork: pressed granules of a few browns, each a little raised, with dark specks of bark between them. The owner's
     * pick (12-29): the specks toned down a little. They are fewer, smaller and less dark than in the first pictures,
     * and the gaps between granules less deep.
     */
    @NonNull
    private Bitmap corkTile() {
        final float k = tk;
        final int n = Math.round(300 * k), nc = Math.round(n / (2.9f * k)), nb = Math.round(n / (10 * k)), nn = Math.round(n / (3 * k));
        final float c1 = (float) n / nc, c2 = (float) n / nb;
        float[] ht = new float[n * n], ids = new float[n * n], big = new float[n * n], w = new float[3], v = new float[3];
        for (int y = 0; y < n; y++) {
            for (int x = 0; x < n; x++) {
                float wx = x + (vnoise(x / (3 * k), y / (3 * k), 5, nn, nn) - .5f) * 3.4f * k,
                        wy = y + (vnoise(x / (3 * k), y / (3 * k), 9, nn, nn) - .5f) * 3.4f * k;
                worley(wx, wy, c1, nc, 11, w);
                worley(wx, wy, c2, nb, 31, v);
                int i = y * n + x;
                boolean speck = v[2] > .925f && v[0] < .26f;
                ht[i] = Math.min(1, (w[1] - w[0]) * 4.2f) * .55f + w[2] * .45f + (speck ? -.5f : 0);
                ids[i] = w[2];
                big[i] = speck ? 2 : v[2];
            }
        }
        int[] px = new int[n * n];
        for (int y = 0; y < n; y++) {
            for (int x = 0; x < n; x++) {
                int i = y * n + x;
                float l = ht[i] - ht[mod(y - 1, n) * n + mod(x - 1, n)];
                int[] c = CORK[(int) (ids[i] * 5.99f)];
                float e = Math.max(-20, Math.min(20, l * 25)) + (hash(x, y, 3) - .5f) * 12 + (big[i] - .5f) * 8, r = c[0], g = c[1], b = c[2];
                if (big[i] == 2) { r = 120; g = 78; b = 46; e = l * 20 + (hash(x, y, 3) - .5f) * 11; }
                float dark = ht[i] < .22f && big[i] != 2 ? .89f : 1;
                px[i] = 0xFF000000 | clamp((r + e) * dark) << 16 | clamp((g + e) * dark) << 8 | clamp((b + e * .8f) * dark);
            }
        }
        return Bitmap.createBitmap(px, n, n, Bitmap.Config.ARGB_8888);
    }

    /** The wood of the frame: rings, long fibres, a few dark pores. */
    @NonNull
    private Bitmap woodTile() {
        final float k = tk;
        final int n = Math.round(360 * k), m = Math.round(180 * k);
        int[] px = new int[n * m];
        for (int y = 0; y < m; y++) {
            for (int x = 0; x < n; x++) {
                float u = x / k, v = y / k;
                float w = v + 9 * vnoise(u / 90, v / 45, 3, 4, 4) + 1.4f * vnoise(u / 22.5f, v / 9, 6, 16, 20);
                float ring = (float) Math.sin(w * 6.283f / 11.25f), f = vnoise(u / 30, v / .75f, 12, 12, 240), p = vnoise(u / 9, v / .5f, 15, 40, 360);
                float t = ring * 5 + (f - .5f) * 20 - (p > .8f ? (p - .8f) * 90 : 0) + (hash(x, y, 1) - .5f) * 4;
                px[y * n + x] = 0xFF000000 | clamp(112 + t) << 16 | clamp(74 + t * .82f) << 8 | clamp(46 + t * .62f);
            }
        }
        return Bitmap.createBitmap(px, n, m, Bitmap.Config.ARGB_8888);
    }

    /** Paper grain: light and dark fibres, almost unseen, laid over every sheet. */
    @NonNull
    private Bitmap grainTile() {
        final float k = tk;
        final int n = Math.round(180 * k);
        int[] px = new int[n * n];
        for (int y = 0; y < n; y++) {
            for (int x = 0; x < n; x++) {
                float v = (vnoise(x / (.9f * k), y / (.9f * k), 21, 200, 200) - .5f) * .8f + (hash(x, y, 2) - .5f) * .7f
                        + (vnoise(x / (6 * k), y / (1.2f * k), 23, 30, 150) - .5f) * .35f;
                int a = (int) Math.min(30, Math.abs(v) * 34);
                px[y * n + x] = a << 24 | (v > 0 ? 0xFFFFFA : 0x584224);
            }
        }
        return Bitmap.createBitmap(px, n, n, Bitmap.Config.ARGB_8888);
    }

    /** The fine wrinkles across masking tape. */
    @NonNull
    private Bitmap crepeTile() {
        final float k = tk;
        final int n = Math.round(150 * k), m = Math.round(30 * k);
        int[] px = new int[n * m];
        for (int y = 0; y < m; y++) {
            for (int x = 0; x < n; x++) {
                float u = x / k + 1.6f * vnoise(x / (6 * k), y / (5 * k), 41, 25, 6);
                float v = vnoise(u / 1.05f, y / (7 * k), 43, 143, 5) - vnoise((u + .55f) / 1.05f, y / (7 * k), 43, 143, 5)
                        + (vnoise(x / (13 * k), y / (9 * k), 45, 12, 4) - .5f) * .5f + (hash(x, y, 7) - .5f) * .25f;
                int a = (int) Math.min(150, Math.abs(v) * 190);
                px[y * n + x] = a << 24 | (v > 0 ? 0xFFF8D6 : 0x684610);
            }
        }
        return Bitmap.createBitmap(px, n, m, Bitmap.Config.ARGB_8888);
    }

    // ── making a piece ───────────────────────────────────────────────────

    /** The canvas a piece is drawn on (in dp), with the two things Android's own canvas lacks here: a soft shadow and a tile fill. */
    static final class Bake {
        final StoryBoardMaterials m;
        final Canvas g;
        final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
        final int ox, oy;
        private final Bitmap target;

        Bake(@NonNull StoryBoardMaterials m, @NonNull Bitmap target, int ox, int oy) {
            this.m = m;
            this.target = target;
            this.ox = ox;
            this.oy = oy;
            g = new Canvas(target);
            g.translate(ox, oy);
            g.scale(m.d, m.d);
        }

        /** A fresh paint state. */
        @NonNull
        Paint fill(int colour) {
            p.reset();
            p.setFlags(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
            p.setStyle(Paint.Style.FILL);
            p.setColor(colour);
            return p;
        }

        @NonNull
        Paint fill(@NonNull Shader s) {
            fill(0xFF000000).setShader(s);
            return p;
        }

        @NonNull
        Paint stroke(int colour, float width) {
            fill(colour).setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(width);
            p.setStrokeCap(Paint.Cap.ROUND);
            p.setStrokeJoin(Paint.Join.ROUND);
            return p;
        }

        /**
         * The path as a soft shadow: drawn alone, blurred (three passes of a plain average, which is as round as the eye
         * asks), then laid down in the colour. Moved by dx, dy first. Honours the clip in force. {@code strokeWidth} > 0
         * shadows the path's line, not its inside.
         */
        void soft(float blur, int colour, @NonNull Path path, float dx, float dy, float strokeWidth) {
            int w = target.getWidth(), h = target.getHeight();
            Bitmap tmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
            Canvas t = new Canvas(tmp);
            t.setMatrix(g.getMatrix());
            t.translate(dx, dy);
            Paint q = new Paint(Paint.ANTI_ALIAS_FLAG);
            q.setColor(0xFF000000);
            if (strokeWidth > 0) {
                q.setStyle(Paint.Style.STROKE);
                q.setStrokeWidth(strokeWidth);
                q.setStrokeCap(Paint.Cap.ROUND);
                q.setStrokeJoin(Paint.Join.ROUND);
            }
            t.drawPath(path, q);
            Bitmap a = tmp.extractAlpha();
            tmp.recycle();
            int row = a.getRowBytes();
            byte[] px = new byte[row * h];
            a.copyPixelsToBuffer(ByteBuffer.wrap(px));
            a.recycle();
            blur(px, row, w, h, Math.max(1, Math.round(blur * m.d * .9f)));
            Bitmap out = Bitmap.createBitmap(w, h, Bitmap.Config.ALPHA_8);
            int orow = out.getRowBytes();
            if (orow == row) out.copyPixelsFromBuffer(ByteBuffer.wrap(px));
            else {
                byte[] o = new byte[orow * h];
                for (int y = 0; y < h; y++) System.arraycopy(px, y * row, o, y * orow, w);
                out.copyPixelsFromBuffer(ByteBuffer.wrap(o));
            }
            g.save();
            g.setMatrix(null);
            g.drawBitmap(out, 0, 0, fill(colour));
            g.restore();
            out.recycle();
        }

        void soft(float blur, int colour, @NonNull Path path) {
            soft(blur, colour, path, 0, 0, 0);
        }

        private static void blur(byte[] px, int row, int w, int h, int r) {
            byte[] tmp = new byte[Math.max(w, h)];
            for (int pass = 0; pass < 3; pass++) {
                for (int y = 0; y < h; y++) average(px, y * row, 1, w, r, tmp);
                for (int x = 0; x < w; x++) average(px, x, row, h, r, tmp);
            }
        }

        private static void average(byte[] px, int from, int step, int n, int r, byte[] tmp) {
            int sum = 0, win = 2 * r + 1;
            for (int i = -r; i <= r; i++) if (i >= 0 && i < n) sum += px[from + i * step] & 0xFF;
            for (int i = 0; i < n; i++) {
                tmp[i] = (byte) (sum / win);
                int out = i - r, in = i + r + 1;
                if (out >= 0) sum -= px[from + out * step] & 0xFF;
                if (in < n) sum += px[from + in * step] & 0xFF;
            }
            for (int i = 0; i < n; i++) px[from + i * step] = tmp[i];
        }

        /** A tile laid over the rectangle (clip to a shape first), moved by ox, oy, at {@code alpha}. */
        void tile(@Nullable Bitmap tile, float x, float y, float w, float h, float ox, float oy, float alpha) {
            if (tile == null) return;
            BitmapShader s = new BitmapShader(tile, Shader.TileMode.REPEAT, Shader.TileMode.REPEAT);
            Matrix mx = new Matrix();
            mx.setScale(1 / m.tk, 1 / m.tk);
            mx.postTranslate(x + ox, y + oy);
            s.setLocalMatrix(mx);
            fill(s).setAlpha(Math.round(alpha * 255));
            g.drawRect(x, y, x + w, y + h, p);
        }

        void grain(float x, float y, float w, float h, float ox, float oy) { tile(m.grain, x, y, w, h, ox, oy, 1); }

        void crepe(float x, float y, float w, float h, float ox, float oy, float alpha) { tile(m.crepe, x, y, w, h, ox, oy, alpha); }
    }

    @NonNull
    private static Path roundRect(float x, float y, float w, float h, float r) {
        Path p = new Path();
        p.addRoundRect(new RectF(x, y, x + w, y + h), r, r, Path.Direction.CW);
        return p;
    }

    // ── photo paper ──────────────────────────────────────────────────────

    /**
     * A sheet of photo paper w by h dp, held at its top: a tight shadow where it touches the board and a longer, softer
     * one under the lower corner that stands away ({@code side} 1: the right one, -1: the left). 0,0 is its top left.
     */
    @Nullable
    Piece sheet(int wPx, int hPx, int side) {
        final float w = wPx / d, h = hPx / d;
        return piece("sheet:" + wPx + "x" + hPx + ":" + side, 10, 6, w + 30, h + 34, b -> {
            Canvas g = b.g;
            b.soft(1.3f, rgba(28, 12, 2, .55f), roundRect(1, 1.5f, w - .5f, h - 1, 2));
            float lift = 17, bl = side < 0 ? lift : lift * .35f, br = side < 0 ? lift * .35f : lift;
            Path s = new Path();
            s.moveTo(5, 6);
            s.lineTo(w + 1.5f, 6);
            s.quadTo(w + br * .35f, h * .6f, w + br * .75f, h + br * .95f);
            s.quadTo(w * .5f, h + 1 + (bl + br) * .22f, 3 + bl * .5f, h + bl * .95f);
            s.quadTo(3, h * .5f, 5, 6);
            s.close();
            b.soft(5, rgba(22, 8, 0, .78f), s);
            Path p = new Path();   // not quite straight: paper never is
            p.moveTo(1.6f, .2f);
            p.quadTo(w / 2, .12f, w - 1.6f, .2f);
            p.quadTo(w, .2f, w, 1.8f);
            p.quadTo(w - .4f, h / 2, w, h - 1.8f);
            p.quadTo(w, h, w - 1.8f, h);
            p.quadTo(w / 2, h + .2f, 1.8f, h);
            p.quadTo(0, h, 0, h - 1.8f);
            p.quadTo(.4f, h / 2, 0, 1.8f);
            p.quadTo(0, .2f, 1.6f, .2f);
            p.close();
            g.drawPath(p, b.fill(lin(0, 0, w, h, new float[]{0, .6f, 1}, new int[]{0xFFFBF6EA, 0xFFF1E9D9, 0xFFE2D7C2})));
            g.save();
            g.clipPath(p);
            b.grain(0, 0, w, h, 0, 0);
            // the corner that lifts catches the light and then turns away from it
            float cx = side > 0 ? w : 0, dx = side > 0 ? -1 : 1;
            g.drawRect(0, 0, w, h, b.fill(lin(cx, h, cx + dx * 58, h - 46, new float[]{0, .35f, 1},
                    new int[]{rgba(110, 80, 40, .3f), rgba(255, 255, 250, .5f), rgba(255, 255, 250, 0)})));
            g.restore();
            Path lit = new Path();
            lit.moveTo(.5f, h - 3);
            lit.lineTo(.5f, .6f);
            lit.lineTo(w - 3, .6f);
            g.drawPath(lit, b.stroke(rgba(255, 255, 255, .85f), .6f));
            Path dim = new Path();
            dim.moveTo(3, h - .2f);
            dim.lineTo(w - .3f, h - .2f);
            dim.lineTo(w - .3f, 3);
            g.drawPath(dim, b.stroke(rgba(90, 60, 20, .32f), .6f));
        });
    }

    // ── a sticky note ────────────────────────────────────────────────────

    /**
     * A sticky note w by h dp in one of the four papers: glued along its top (a faint band where the glue is), so its
     * lower right corner stands away from the board and curls, showing the paper's back and throwing its own shade.
     */
    @Nullable
    Piece note(int wPx, int hPx, int colour) {
        final float w = wPx / d, h = hPx / d;
        final int[] c = NOTE[colour % NOTE.length];
        return piece("note:" + wPx + "x" + hPx + ":" + colour % NOTE.length, 8, 6, w + 26, h + 30, b -> {
            Canvas g = b.g;
            final float cv = Math.min(34, w * .17f);
            Path body = new Path();
            body.moveTo(0, 0);
            body.lineTo(w, 0);
            body.quadTo(w + .6f, h * .5f, w - .5f, h - cv);
            body.quadTo(w - 9, h - 9, w - cv * 1.35f, h - 1.2f);
            body.quadTo(w * .4f, h + 1.4f, 1.2f, h - .5f);
            body.quadTo(-1.2f, h * .5f, 0, 0);
            body.close();
            Path a = new Path();
            a.addRect(.5f, .5f, w + .5f, h * .5f + .5f, Path.Direction.CW);
            b.soft(.9f, rgba(28, 12, 2, .45f), a);
            Path s = new Path();
            s.moveTo(3, h * .2f);
            s.lineTo(w, h * .2f);
            s.quadTo(w + 6, h * .6f, w + 11, h + 6);
            s.quadTo(w * .7f, h + 13, w * .35f, h + 4);
            s.lineTo(5, h + 3);
            s.close();
            b.soft(5, rgba(24, 10, 2, .66f), s);
            g.drawPath(body, b.fill(lin(0, 0, w * .35f, h, new float[]{0, .13f, .62f, 1}, new int[]{c[1], c[0], c[0], c[1]})));
            g.save();
            g.clipPath(body);
            b.grain(0, 0, w, h, 0, 0);
            g.drawRect(0, 0, w, 34, b.fill(lin(0, 0, 0, 34, new float[]{0, .8f, .84f, 1},
                    new int[]{rgba(90, 60, 0, .13f), rgba(90, 60, 0, .05f), rgba(255, 255, 255, .18f), rgba(255, 255, 255, 0)})));
            g.drawRect(0, 0, w, h, b.fill(lin(w - 78, h - 78, w - 14, h - 14, new float[]{0, .45f, .75f, 1},
                    new int[]{rgba(255, 255, 255, 0), rgba(255, 255, 255, .42f), rgba(90, 60, 0, .05f), rgba(80, 50, 0, .34f)})));
            // the corner turned up: its own shade on the sheet, then the paper's back
            Path ed = new Path();
            ed.moveTo(w - .5f, h - cv);
            ed.quadTo(w - 9, h - 9, w - cv * 1.35f, h - 1.2f);
            ed.quadTo(w - cv * 1.08f, h - 15, w - cv * .78f, h - cv * .8f);
            ed.quadTo(w - 14, h - cv * .87f, w - .5f, h - cv);
            ed.close();
            b.soft(2.6f, rgba(70, 44, 0, .55f), ed, -3.5f, -2.5f, 0);
            g.restore();
            g.drawPath(ed, b.fill(lin(w - cv * .95f, h - cv * .95f, w - 8, h - 7, new float[]{0, .24f, .55f, .78f, 1},
                    new int[]{c[2], c[1], 0xFFFFFBE6, c[0], c[2]})));
            g.drawPath(ed, b.stroke(rgba(255, 255, 255, .5f), .6f));
        });
    }

    // ── tape ─────────────────────────────────────────────────────────────

    /** len, width, r, g, b, see-through, turn (degrees), end (0 torn, 1 zigzag), bow, wave, the end that has lifted (-1, 0, 1). */
    private static final float[][] TAPES = {
            {74, 20, 246, 222, 160, .40f, -5f, 0, 1.7f, .8f, 1}, {60, 23, 249, 234, 188, .34f, 8f, 1, -1.3f, -.7f, -1},
            {92, 17, 238, 208, 138, .44f, 2.5f, 0, 2.6f, .4f, 1}, {56, 22, 247, 227, 170, .36f, -11f, 1, -.9f, 1.1f, 0},
            {70, 19, 230, 195, 124, .46f, 12f, 0, 1.5f, -1f, -1},
            // the two that hold a photo by its upper corners
            {50, 19, 249, 234, 188, .38f, -47f, 0, 1.2f, .5f, -1}, {52, 20, 238, 208, 138, .42f, 42f, 1, -1.1f, -.6f, 1}};
    static final int TAPE_KINDS = 5, TAPE_CORNER_LEFT = 5, TAPE_CORNER_RIGHT = 6;

    /**
     * A piece of masking tape, see-through, 0,0 at its middle. The owner's pick (12-29): less stiff. So it is not a
     * ruled bar: it bows and waves a little along its length, its width is not quite even, one end has come away from
     * the paper (lighter, with a wider shadow under it), and no two pieces are turned alike.
     */
    @Nullable
    Piece tape(int n) {
        final float[] t = TAPES[n];
        final float len = t[0], wid = t[1];
        final float half = len / 2 + 14;
        return piece("tape3:" + n, half, half, half, half, b -> {
            Canvas g = b.g;
            Rnd r = new Rnd(n * 71 + 9);
            final float bow = t[8], wave = t[9];
            final boolean zig = t[7] == 1;
            final int lift = (int) t[10], seg = 12;
            float[] mid = new float[seg + 1], top = new float[seg + 1], bot = new float[seg + 1];
            for (int i = 0; i <= seg; i++) {
                float u = i * 2f / seg - 1;   // -1 at the left end, 1 at the right
                mid[i] = bow * (1 - u * u) + wave * u * (1 - u * u) * 1.5f;
                top[i] = mid[i] - wid / 2 + (r.next() - .5f) * .7f;
                bot[i] = mid[i] + wid / 2 * (1 + .05f * u) + (r.next() - .5f) * .7f;
            }
            Path p = new Path();
            p.moveTo(-len / 2, top[0]);
            for (int i = 1; i <= seg; i++) p.lineTo(-len / 2 + i * len / seg, top[i]);
            int m = zig ? 7 : 11;
            for (int i = 1; i <= m; i++) {
                float y = top[seg] + i * (bot[seg] - top[seg]) / m;
                p.lineTo(len / 2 + (zig ? (i % 2 == 1 ? 2.9f : 0) + (r.next() - .5f) * .3f : (r.next() - .35f) * 6), i == m ? bot[seg] : y + (r.next() - .5f));
            }
            for (int i = seg - 1; i >= 0; i--) p.lineTo(-len / 2 + i * len / seg, bot[i]);
            for (int i = 1; i < m; i++) {
                float y = bot[0] - i * (bot[0] - top[0]) / m;
                p.lineTo(-len / 2 - (zig ? (i % 2 == 1 ? 2.9f : 0) : (r.next() - .35f) * 6), y + (r.next() - .5f));
            }
            p.close();
            g.rotate(t[6]);
            b.soft(.8f, rgba(30, 14, 2, .42f), p, .5f, .9f, 0);
            if (lift != 0) {   // the end that has come away stands off the paper: its shadow is wider and further off
                g.save();
                g.clipRect(lift > 0 ? len * .12f : -len, -wid * 2, lift > 0 ? len : -len * .12f, wid * 2);
                b.soft(2.4f, rgba(30, 14, 2, .36f), p, 1.5f * lift + .6f, 2.9f, 0);
                g.restore();
            }
            g.save();
            g.clipPath(p);
            g.drawRect(-len, -wid * 2, len, wid * 2, b.fill(rgba((int) t[2], (int) t[3], (int) t[4], t[5])));
            b.crepe(-len, -wid, 2 * len, 2 * wid, -n * 23, -n * 7, .09f);
            for (int i = 0; i < 2; i++) {   // a crease or two where a thumb pressed it down
                float x = (r.next() - .5f) * len * .75f, k = (r.next() - .5f) * 11;
                Path c1 = new Path();
                c1.moveTo(x, -wid);
                c1.quadTo(x + k * .2f + 1.5f, 0, x + k, wid);
                g.drawPath(c1, b.stroke(rgba(120, 84, 26, .22f), .8f));
                Path c2 = new Path();
                c2.moveTo(x - 1, -wid);
                c2.quadTo(x + k * .2f + .5f, 0, x + k - 1, wid);
                g.drawPath(c2, b.stroke(rgba(255, 253, 238, .42f), .8f));
            }
            float bx = (r.next() - .5f) * len * .5f;
            g.save();
            g.translate(bx, 0);
            g.scale(1.5f, .55f);
            g.drawRect(-60, -60, 60, 60, b.fill(new RadialGradient(0, -1, 11, rgba(255, 255, 244, .5f), rgba(255, 255, 244, 0), Shader.TileMode.CLAMP)));
            g.restore();
            g.drawRect(-len, -wid * 2, len, wid * 2, b.fill(lin(0, -wid / 2, 0, wid / 2, new float[]{0, .18f, .8f, 1},
                    new int[]{rgba(255, 250, 225, .4f), rgba(255, 250, 225, 0), rgba(80, 50, 10, 0), rgba(80, 50, 10, .24f)})));
            g.drawRect(-len, -wid * 2, len, wid * 2, b.fill(lin(-len / 2, 0, len / 2, 0, new float[]{0, .1f, .88f, 1},
                    new int[]{rgba(255, 255, 240, .3f), rgba(255, 255, 240, 0), rgba(70, 40, 5, 0), rgba(70, 40, 5, .2f)})));
            if (lift != 0) {   // and it catches the light
                float x0 = lift * len * .5f, x1 = lift * len * .14f;
                g.drawRect(-len, -wid * 2, len, wid * 2, b.fill(lin(x0, 0, x1, 0, new float[]{0, .5f, 1},
                        new int[]{rgba(255, 255, 246, .46f), rgba(255, 255, 246, .14f), rgba(255, 255, 246, 0)})));
            }
            g.restore();
            g.drawPath(p, b.stroke(rgba(120, 88, 36, .28f), .4f));
        });
    }

    // ── the clip and the pins ────────────────────────────────────────────

    private static void wire(@NonNull Bake b, @NonNull Path p, float w) {
        b.soft(1.2f, rgba(20, 8, 0, .6f), p, 1.6f, 2.4f, w);
        b.g.drawPath(p, b.stroke(0xFF4C4F54, w));
        b.g.drawPath(p, b.stroke(0xFFB9BEC4, w * .66f));
        b.g.save();
        b.g.translate(-w * .13f, -w * .13f);
        b.g.drawPath(p, b.stroke(0xFFFFFFFF, w * .22f));
        b.g.restore();
    }

    /** A red binder clip hanging from a pin: folded spring steel, its two rolled edges, the wire handle, the light on it. 0,0 is the middle of the sheet's top edge under it. */
    @Nullable
    Piece clip() {
        return piece("clip2", 34, 44, 39, 29, b -> {
            Canvas g = b.g;
            g.scale(1.28f, 1.28f);   // large enough to be seen to grip the sheet
            Path handle = new Path();
            handle.moveTo(-7.5f, 2);
            handle.cubicTo(-8.5f, -6, -5.5f, -12, -5, -16);
            handle.cubicTo(-4.6f, -20.5f, 4.6f, -20.5f, 5, -16);
            handle.cubicTo(5.5f, -12, 8.5f, -6, 7.5f, 2);
            wire(b, handle, 2.1f);
            Path body = new Path();
            body.moveTo(-16.2f, -4.5f);
            body.quadTo(-16, -6.4f, -14, -6.4f);
            body.lineTo(14, -6.4f);
            body.quadTo(16, -6.4f, 16.2f, -4.5f);
            body.lineTo(19, 9.6f);
            body.quadTo(19.2f, 11.4f, 17.4f, 11.4f);
            body.lineTo(-17.4f, 11.4f);
            body.quadTo(-19.2f, 11.4f, -19, 9.6f);
            body.close();
            b.soft(2, rgba(20, 4, 0, .62f), body, 2.2f, 3.2f, 0);
            g.drawPath(body, b.fill(lin(0, -6.4f, 0, 11.4f, new float[]{0, .1f, .24f, .62f, .8f, 1},
                    new int[]{0xFF7C1013, 0xFFF0686A, 0xFFD12A2F, 0xFFA5161B, 0xFF7A0D11, 0xFFC22A2E})));
            g.save();
            g.clipPath(body);
            g.drawRect(-20, -7, 20, 12, b.fill(lin(-18, 0, 18, 0, new float[]{0, .2f, .27f, .34f, .4f, .85f, 1},
                    new int[]{rgba(255, 255, 255, .12f), rgba(255, 255, 255, 0), rgba(255, 240, 235, .75f), rgba(255, 240, 235, .12f),
                            rgba(255, 255, 255, 0), rgba(40, 0, 0, 0), rgba(40, 0, 0, .45f)})));
            g.restore();
            for (float x : new float[]{-15.6f, 6.4f}) {
                g.drawPath(roundRect(x, 8.6f, 9.2f, 4, 2), b.fill(lin(0, 8.4f, 0, 13, new float[]{0, .3f, .6f, 1},
                        new int[]{0xFFD9494C, 0xFFFF9D9B, 0xFFA01418, 0xFF5A080A})));
            }
            g.drawPath(roundRect(-8.4f, 9.2f, 2.6f, 2.8f, 1), b.fill(0xFF5A5E63));
            g.drawPath(roundRect(5.8f, 9.2f, 2.6f, 2.8f, 1), b.fill(0xFF5A5E63));
            pin(b, 0, -17.5f, PIN_STEEL, .72f);
        });
    }

    static final int PIN_RED = 0, PIN_IVORY = 1, PIN_STEEL = 2, PIN_BLUE = 3;
    private static final int[][] PINS = {{0xFFFFB3AB, 0xFFD8302F, 0xFF6D080C}, {0xFFFFFFFF, 0xFFF3EAD6, 0xFF8F7A56}, {0xFFFFFFFF, 0xFFB7BCC2, 0xFF5B6066},
            {0xFFB5D6FF, 0xFF2C6FCB, 0xFF0C2C63}};

    private static void oval(@NonNull Bake b, float cx, float cy, float rx, float ry, @NonNull float[] at, @NonNull int[] colours) {
        b.g.drawOval(cx - rx, cy - ry, cx + rx, cy + ry, b.fill(lin(cx - rx, cy - ry, cx + rx, cy + ry, at, colours)));
    }

    private static void pin(@NonNull Bake b, float x, float y, int kind, float s) {
        int[] c = PINS[kind];
        Canvas g = b.g;
        g.save();
        g.translate(x, y);
        g.scale(s, s);
        Path sh = new Path();
        sh.moveTo(1, 5);
        sh.lineTo(10, 11);
        sh.quadTo(20, 12, 21, 19);
        sh.quadTo(18, 25, 10, 21);
        sh.lineTo(-1, 9);
        sh.close();
        b.soft(1.7f * s, rgba(20, 6, 0, .62f), sh);
        oval(b, 1.6f, 5.4f, 7.4f, 4.6f, new float[]{0, .35f, 1}, new int[]{c[0], c[1], c[2]});          // the collar against the paper
        Path waist = new Path();
        waist.moveTo(-5.4f, -4);
        waist.quadTo(-3, 0, -2.4f, 4.6f);
        waist.quadTo(1.4f, 7, 5, 4.6f);
        waist.quadTo(4, 0, 5.4f, -4);
        g.drawPath(waist, b.fill(lin(-5, 0, 5, 0, new float[]{0, .22f, .45f, 1}, new int[]{c[1], c[0], c[1], c[2]})));
        oval(b, 0, -4.6f, 7.6f, 5.4f, new float[]{0, 1}, new int[]{c[1], c[2]});                          // the flat top, its rim below
        oval(b, -.2f, -5.6f, 7.2f, 4.8f, new float[]{0, .4f, 1}, new int[]{c[0], c[1], c[1]});
        g.save();
        g.rotate(-17, -3, -7.2f);
        g.drawOval(-5.4f, -8.3f, -.6f, -6.1f, b.fill(rgba(255, 255, 255, .9f)));
        g.restore();
        g.restore();
    }

    /** A push pin seen a little from above, with its shadow. 0,0 is where it goes in. */
    @Nullable
    Piece pin(int kind) {
        return piece("pin:" + kind, 14, 16, 30, 32, b -> pin(b, 0, 0, kind, 1));
    }

    // ── the film ─────────────────────────────────────────────────────────

    /** Film: 86 high (16 of edge, a 54 frame, 16 of edge); a hole is 7.3 by 6.9, eight to a frame. */
    static final float FILM_H = 86, FILM_EDGE = 16, FILM_FRAME_H = 54;

    /**
     * One frame's length of film base, {@code pitchPx} * 8 wide, to be repeated: the dark base, lighter at its two edges,
     * and the sprocket holes cut right through it, so that whatever lies under the film shows.
     */
    @Nullable
    Piece film(int pitchPx) {
        final float pitch = pitchPx / d, w = pitch * 8, h = FILM_H;
        return piece("film3:" + pitchPx, 0, 0, w, h, b -> {
            Canvas g = b.g;
            g.drawRect(0, 0, w, h, b.fill(lin(0, 0, 0, h, new float[]{0, .05f, .5f, .95f, 1},
                    new int[]{0xFF2A1D17, 0xFF17100D, 0xFF120D0B, 0xFF17100D, 0xFF35261D})));
            float[] rows = {2.2f, h - 2.2f - 7.4f};
            for (int i = 0; i < 8; i++) {
                for (float y : rows) {
                    Path hole = roundRect(i * pitch + 1.5f, y, 7.7f, 7.4f, 1.9f);
                    b.fill(0xFF000000).setXfermode(new PorterDuffXfermode(PorterDuff.Mode.CLEAR));
                    g.drawPath(hole, b.p);
                    b.stroke(rgba(150, 118, 92, .6f), .7f).setXfermode(new PorterDuffXfermode(PorterDuff.Mode.SRC_ATOP));
                    g.drawPath(roundRect(i * pitch + 1.2f, y - .3f, 8.3f, 8f, 2.1f), b.p);
                }
            }
            b.fill(rgba(255, 235, 210, .42f)).setXfermode(new PorterDuffXfermode(PorterDuff.Mode.SRC_ATOP));
            g.drawRect(0, 0, w, .7f, b.p);
            b.fill(rgba(0, 0, 0, .6f)).setXfermode(new PorterDuffXfermode(PorterDuff.Mode.SRC_ATOP));
            g.drawRect(0, h - .8f, w, h, b.p);
        });
    }

    /** Where a note sits in the story the film is cut and joined with a piece of the note's own coloured tape. 0,0 is the tape's middle on the film's top edge. */
    @Nullable
    Piece splice(int colour, int n) {
        final int col = NOTE[colour % NOTE.length][0];
        final float w = 54, h = FILM_H, t = -7, bt = h + 7;
        return piece("splice:" + colour % NOTE.length + ":" + n % 2, w / 2 + 8, 14, w / 2 + 12, h + 20, b -> {
            Canvas g = b.g;
            Rnd r = new Rnd(n % 2 * 13 + 1);
            int m = 14;
            Path p = new Path();
            p.moveTo(-w / 2, t);
            for (int i = 1; i <= m; i++) p.lineTo(-w / 2 + i * w / m, t + (i % 2 == 1 ? -2.4f : 0) + (r.next() - .5f) * .5f);
            for (int i = 1; i <= 5; i++) p.lineTo(w / 2 + (r.next() - .5f) * .5f, t + i * (bt - t) / 5);
            for (int i = 1; i <= m; i++) p.lineTo(w / 2 - i * w / m, bt + (i % 2 == 1 ? 2.4f : 0) + (r.next() - .5f) * .5f);
            p.close();
            b.soft(1.6f, rgba(10, 4, 0, .65f), p, 1.4f, 2.2f, 0);
            g.save();
            g.clipPath(p);
            b.fill(col).setAlpha(237);
            g.drawRect(-40, -20, 40, h + 20, b.p);
            for (int i = -3; i < 4; i++) {   // the film's holes tell through the tape
                g.drawPath(roundRect(i * 10.75f - 3.6f, 2.6f, 7.3f, 6.9f, 1.9f), b.fill(rgba(40, 24, 6, .16f)));
                g.drawPath(roundRect(i * 10.75f - 3.6f, h - 9.5f, 7.3f, 6.9f, 1.9f), b.fill(rgba(40, 24, 6, .16f)));
            }
            g.drawRect(-.5f, 0, .5f, h, b.fill(rgba(30, 18, 4, .3f)));   // where the two ends of film meet
            g.drawRect(.5f, 0, 1.3f, h, b.fill(rgba(255, 255, 255, .4f)));
            g.save();
            g.rotate(90);
            b.crepe(-20, -40, h + 60, 80, n * 19, 0, .5f);
            g.restore();
            g.drawRect(-40, -20, 40, h + 20, b.fill(lin(-w / 2, 0, w / 2, 0, new float[]{0, .2f, .8f, 1},
                    new int[]{rgba(255, 255, 255, .4f), rgba(255, 255, 255, 0), rgba(70, 40, 0, 0), rgba(70, 40, 0, .3f)})));
            b.fill(col).setAlpha(150);   // a calmer patch for the words
            g.drawRect(-w / 2 + 3, 20, w / 2 - 3, h - 14, b.p);
            g.restore();
        });
    }
}
