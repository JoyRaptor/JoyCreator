package com.fadcam.ui.library;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapShader;
import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.LinearGradient;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.RadialGradient;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.drawable.Drawable;
import android.text.Layout;
import android.text.StaticLayout;
import android.text.TextPaint;
import android.view.View;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.recyclerview.widget.RecyclerView;

import com.fadcam.ui.type.Type;

/**
 * FLD-d3: the Story Board's room in real materials, around the cards. The cork the cards hang on (it moves with them;
 * the light, from the upper left, stays where it is), the wood of the frame above (the top bar) and below (the ledge the
 * film lies on), and the small drawn things: the round paper sticker with a card's place, the stroke of highlighter
 * under a tag, the shine on a photo, and the note on an empty board.
 */
final class StoryBoardGround {

    private StoryBoardGround() {}

    private static float dp(@NonNull Context c, float v) {
        return v * c.getResources().getDisplayMetrics().density;
    }

    // ── the cork ─────────────────────────────────────────────────────────

    /** Drawn under the cards of the grid, and the frame's two shadows over them. Off for the house cards look. */
    static final class Board extends RecyclerView.ItemDecoration {
        private final StoryBoardMaterials m;
        private final Paint p = new Paint(Paint.FILTER_BITMAP_FLAG | Paint.DITHER_FLAG);
        private final Paint over = new Paint();
        private final float d;
        boolean on;
        private double offset;
        private Bitmap corkOf;
        private BitmapShader cork;
        private Shader light, above, below;
        private int lw, lh;

        Board(@NonNull Context c) {
            m = StoryBoardMaterials.of(c);
            d = c.getResources().getDisplayMetrics().density;
        }

        /** The grid moved by dy: the cork moves with the cards. */
        void scrolled(int dy) {
            offset += dy;
        }

        // Where the cards lie nothing of the cork shows: it is drawn only between and around them. A screen full of
        // cards is then painted once and not twice, which is what a scroll of 300 cards costs most (FLD-d3).
        private final Rect hid = new Rect();
        private final Matrix mx = new Matrix();
        private int[] hl = new int[64], ht = new int[64], hr = new int[64], hb = new int[64], ys = new int[130], row = new int[64];
        private float[] gaps = new float[1024];

        @Override
        public void onDraw(@NonNull Canvas c, @NonNull RecyclerView rv, @NonNull RecyclerView.State state) {
            if (!on) return;
            int w = rv.getWidth(), h = rv.getHeight();
            int n = bare(rv, w, h);
            Bitmap t = m.cork();
            if (t == null) {
                p.setShader(null);
                p.setColor(0xFF99693F);
            } else {
                if (corkOf != t) {
                    corkOf = t;
                    cork = new BitmapShader(t, Shader.TileMode.REPEAT, Shader.TileMode.REPEAT);
                }
                float s = d / m.tk, th = t.getHeight() * s;
                float off = (float) (((offset % th) + th) % th);
                mx.setScale(s, s);
                mx.postTranslate(0, -off);
                cork.setLocalMatrix(mx);
                p.setColor(0xFF000000);
                p.setShader(cork);
            }
            for (int i = 0; i < n; i += 4) c.drawRect(gaps[i], gaps[i + 1], gaps[i + 2], gaps[i + 3], p);
            if (light == null || lw != w || lh != h) {
                lw = w;
                lh = h;
                float far = Math.max(w, h) * .92f;
                light = new RadialGradient(w * .22f, h * .12f, far, new int[]{StoryBoardMaterials.rgba(255, 232, 190, .17f),
                        StoryBoardMaterials.rgba(60, 30, 8, .05f), StoryBoardMaterials.rgba(26, 12, 4, .38f), StoryBoardMaterials.rgba(16, 7, 2, .6f)},
                        new float[]{0, .3f, .72f, 1}, Shader.TileMode.CLAMP);
                above = StoryBoardMaterials.lin(0, 0, 0, 13 * d, new float[]{0, .35f, 1}, new int[]{StoryBoardMaterials.rgba(12, 4, 0, .72f),
                        StoryBoardMaterials.rgba(12, 4, 0, .3f), StoryBoardMaterials.rgba(12, 4, 0, 0)});
                below = StoryBoardMaterials.lin(0, h - 9 * d, 0, h, new float[]{0, 1}, new int[]{StoryBoardMaterials.rgba(12, 4, 0, 0),
                        StoryBoardMaterials.rgba(12, 4, 0, .55f)});
            }
            p.setColor(0xFF000000);
            p.setShader(light);
            for (int i = 0; i < n; i += 4) c.drawRect(gaps[i], gaps[i + 1], gaps[i + 2], gaps[i + 3], p);
        }

