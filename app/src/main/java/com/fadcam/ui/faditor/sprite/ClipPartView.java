package com.fadcam.ui.faditor.sprite;

import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.RectF;
import android.view.MotionEvent;
import android.view.View;

import androidx.annotation.NonNull;

/** P059: the clip as a strip of pictures with an end to drag on either side; what is outside them is faded. */
@SuppressLint("ViewConstructor")
final class ClipPartView extends View {
    static final int PICTURES = 8;

    interface Listener { void onPart(long fromMs, long toMs, boolean done); }

    private final Listener listener;
    private final Bitmap[] pics = new Bitmap[PICTURES];
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final Rect src = new Rect();
    private final RectF dst = new RectF();
    private final float d;
    private long duration, from, to;
    private boolean start, dragging;

    ClipPartView(@NonNull Context c, @NonNull Listener l) {
        super(c);
        listener = l;
        d = c.getResources().getDisplayMetrics().density;
    }

    void clip(long durationMs) {
        duration = durationMs;
        from = 0;
        to = durationMs;
        invalidate();
    }

    void picture(int i, @NonNull Bitmap b) {
        pics[i] = b;
        invalidate();
    }

    private float edge() { return 14 * d; }

    /** Where a moment lies on the strip. */
    float xOf(long ms) {
        return edge() + (getWidth() - 2 * edge()) * (duration <= 0 ? 0 : ms / (float) duration);
    }

    private long msAt(float x) {
        float w = getWidth() - 2 * edge();
        return w <= 0 ? 0 : Math.round(duration * (double) ((x - edge()) / w));
    }

    @Override protected void onMeasure(int w, int h) {
        setMeasuredDimension(MeasureSpec.getSize(w), Math.round(56 * d));
    }

    @Override protected void onDraw(@NonNull Canvas c) {
        float top = 4 * d, bottom = getHeight() - top, w = (getWidth() - 2 * edge()) / PICTURES;
        paint.setStyle(Paint.Style.FILL);
        for (int i = 0; i < PICTURES; i++) {
            dst.set(edge() + i * w, top, edge() + (i + 1) * w, bottom);
            Bitmap b = pics[i];
            if (b == null) {
                paint.setColor(SpriteTheme.CONTROL);
                c.drawRect(dst, paint);
                continue;
            }
            float want = dst.width() / dst.height(), is = b.getWidth() / (float) b.getHeight();   // filled, the middle of the frame
            int cw = is > want ? Math.round(b.getHeight() * want) : b.getWidth(), ch = is > want ? b.getHeight() : Math.round(b.getWidth() / want);
            src.set((b.getWidth() - cw) / 2, (b.getHeight() - ch) / 2, (b.getWidth() + cw) / 2, (b.getHeight() + ch) / 2);
            paint.setColor(0xFFFFFFFF);
            c.drawBitmap(b, src, dst, paint);
        }
        if (duration <= 0) return;
        float a = xOf(from), z = xOf(to);
        paint.setColor(0xB3000000);
        c.drawRect(edge(), top, a, bottom, paint);
        c.drawRect(z, top, getWidth() - edge(), bottom, paint);
        paint.setColor(SpriteTheme.SELECTED);
        c.drawRect(a, top - 2 * d, z, top, paint);
        c.drawRect(a, bottom, z, bottom + 2 * d, paint);
        for (int i = 0; i < 2; i++) {                              // the two ends, outside the part so they cover none of it
            float x0 = i == 0 ? a - 12 * d : z;
            dst.set(x0, top - 2 * d, x0 + 12 * d, bottom + 2 * d);
            paint.setColor(SpriteTheme.SELECTED);
            c.drawRoundRect(dst, 4 * d, 4 * d, paint);
            paint.setColor(SpriteTheme.BG);
            c.drawRect(x0 + 5 * d, getHeight() / 2f - 7 * d, x0 + 7 * d, getHeight() / 2f + 7 * d, paint);
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    @Override public boolean onTouchEvent(@NonNull MotionEvent e) {
        if (duration <= 0) return false;
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                start = VideoFramePlan.takesStart(e.getX(), xOf(from), xOf(to));
                dragging = true;
                getParent().requestDisallowInterceptTouchEvent(true);
                return true;
            case MotionEvent.ACTION_MOVE:
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                if (!dragging) return true;
                boolean last = e.getActionMasked() != MotionEvent.ACTION_MOVE;
                if (e.getActionMasked() != MotionEvent.ACTION_CANCEL) {
                    long[] p = VideoFramePlan.drag(from, to, duration, start, msAt(e.getX()));
                    from = p[0];
                    to = p[1];
                }
                if (last) dragging = false;
                listener.onPart(from, to, last);
                invalidate();
                return true;
            default:
                return true;
        }
    }
}
