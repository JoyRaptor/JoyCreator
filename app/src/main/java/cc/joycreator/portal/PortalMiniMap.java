package cc.joycreator.portal;

import android.animation.ValueAnimator;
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
import android.view.animation.DecelerateInterpolator;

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
    private static final int GLOW = 12;
    private static final float RESTING = 0.6f, HELD = 1.25f;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final RectF all = new RectF(), part = new RectF();
    private final Path shape = new Path();
    private int colour = 0xFF8FA8FF;
    private final Runnable copy = this::copy;
    private final Runnable rest = () -> animate().alpha(RESTING).setDuration(400);
    private final Runnable leave = this::leave;
    private boolean wanted, held;
    /** How far it has turned into something held, 0 to 1. */
    private float hold;
    private ValueAnimator holding, gliding;
    /** Where the finger went down on the glass, and what it means there. */
    private float rawX, rawY;
    private double takeU, takeV, goalU, goalV;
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
    void set(boolean on, double[] now) {
        boolean moved = !java.util.Arrays.equals(seen, now);
        seen = now;
        if (on != wanted) {
            wanted = on;
            if (on) come();
            else main.postDelayed(leave, 400);      // so it does not blink while two fingers play
        } else if (on && moved) {
            wake();
        }
        if (getVisibility() == VISIBLE) invalidate();
    }

    private void come() {
        main.removeCallbacks(leave);
        corner();
        if (getVisibility() != VISIBLE) {
            setAlpha(0);
            setScaleX(0.92f);
            setScaleY(0.92f);
            setVisibility(VISIBLE);
            main.removeCallbacks(copy);
            post(copy);
        }
        animate().withEndAction(null).alpha(1).scaleX(1).scaleY(1).setDuration(160)
                .setInterpolator(new DecelerateInterpolator());
        restLater();
    }

    private void leave() {
        if (wanted) return;
        main.removeCallbacks(rest);
        animate().alpha(0).setDuration(120).withEndAction(() -> {
            if (wanted) return;
            setVisibility(GONE);
            main.removeCallbacks(copy);
            small = null;
        });
    }

    /** It grows out of its lower right corner, where it stands. */
    private void corner() {
        setPivotX(getWidth() - room(getContext()));
        setPivotY(getHeight() - room(getContext()));
    }

    @Override protected void onSizeChanged(int w, int h, int oldW, int oldH) {
        corner();
    }

    private void wake() {
        if (getAlpha() < 1) animate().withEndAction(null).alpha(1).setDuration(80);
        restLater();
    }

    private void restLater() {
        main.removeCallbacks(rest);
        if (!held) main.postDelayed(rest, 3000);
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
        main.removeCallbacksAndMessages(null);
        if (holding != null) holding.cancel();
        if (gliding != null) gliding.cancel();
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
        paint.setColor(0xFF000000);                 // a soft shadow, so that it stands off a bright picture
        for (int i = 1; i <= 4; i++) {
            paint.setAlpha(28);
            paint.setStrokeWidth(i * 4 * d);
            c.save();
            c.translate(0, 3 * d);
            c.drawRoundRect(all, round, round, paint);
            c.restore();
        }
        float[] wide = {20, 12, 6}, strong = {0.05f, 0.08f, 0.12f};
        for (int i = 0; i < 3; i++) {               // the light around it, in the computer's own colour
            paint.setColor(colour);
            paint.setAlpha(Math.round(255 * strong[i] * (1 + hold / 2)));
            paint.setStrokeWidth(wide[i] * d);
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
        float in = 1.5f * d, inner = 4 * d;
        float growX = Math.max(0, 16 * d - part.width()) / 2, growY = Math.max(0, 12 * d - part.height()) / 2;
        part.inset(-growX, -growY);
        if (part.intersect(all.left + in, all.top + in, all.right - in, all.bottom - in)) {
            shape.rewind();                         // what is out of sight steps back
            shape.setFillType(Path.FillType.EVEN_ODD);
            shape.addRect(all, Path.Direction.CW);
            shape.addRoundRect(part, inner, inner, Path.Direction.CW);
            paint.setColor(0xFF05030F);
            paint.setAlpha(Math.round(255 * (0.45f - 0.2f * hold)));
            c.drawPath(shape, paint);
            shape.setFillType(Path.FillType.WINDING);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(4 * d);            // a dark line outside the white, or it is lost on a white page
            paint.setColor(0x9905030F);
            c.drawRoundRect(part, inner, inner, paint);
            paint.setStrokeWidth(2 * d);
            paint.setColor(0xFFFFFFFF);
            c.drawRoundRect(part, inner, inner, paint);
        }
        c.restore();
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth((1.8f + 0.6f * hold) * d);
        paint.setColor(colour);
        paint.setAlpha(242);
        c.drawRoundRect(all, round, round, paint);
        paint.setAlpha(255);
    }

    @SuppressLint("ClickableViewAccessibility")
    @Override public boolean onTouchEvent(MotionEvent e) {
        float room = room(getContext()), w = getWidth() - 2 * room, h = getHeight() - 2 * room;
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN: {
                rawX = e.getRawX();
                rawY = e.getRawY();
                double u = in((e.getX() - room) / w), v = in((e.getY() - room) / h);
                double midU = (seen[0] + seen[2]) / 2, midV = (seen[1] + seen[3]) / 2;
                boolean carried = u >= seen[0] && u <= seen[2] && v >= seen[1] && v <= seen[3];
                goalU = takeU = carried ? midU : u;  // taken where it is, or sent to the finger
                goalV = takeV = carried ? midV : v;
                if (gliding != null) gliding.cancel();
                if (!carried) glide(midU, midV);
                hold(true);
                return true;
            }
            case MotionEvent.ACTION_MOVE:           // on the glass, for it grows under the finger meanwhile
                goalU = in(takeU + (e.getRawX() - rawX) / (w * HELD));
                goalV = in(takeV + (e.getRawY() - rawY) / (h * HELD));
                if (gliding == null || !gliding.isRunning()) go.to(goalU, goalV);
                return true;
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                main.postDelayed(() -> hold(false), 250);
                return true;
            default:
                return true;
        }
    }

    private static double in(double x) {
        return Math.max(0, Math.min(1, x));
    }

    private void glide(double fromU, double fromV) {
        gliding = ValueAnimator.ofFloat(0, 1);
        gliding.setDuration(160);
        gliding.setInterpolator(new DecelerateInterpolator());
        gliding.addUpdateListener(a -> {
            float t = (float) a.getAnimatedValue();
            go.to(fromU + (goalU - fromU) * t, fromV + (goalV - fromV) * t);
        });
        gliding.start();
    }

    private void hold(boolean on) {
        main.removeCallbacksAndMessages(null);      // an earlier letting go, the rest
        if (getVisibility() == VISIBLE) main.postDelayed(copy, COPY_MS);
        held = on;
        if (!wanted) main.postDelayed(leave, 400);
        corner();
        if (on) animate().withEndAction(null).alpha(1).setDuration(80);
        if (holding != null) holding.cancel();
        holding = ValueAnimator.ofFloat(hold, on ? 1 : 0);
        holding.setDuration(120);
        holding.addUpdateListener(a -> {
            hold = (float) a.getAnimatedValue();
            setScaleX(1 + (HELD - 1) * hold);
            setScaleY(1 + (HELD - 1) * hold);
            invalidate();
        });
        holding.start();
        restLater();
    }
}