        /** Fills {@link #gaps} with the parts of the board no card hides (left, top, right, bottom, ...); returns how many numbers. */
        private int bare(@NonNull RecyclerView rv, int w, int h) {
            int cards = 0, edges = 0, n = 0;
            ys[edges++] = 0;
            ys[edges++] = h;
            for (int i = 0, all = rv.getChildCount(); i < all && cards < hl.length; i++) {
                View v = rv.getChildAt(i);
                if (!(v instanceof StoryBoardCardView) || !((StoryBoardCardView) v).hides(hid)) continue;
                int l = Math.max(0, hid.left), t = Math.max(0, hid.top), r = Math.min(w, hid.right), b = Math.min(h, hid.bottom);
                if (r - l < 8 * d || b - t < 8 * d) continue;
                hl[cards] = l;
                ht[cards] = t;
                hr[cards] = r;
                hb[cards++] = b;
                ys[edges++] = t;
                ys[edges++] = b;
            }
            java.util.Arrays.sort(ys, 0, edges);
            for (int e = 0; e + 1 < edges; e++) {
                int y0 = ys[e], y1 = ys[e + 1];
                if (y1 <= y0) continue;
                int in = 0;
                for (int k = 0; k < cards; k++) {   // the cards right across this band, from left to right
                    if (ht[k] > y0 || hb[k] < y1) continue;
                    int at = in++;
                    while (at > 0 && hl[row[at - 1]] > hl[k]) {
                        row[at] = row[at - 1];
                        at--;
                    }
                    row[at] = k;
                }
                int x = 0;
                for (int k = 0; k <= in; k++) {
                    int to = k < in ? hl[row[k]] : w;
                    if (to > x && n + 4 <= gaps.length) {
                        gaps[n++] = x;
                        gaps[n++] = y0;
                        gaps[n++] = to;
                        gaps[n++] = y1;
                    }
                    if (k < in) x = Math.max(x, hr[row[k]]);
                }
            }
            return n;
        }

        @Override
        public void onDrawOver(@NonNull Canvas c, @NonNull RecyclerView rv, @NonNull RecyclerView.State state) {
            if (!on || above == null) return;
            over.setShader(above);
            c.drawRect(0, 0, rv.getWidth(), 13 * d, over);
            over.setShader(below);
            c.drawRect(0, rv.getHeight() - 9 * d, rv.getWidth(), rv.getHeight(), over);
        }
    }

    // ── the wood ─────────────────────────────────────────────────────────

    /** The frame's wood: the upper rail (dark, behind the title and the doors) or the ledge the film lies on (lit). */
    static final class Wood extends Drawable {
        private final StoryBoardMaterials m;
        private final boolean rail;
        private final float d, shift;
        private final Paint p = new Paint(Paint.FILTER_BITMAP_FLAG | Paint.DITHER_FLAG);
        private static final android.graphics.ColorFilter DARK = new android.graphics.LightingColorFilter(0xFF4C4947, 0x00060301);
        private Bitmap woodOf;
        private BitmapShader wood;
        private Shader shade, lit;

        Wood(@NonNull Context c, boolean rail, float shiftDp) {
            m = StoryBoardMaterials.of(c);
            this.rail = rail;
            d = c.getResources().getDisplayMetrics().density;
            shift = shiftDp * d;
        }

        @Override
        protected void onBoundsChange(@NonNull Rect b) {
            if (rail) {
                shade = StoryBoardMaterials.lin(0, b.top, 0, b.bottom, new float[]{0, 1},
                        new int[]{StoryBoardMaterials.rgba(8, 4, 2, .8f), StoryBoardMaterials.rgba(8, 4, 2, .62f)});
            } else {
                shade = StoryBoardMaterials.lin(b.left, b.top, b.right, b.bottom, new float[]{0, .4f, 1}, new int[]{
                        StoryBoardMaterials.rgba(255, 214, 150, .13f), StoryBoardMaterials.rgba(40, 18, 6, .06f), StoryBoardMaterials.rgba(10, 4, 0, .42f)});
                lit = StoryBoardMaterials.lin(0, b.top, 0, b.top + 4 * d, new float[]{0, .4f, 1}, new int[]{
                        StoryBoardMaterials.rgba(255, 226, 178, .62f), StoryBoardMaterials.rgba(255, 226, 178, .2f), StoryBoardMaterials.rgba(255, 226, 178, 0)});
            }
        }

