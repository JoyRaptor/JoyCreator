package cc.joycreator.portal;

import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.os.Handler;
import android.os.Looper;
import android.view.MotionEvent;
import android.view.PixelCopy;
import android.view.SurfaceView;
import android.view.View;

import androidx.annotation.NonNull;

/**
 * The whole far screen, small, while only a part of it is in sight: the lit frame is what is seen. Touch or drag on it
 * to go there. The small picture is a slow copy of the live one, taken only while this shows.
 */
final class PortalMiniMap extends View {

    interface Go {
        void to(double u, double v);
    }

    private static final long COPY_MS = 700;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final RectF all = new RectF(), part = new RectF();
    private final Runnable copy = this::copy;
    private final SurfaceView from;
    private final Go go;
    private double[] seen = {0, 0, 1, 1};
    private Bitmap small;
    private boolean copying;

    PortalMiniMap(Context c, SurfaceView from, Go go) {
        super(c);
        this.from = from;
        this.go = go;
        setVisibility(GONE);
        setContentDescription(c.getString(com.fadcam.R.string.portal_live_map));
    }

    /** Show it or not, with what is seen now. */
    void set(boolean on, double[] seen) {
        this.seen = seen;
        boolean was = getVisibility() == VISIBLE;
        if (on != was) {
            setVisibility(on ? VISIBLE : GONE);
            main.removeCallbacks(copy);
            if (on) copy.run();
            else small = null;
        }
        if (on) invalidate();
    }

    private void copy() {
        if (getVisibility() != VISIBLE || !isAttachedToWindow()) return;
        main.postDelayed(copy, COPY_MS);
        int w = getWidth(), h = getHeight();
        if (copying || w <= 0 || h <= 0 || !from.getHolder().getSurface().isValid()) return;
        Bitmap into = Bitmap.createBitmap(w, h, Bitmap.Config.RGB_565);
        try {
            copying = true;
            PixelCopy.request(from, into, result -> {
                copying = false;
                if (result != PixelCopy.SUCCESS || getVisibility() != VISIBLE) return;
                small = into;
                invalidate();
            }, main);
        } catch (IllegalArgumentException e) {      // the surface went away just now
            copying = false;
        }
    }

    @Override protected void onDetachedFromWindow() {
        main.removeCallbacks(copy);
        super.onDetachedFromWindow();
    }

    @Override protected void onDraw(@NonNull Canvas c) {
        float line = PortalSkin.dp(getContext(), 2), half = line / 2;
        all.set(half, half, getWidth() - half, getHeight() - half);
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(PortalSkin.GROUND);
        c.drawRect(all, paint);
        if (small != null) c.drawBitmap(small, null, all, paint);
        paint.setColor(0x8005030F);                 // what is out of sight steps back
        part.set((float) (seen[0] * getWidth()), (float) (seen[1] * getHeight()),
                (float) (seen[2] * getWidth()), (float) (seen[3] * getHeight()));
        c.drawRect(0, 0, getWidth(), part.top, paint);
        c.drawRect(0, part.bottom, getWidth(), getHeight(), paint);
        c.drawRect(0, part.top, part.left, part.bottom, paint);
        c.drawRect(part.right, part.top, getWidth(), part.bottom, paint);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(half);
        paint.setColor(PortalSkin.FAINT);
        c.drawRect(all, paint);
        part.intersect(all);
        paint.setStrokeWidth(line);
        paint.setColor(PortalSkin.PINK);
        c.drawRect(part, paint);
    }

    @SuppressLint("ClickableViewAccessibility")
    @Override public boolean onTouchEvent(MotionEvent e) {
        int action = e.getActionMasked();
        if (action == MotionEvent.ACTION_DOWN || action == MotionEvent.ACTION_MOVE) {
            go.to(Math.max(0, Math.min(1, e.getX() / getWidth())), Math.max(0, Math.min(1, e.getY() / getHeight())));
        }
        return true;
    }
}
