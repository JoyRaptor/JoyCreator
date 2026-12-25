package com.fadcam.ui.livepage;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.view.View;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.fadcam.R;
import com.fadcam.ui.faditor.SheetKit;
import com.fadcam.ui.faditor.Studio;

/**
 * This phone's screen as a recording will show it: in the film's shape, stamped. Where the shapes differ, black where the
 * screen does not reach, or the film filled and what is cut off hanging over it at half strength, as over Studio's canvas.
 */
final class ScreenLookView extends View {
    /** The apps on a made-up home screen, in the rooms' own colours. */
    private static final int[] APPS = {Studio.ROOM_CAPTURE, Studio.ROOM_VIZ, Studio.ROOM_STUDIO, Studio.ROOM_TEXTLAB, Studio.ROOM_AVATAR};

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG), picture = new Paint(Paint.FILTER_BITMAP_FLAG | Paint.ANTI_ALIAS_FLAG),
            words = new Paint(Paint.ANTI_ALIAS_FLAG), name = new Paint(Paint.ANTI_ALIAS_FLAG),
            rim = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF film = new RectF(), screen = new RectF(), still = new RectF();
    private final Path round = new Path();
    @Nullable private Bitmap shot;
    private int filmW = 1080, filmH = 1920, screenW = 1080, screenH = 1920;
    @NonNull private String stamp = "";
    @Nullable private Bitmap wave;
    private final float edgeDp;
    private boolean fill;

    ScreenLookView(Context c) {
        this(c, 10);
    }

    /** @param edgeDp left free around the picture */
    ScreenLookView(Context c, float edgeDp) {
        super(c);
        this.edgeDp = edgeDp;
        name.setTextAlign(Paint.Align.CENTER);
        words.setColor(Color.WHITE);
        words.setFakeBoldText(true);
        try {
            words.setTypeface(Typeface.createFromAsset(c.getAssets(), "ubuntu_regular.ttf"));
        } catch (RuntimeException ignored) { }
    }

    void shot(@Nullable Bitmap b) {
        shot = b == null || plain(b) ? null : b;
        invalidate();
    }

    /** One dark colour all over says nothing about what is filmed. */
    private static boolean plain(@NonNull Bitmap b) {
        int least = 255, most = 0;
        for (int y = 1; y < 24; y++) {
            for (int x = 1; x < 12; x++) {
                int p = b.getPixel(x * (b.getWidth() - 1) / 12, y * (b.getHeight() - 1) / 24), g = Color.green(p);
                least = Math.min(least, g);
                most = Math.max(most, g);
            }
        }
        return most - least < 12;
    }

    void film(int w, int h, int screenAcross, int screenDown) {
        filmW = w;
        filmH = h;
        screenW = screenAcross;
        screenH = screenDown;
        invalidate();
    }

    void fill(boolean on) {
        if (fill == on) return;
        fill = on;
        invalidate();
    }

    /** The sound's own picture along the film's foot, as high as the recorder draws it (GLWatermarkRenderer). */
    void wave(@Nullable Bitmap b) {
        if (wave == b) return;
        wave = b;
        invalidate();
    }

    /** The film is filled, and its shape is another than the screen's. */
    private boolean cuts() {
        return fill && Math.abs(filmW * (float) screenH / (filmH * (float) screenW) - 1f) >= 0.02f;
    }

    void stamp(@NonNull String now) {
        if (now.equals(stamp)) return;
        stamp = now;
        invalidate();
    }

    /** The biggest place of this shape in the middle of {@code in}. */
    private static void fit(RectF out, float w, float h, float l, float t, float r, float b) {
        float k = Math.min((r - l) / w, (b - t) / h), cx = (l + r) / 2f, cy = (t + b) / 2f;
        out.set(cx - w * k / 2f, cy - h * k / 2f, cx + w * k / 2f, cy + h * k / 2f);
    }

    @Override protected void onDraw(@NonNull Canvas c) {
        float edge = SheetKit.dp(getContext(), edgeDp), corner = SheetKit.dp(getContext(), Math.min(8f, edgeDp * 0.8f));
        // On the page its words stand under it, or they would hide what is cut off there.
        float low = getHeight() - (edgeDp >= 10 ? SheetKit.dp(getContext(), 42) : edge);
        boolean cuts = cuts();
        if (cuts) {
            fit(screen, screenW, screenH, edge, edge, getWidth() - edge, low);
            fit(film, filmW, filmH, screen.left, screen.top, screen.right, screen.bottom);
            round.reset();
            round.addRoundRect(screen, corner, corner, Path.Direction.CW);
            c.save();
            c.clipPath(round);
            c.saveLayerAlpha(screen, LivePage.CUT_ALPHA);
            screen(c, false);
            c.restore();
            c.restore();
        } else {
            fit(film, filmW, filmH, edge, edge, getWidth() - edge, low);
            fit(screen, screenW, screenH, film.left, film.top, film.right, film.bottom);
        }
        c.save();
        round.reset();
        round.addRoundRect(film, corner, corner, Path.Direction.CW);
        c.clipPath(round);
        fill(c, film, Color.BLACK);
        screen(c, true);
        if (wave != null) {
            still.set(film.left, film.bottom - film.height() * 0.18f, film.right, film.bottom);
            c.drawBitmap(wave, null, still, picture);
        }
        c.restore();
        // Black film on a dark canvas: a hairline says where it ends.
        rim.setStyle(Paint.Style.STROKE);
        rim.setStrokeWidth(SheetKit.dp(getContext(), 1));
        rim.setColor(Studio.INK_OFF);
        c.drawPath(round, rim);
        c.save();
        c.clipPath(round);
        c.translate(film.left, film.top);
        c.scale(film.width() / filmW, film.width() / filmW);
        stamp(c);
        c.restore();
    }

    private void fill(Canvas c, RectF where, int colour) {
        paint.setColor(colour);
        c.drawRect(where, paint);
    }

    private void screen(Canvas c, boolean named) {
        if (shot != null) {
            fill(c, screen, Studio.RAISED);
            fit(still, shot.getWidth(), shot.getHeight(), screen.left, screen.top, screen.right, screen.bottom);
            c.drawBitmap(shot, null, still, picture);
            return;
        }
        any(c);
        if (named && edgeDp >= 10) {
            name.setColor(Color.WHITE);
            name.setTypeface(Typeface.DEFAULT_BOLD);
            name.setTextSize(SheetKit.dp(getContext(), 13));
            name.setShadowLayer(SheetKit.dp(getContext(), 3), 0, 0, 0xAA000000);
            c.drawText(getContext().getString(R.string.screen_page_yours), screen.centerX(), screen.centerY(), name);
        }
    }

    /** No picture of the person's own: a home screen of apps, bright to the very edges, so what is cut off is plain to see. */
    private void any(Canvas c) {
        paint.setShader(new LinearGradient(screen.left, screen.top, screen.right, screen.bottom, HomeLook.PAPER, null, Shader.TileMode.CLAMP));
        c.drawRect(screen, paint);
        paint.setShader(null);
        float across = Math.min(screen.width(), screen.height()), side = across * 0.15f, gap = across * 0.07f, step = side + gap;
        int cols = (int) ((screen.width() - gap) / step), rows = (int) ((screen.height() - gap) / step);
        float left = screen.centerX() - (cols * step - gap) / 2f, top = screen.centerY() - (rows * step - gap) / 2f;
        for (int y = 0; y < rows; y++) {
            if (Math.abs(top + y * step + side / 2f - screen.centerY()) < step * 0.9f) continue;       // room for the words
            for (int x = 0; x < cols; x++) {
                paint.setColor(APPS[(y * 3 + x) % APPS.length]);
                float l = left + x * step, t = top + y * step;
                c.drawRoundRect(l, t, l + side, t + side, side * 0.28f, side * 0.28f, paint);
            }
        }
    }

    /** As the recorder writes it (GLWatermarkRenderer.updateWatermarkTexture), in the film's own pixels. */
    private void stamp(Canvas c) {
        if (stamp.isEmpty()) return;
        float size = Math.max(16f, Math.min(48f, filmW * 0.020f)), pad = Math.max(14f, filmW * 0.012f);
        words.setTextSize(size);
        words.setShadowLayer(2.5f, 0f, 1.5f, Color.BLACK);
        Paint.FontMetrics m = words.getFontMetrics();
        float line = m.descent - m.ascent + Math.max(4f, size * 0.12f);
        float y = filmH * 0.03f + Math.max(6f, pad * 0.5f) + pad - m.ascent;
        for (String s : stamp.split("\n")) {
            c.drawText(s, pad, y, words);
            y += line;
        }
    }
}