        @Override
        public void draw(@NonNull Canvas c) {
            Rect b = getBounds();
            Bitmap t = m.wood();
            if (t == null) {
                p.setShader(null);
                p.setColor(0xFF6E4A2E);
                c.drawRect(b, p);
            } else {
                if (woodOf != t) {
                    woodOf = t;
                    wood = new BitmapShader(t, Shader.TileMode.REPEAT, Shader.TileMode.REPEAT);
                    Matrix mx = new Matrix();
                    mx.setScale(d / m.tk, d / m.tk);
                    mx.postTranslate(0, shift);
                    wood.setLocalMatrix(mx);
                }
                p.setShader(wood);
                // the rail is the wood in shade: darkened as it is painted, not by a second coat over it
                p.setColorFilter(rail ? DARK : null);
                c.drawRect(b, p);
                p.setColorFilter(null);
            }
            if (shade == null) onBoundsChange(b);
            if (!rail || t == null) {
                p.setShader(shade);
                c.drawRect(b, p);
            }
            p.setShader(null);
            if (rail) {
                p.setColor(StoryBoardMaterials.rgba(255, 214, 160, .2f));
                c.drawRect(b.left, b.bottom - 2.4f * d, b.right, b.bottom - 1.6f * d, p);
                p.setColor(StoryBoardMaterials.rgba(0, 0, 0, .6f));
                c.drawRect(b.left, b.bottom - 1.4f * d, b.right, b.bottom, p);
            } else {
                p.setShader(lit);
                c.drawRect(b.left, b.top, b.right, b.top + 4 * d, p);
            }
        }

        @Override public void setAlpha(int a) { }
        @Override public void setColorFilter(@Nullable ColorFilter f) { }
        @Override public int getOpacity() { return PixelFormat.OPAQUE; }
    }

    // ── small paper things ───────────────────────────────────────────────

    /** A card's place in the story: a round paper sticker, so that it reads as stuck on and not as something to press. */
    static final class Sticker extends Drawable {
        private final StoryBoardMaterials m;
        private final float d;
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
        private final RectF r = new RectF();
        private Shader lightOn, grain;
        private Bitmap grainOf;

        /** The room left round the sticker for its shadow, in px: the view's padding. */
        static int room(@NonNull Context c) {
            return Math.round(dp(c, 3));
        }

        /** The house blue as printed on matt paper (the film's frames), and a dot of brown paper for the cards. */
        static final int BLUE = 0xFF5CC3D2, PAPER = 0xFFD8B682;
        private final int colour;

        Sticker(@NonNull Context c) {
            this(c, BLUE);
        }

        Sticker(@NonNull Context c, int colour) {
            m = StoryBoardMaterials.of(c);
            d = c.getResources().getDisplayMetrics().density;
            this.colour = colour;
        }

        @Override
        protected void onBoundsChange(@NonNull Rect b) {
            lightOn = StoryBoardMaterials.lin(b.left, b.top, b.right, b.bottom, new float[]{0, .35f, .75f, 1}, new int[]{
                    StoryBoardMaterials.rgba(255, 255, 255, .28f), StoryBoardMaterials.rgba(255, 255, 255, 0),
                    StoryBoardMaterials.rgba(0, 50, 70, 0), StoryBoardMaterials.rgba(0, 50, 70, .28f)});
        }

        @Override
        public void draw(@NonNull Canvas c) {
            Rect b = getBounds();
            float in = 3 * d;
            r.set(b.left + in, b.top + in, b.right - in, b.bottom - in);
            float rad = r.height() / 2;
            p.setShader(null);
            for (int i = 3; i >= 1; i--) {   // a soft shadow, lower right
                float g = i * .55f * d;
                p.setColor(StoryBoardMaterials.rgba(12, 6, 2, .17f));
                c.drawRoundRect(r.left - g + .8f * d, r.top - g + 1.3f * d, r.right + g + .8f * d, r.bottom + g + 1.3f * d, rad + g, rad + g, p);
            }
            p.setColor(colour);
            c.drawRoundRect(r, rad, rad, p);
            Bitmap t = m.grain();
            if (t != null) {
                if (grainOf != t) {
                    grainOf = t;
                    grain = new BitmapShader(t, Shader.TileMode.REPEAT, Shader.TileMode.REPEAT);
                }
                p.setShader(grain);
                c.drawRoundRect(r, rad, rad, p);
            }
            if (lightOn == null) onBoundsChange(b);
            p.setShader(lightOn);
            c.drawRoundRect(r, rad, rad, p);
        }

