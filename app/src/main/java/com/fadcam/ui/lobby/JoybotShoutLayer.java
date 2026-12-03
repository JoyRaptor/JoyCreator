package com.fadcam.ui.lobby;

import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.os.SystemClock;
import android.view.ViewGroup;

import androidx.annotation.NonNull;

import java.util.ArrayList;
import java.util.List;

/**
 * Draws what Joybot leaves behind when he is flicked (letters, whole words, words on a wall; {@link JoybotShouts}) over his
 * parent, in the parent's coordinates, using the parent's overlay so nothing is laid out. It removes itself when the last
 * drop has faded. Runs on the frame clock, so it plays with animations off.
 */
final class JoybotShoutLayer extends Drawable {
    private final ViewGroup parent;
    private final float dp;
    private final List<JoybotShouts.Drop> drops = new ArrayList<>();
    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG), edge = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Rect bounds = new Rect();
    private boolean attached;

    JoybotShoutLayer(@NonNull ViewGroup parent, float dp) {
        this.parent = parent;
        this.dp = dp;
        fill.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.BOLD));
        fill.setTextAlign(Paint.Align.CENTER);
        edge.setTypeface(fill.getTypeface());
        edge.setTextAlign(Paint.Align.CENTER);
        edge.setStyle(Paint.Style.STROKE);
        edge.setStrokeJoin(Paint.Join.ROUND);
    }

    @NonNull ViewGroup parent() { return parent; }

    void add(@NonNull JoybotShouts.Drop d) {
        drops.add(d);
        if (!attached) {
            attached = true;
            parent.getOverlay().add(this);
        }
        parent.postInvalidateOnAnimation();
    }

    @Override
    public void draw(@NonNull Canvas canvas) {
        long now = SystemClock.uptimeMillis();
        int w = parent.getWidth(), h = parent.getHeight();
        for (int i = drops.size() - 1; i >= 0; i--) {
            JoybotShouts.Drop d = drops.get(i);
            if (!d.alive(now)) { drops.remove(i); continue; }
            float a = d.alpha(now), sc = d.scale(now);
            if (a <= 0f || sc <= 0f) continue;
            boolean word = d.text.length() > 1;
            float size = (d.pops ? 30f : word ? 34f : 26f) * dp * sc;
            fill.setTextSize(size);
            edge.setTextSize(size);
            edge.setStrokeWidth(4f * dp);
            // a wall word sits against its wall, not half off the screen
            float half = fill.measureText(d.text) / 2f + 6f * dp;
            float x = Math.max(half, Math.min(w - half, d.x));
            float y = Math.max(size, Math.min(h - 6f * dp, d.y + size * .35f));
            float drift = d.pops ? -(now - d.born) * .02f * dp : 0f;           // a wall word floats up a touch as it goes
            edge.setColor(android.graphics.Color.argb(Math.round(255 * a * .85f), 120, 10, 90));
            fill.setColor(android.graphics.Color.argb(Math.round(255 * a), 255, 214, 240));
            canvas.drawText(d.text, x, y + drift, edge);
            canvas.drawText(d.text, x, y + drift, fill);
        }
        if (drops.isEmpty()) {
            attached = false;
            parent.post(() -> { if (!attached) parent.getOverlay().remove(this); });
        } else {
            parent.postInvalidateOnAnimation();
        }
    }

    @Override public void setAlpha(int alpha) {}
    @Override public void setColorFilter(ColorFilter colorFilter) {}
    @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
}
