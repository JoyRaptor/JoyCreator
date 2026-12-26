package cc.joycreator.portal;

import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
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
    /** How far its light reaches, in dp. */
    private static final int GLOW = 9;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final RectF all = new RectF(), part = new RectF();
    private final Path shape = new Path();
    private int colour = 0xFF8FA8FF;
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
        int w = getWidth() - 2 * room(getContext()), h = getHeight() - 2 * room(getContext());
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

    /** The computer's own colour, as around its picture among the computers. */
    void colour(int c) {
        colour = c;
        invalidate();
    }

    /** Room around the picture for its glow. */
    static int room(Context c) {
        return PortalSkin.dp(c, GLOW);
    }

    @Override protected void onDraw(@NonNull Canvas c) {
        float d = getResources().getDisplayMetrics().density, round = 9 * d, room = room(getContext());
        all.set(room, room, getWidth() - room, getHeight() - room);
        paint.setStyle(Paint.Style.STROKE);
        for (int i = 3; i > 0; i--) {               // the soft light around it
            paint.setColor(colour);
            paint.setAlpha(20);
            paint.setStrokeWidth(i * 2 * GLOW / 3f * d);
            c.drawRoundRect(all, round, round, paint);
        }
        paint.setStyle(Paint.Style.FILL);
        shape.rewind();
        shape.addRoundRect(all, round, round, Path.Direction.CW);
        c.save();
        c.clipPath(shape);
        paint.setColor(PortalSkin.GROUND);
        c.drawRect(all, paint);
        if (small != null) c.drawBitmap(small, null, all, paint);
        part.set(all.left + (float) seen[0] * all.width(), all.top + (float) seen[1] * all.height(),
                all.left + (float) seen[2] * all.width(), all.top + (float) seen[3] * all.height());
        float in = 1.5f * d, inner = 5 * d;
        if (part.intersect(all.left + in, all.top + in, all.right - in, all.bottom - in)) {
            shape.rewind();                         // what is out of sight steps back
            shape.setFillType(Path.FillType.EVEN_ODD);
            shape.addRect(all, Path.Direction.CW);
            shape.addRoundRect(part, inner, inner, Path.Direction.CW);
            paint.setColor(0x9905030F);
            c.drawPath(shape, paint);
            shape.setFillType(Path.FillType.WINDING);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(1.5f * d);
            paint.setColor(0xFFFFFFFF);
            c.drawRoundRect(part, inner, inner, paint);
        }
        c.restore();
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(2 * d);
        paint.setColor(colour);
        c.drawRoundRect(all, round, round, paint);
        paint.setAlpha(255);
    }

    @SuppressLint("ClickableViewAccessibility")
    @Override public boolean onTouchEvent(MotionEvent e) {
        int action = e.getActionMasked();
        if (action == MotionEvent.ACTION_DOWN || action == MotionEvent.ACTION_MOVE) {
            float room = room(getContext());
            go.to(Math.max(0, Math.min(1, (e.getX() - room) / (getWidth() - 2 * room))),
                    Math.max(0, Math.min(1, (e.getY() - room) / (getHeight() - 2 * room))));
        }
        return true;
    }
}