        @Override public void setAlpha(int a) { }
        @Override public void setColorFilter(@Nullable ColorFilter f) { }
        @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
    }

    /** A stroke of yellow highlighter under a tag, drawn freehand: not quite straight. */
    static final class Highlighter extends Drawable {
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path path = new Path();

        Highlighter() {
            p.setColor(StoryBoardMaterials.rgba(255, 205, 64, .55f));
        }

        @Override
        protected void onBoundsChange(@NonNull Rect b) {
            float h = b.height(), cx = b.exactCenterX();
            path.rewind();
            path.moveTo(b.left, b.top + h * .1f);
            path.quadTo(cx, b.top - h * .03f, b.right, b.top + h * .15f);
            path.lineTo(b.right - h * .1f, b.bottom - h * .05f);
            path.quadTo(cx, b.bottom + h * .05f, b.left + h * .07f, b.bottom - h * .07f);
            path.close();
        }

        @Override public void draw(@NonNull Canvas c) { c.drawPath(path, p); }
        @Override public void setAlpha(int a) { }
        @Override public void setColorFilter(@Nullable ColorFilter f) { }
        @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
    }

    /** Over a photo: the shine of its surface from the upper left, and the print's own edge. */
    static final class Gloss extends Drawable {
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path lit = new Path();
        private final float d;
        private Shader shine;

        Gloss(@NonNull Context c) {
            d = c.getResources().getDisplayMetrics().density;
        }

        @Override
        protected void onBoundsChange(@NonNull Rect b) {
            shine = StoryBoardMaterials.lin(b.left, b.top, b.left + b.width() * .9f, b.bottom, new float[]{0, .3f, .31f, 1}, new int[]{
                    StoryBoardMaterials.rgba(255, 255, 255, .22f), StoryBoardMaterials.rgba(255, 255, 255, .05f),
                    StoryBoardMaterials.rgba(255, 255, 255, 0), StoryBoardMaterials.rgba(255, 255, 255, 0)});
            // the shine ends a third of the way along: only that corner is painted, not the whole photo
            float gx = b.width() * .9f, gy = b.height(), k = .32f * (gx * gx + gy * gy);
            lit.rewind();
            lit.moveTo(b.left, b.top);
            lit.lineTo(Math.min(b.right, b.left + k / gx), b.top);
            if (k / gx > b.width()) lit.lineTo(b.right, b.top + (k - gx * b.width()) / gy);
            if (k / gy > b.height()) lit.lineTo(b.left + (k - gy * b.height()) / gx, b.bottom);
            lit.lineTo(b.left, Math.min(b.bottom, b.top + k / gy));
            lit.close();
        }

        @Override
        public void draw(@NonNull Canvas c) {
            Rect b = getBounds();
            if (shine == null) onBoundsChange(b);
            p.setStyle(Paint.Style.FILL);
            p.setColor(0xFF000000);
            p.setShader(shine);
            c.drawPath(lit, p);
            p.setShader(null);
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(.8f * d);
            p.setColor(StoryBoardMaterials.rgba(60, 40, 15, .42f));
            float e = .4f * d;
            c.drawRect(b.left + e, b.top + e, b.right - e, b.bottom - e, p);
        }

        @Override public void setAlpha(int a) { }
        @Override public void setColorFilter(@Nullable ColorFilter f) { }
        @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
    }

    // ── nothing pinned yet ───────────────────────────────────────────────

    /**
     * What the board says when it has nothing to show: a sticky note with the words in our hand (the phone's letters
     * when a letter is missing). On a board with nothing pinned yet it lies on bare cork, paler where cards hung before,
     * with a spare pin or two and a scrap of tape.
     */
    static final class EmptyNote extends View {
        private final StoryBoardMaterials m;
        private final float d;
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
        private final TextPaint letters = new TextPaint(Paint.ANTI_ALIAS_FLAG);
        private String words = "";
        private boolean bare;
        private StaticLayout typed;

        EmptyNote(@NonNull Context c) {
            super(c);
            m = StoryBoardMaterials.of(c);
            d = c.getResources().getDisplayMetrics().density;
            letters.setTypeface(Type.body(c, Type.MEDIUM));
            letters.setColor(StoryBoardMaterials.NOTE_INK);
            m.tell(this);
        }

        /** @param bare only the note: a search that found nothing, or no board at all */
        void say(@NonNull String words, boolean bare) {
            this.words = words;
            this.bare = bare;
            typed = null;
            setContentDescription(words);
            invalidate();
        }

        private static final float[][] HUNG = {{.06f, .03f, .4f, .25f, -1.4f}, {.55f, .055f, .37f, .24f, 1.2f}, {.08f, .7f, .38f, .25f, 1f}, {.56f, .73f, .37f, .23f, -1.6f}};

        @Override
        protected void onDraw(@NonNull Canvas c) {
            int W = getWidth(), H = getHeight();
            if (W == 0 || H == 0) return;
            if (!bare) {
                for (int n = 0; n < HUNG.length; n++) {   // paler where a card kept the light off the cork
                    float[] b = HUNG[n];
                    float w = W * b[2], hh = H * b[3], x = W * b[0], y = H * b[1];
                    c.save();
                    c.rotate(b[4], x + w / 2, y);
                    p.setShader(null);
                    for (int i = 0; i < 7; i++) {   // soft at its edge: a patch the sun left, not a box
                        p.setColor(StoryBoardMaterials.rgba(255, 222, 168, .02f));
                        float g = (i - 3) * 2.4f * d;
                        c.drawRoundRect(x + g, y + g, x + w - g, y + hh - g, 2 * d, 2 * d, p);
                    }
                    for (float[] q : new float[0][]) {   // (the holes its pins left read as dirt on a phone: none)
                        float hx = x + w / 2 + q[0] * (n + 1) * .6f * d, hy = y + q[1] * d;
                        p.setColor(StoryBoardMaterials.rgba(32, 14, 2, .75f));
                        c.drawOval(hx - 1.1f * d, hy - .9f * d, hx + 1.1f * d, hy + .9f * d, p);
                        p.setColor(StoryBoardMaterials.rgba(255, 226, 180, .4f));
                        c.drawRect(hx + .5f * d, hy + .6f * d, hx + 1.3f * d, hy + 1.1f * d, p);
                    }
                    c.restore();
                }
                p.setColor(0xFFFFFFFF);
                StoryBoardMaterials.Piece tape = m.tape(2), red = m.pin(StoryBoardMaterials.PIN_RED), ivory = m.pin(StoryBoardMaterials.PIN_IVORY);
                if (tape != null) {
                    c.save();
                    c.rotate(14, W * .76f, H * .1f);
                    tape.draw(c, W * .76f, H * .1f, p);
                    c.restore();
                }
                if (red != null) red.draw(c, W * .16f, H * .84f, p);
                if (ivory != null) ivory.draw(c, W * .245f, H * .865f, p);
            }
            float fs = getResources().getConfiguration().fontScale;
            String s = StoryBoardHand.plain(words);
            boolean own = StoryBoardHand.has(s);
            int w = Math.round(Math.min(330 * d, W * .74f)), padX = Math.round(18 * d), top = Math.round(26 * d), bottom = Math.round(34 * d);
            float px = 23.5f * d * (1 + (fs - 1) * .62f);
            int inner = w - 2 * padX, th;
            while (true) {   // the letters get smaller until the note fits the board
                if (own) th = (int) Math.ceil(StoryBoardHand.heightOf(s, inner, px));
                else {
                    letters.setTextSize(px * .8f);
                    typed = StaticLayout.Builder.obtain(words, 0, words.length(), letters, inner)
                            .setAlignment(Layout.Alignment.ALIGN_NORMAL).setLineSpacing(0, 1.25f).build();
                    th = typed.getHeight();
                }
                if (top + th + bottom <= H * .9f || px <= 11 * d) break;
                px *= .92f;
            }
            int h = Math.max(Math.round(w * .72f), top + th + bottom);
            float x = (W - w) / 2f, y = Math.max(4 * d, (H - h) * .42f);
            c.save();
            c.rotate(-1.3f, x + w / 2f, y);
            StoryBoardMaterials.Piece note = m.note(w, h, 0);
            p.setShader(null);
            p.setColor(0xFFFFFFFF);
            if (note != null) note.draw(c, x, y, p);
            else {
                p.setColor(StoryBoardMaterials.NOTE[0][0]);
                c.drawRect(x, y, x + w, y + h, p);
            }
            if (own) {
                p.setColor(StoryBoardMaterials.NOTE_INK);
                c.drawBitmap(StoryBoardHand.words(s, inner, th + Math.round(px * .4f), px, 31), x + padX, y + top, p);
            } else if (typed != null) {
                c.translate(x + padX, y + top);
                typed.draw(c);
            }
            c.restore();
        }
    }
}
