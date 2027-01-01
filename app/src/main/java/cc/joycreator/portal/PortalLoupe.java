package cc.joycreator.portal;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Shader;
import android.os.Handler;
import android.os.Looper;
import android.view.PixelCopy;
import android.view.SurfaceView;
import android.view.View;
import android.view.animation.DecelerateInterpolator;

import androidx.annotation.NonNull;
import androidx.core.graphics.PathParser;

/**
 * The spot being pointed at, large, in an upper corner; it goes to the other corner when the finger comes near. On its rim a
 * sign says what is there to take hold of, and lights up while it is held. It takes no touches and is there only while a finger
 * points.
 */
final class PortalLoupe extends View {

    interface Pointer {
        /** The far pointer, when it is to be seen: where in the picture the loupe's middle is, and how large the picture is in it. */
        void draw(Canvas c, float middleX, float middleY, double u, double v, double wide, double tall);
    }

    private static final int SIZE = 132, ROOM = 6, UNDER = 18, NEAR = 32;
    private static final long COPY_MS = 33;
    private static final String TWO_WAYS = "M2.600 12l5-4.800v3.400h8.800V7.200l5 4.800-5 4.800v-3.400H7.600v3.400z";

    private final Handler main = new Handler(Looper.getMainLooper());
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final Path round = new Path();
    private final RectF into = new RectF();
    private final SurfaceView from;
    private final Pointer pointer;
    private final boolean still;
    private final float dp;
    private final Runnable copy = this::copy;
    private Bitmap seen, next;
    /** Which part of the picture {@link #seen} is, 0 to 1. */
    private final RectF part = new RectF();
    private boolean copying, shown, right, held, aims;
    private int bufferW, bufferH;
    private double u, v, wide = 1, tall = 1;
    private String kind = "";
    private Path arrows, text, link, busy, no;
    private float pop = 1;
    private ValueAnimator popping;

    PortalLoupe(Context c, SurfaceView from, Pointer pointer) {
        super(c);
        this.from = from;
        this.pointer = pointer;
        dp = c.getResources().getDisplayMetrics().density;
        still = PortalOmniNames.still(c);
        setVisibility(INVISIBLE);
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
    }

    /** How large a picture of the live stream is. */
    void picture(int w, int h) {
        bufferW = w;
        bufferH = h;
    }

    /** How wide the whole picture would be in the loupe, for one that is `now` wide on the glass and `far` over there. */
    double enlarged(double now, double far) {
        return Math.max(.7 * dp * Math.min(1920, Math.max(1, far)), 1.6 * now);
    }

    @Override protected void onMeasure(int widthSpec, int heightSpec) {
        int most = Math.min(MeasureSpec.getSize(widthSpec), MeasureSpec.getSize(heightSpec));
        float size = Math.min(SIZE * dp, most * .42f);
        setMeasuredDimension(Math.round(size + 2 * ROOM * dp), Math.round(size + (ROOM + UNDER) * dp));
    }

    /**
     * Show the place u, v (0 to 1 across the picture, which is `wide` by `tall` in here).
     * @param fx where the finger is, in the parent
     */
    void look(double u, double v, double wide, double tall, float fx, float fy) {
        this.u = u;
        this.v = v;
        this.wide = wide;
        this.tall = tall;
        View page = (View) getParent();
        if (!shown) {
            shown = true;
            right = fx < page.getWidth() / 2f;
            setTranslationX(place(page));
            animate().cancel();
            setVisibility(VISIBLE);
            if (still) {
                setAlpha(1);
            } else {
                setPivotX(getWidth() / 2f);
                setPivotY(getHeight() / 2f);
                setAlpha(0);
                setScaleX(.8f);
                setScaleY(.8f);
                animate().alpha(1).scaleX(1).scaleY(1).setDuration(140).setInterpolator(new DecelerateInterpolator())
                        .withEndAction(null);
            }
            main.removeCallbacks(copy);
            copy();
        } else if (near(right, page, fx, fy) && !near(!right, page, fx, fy)) {
            right = !right;
            if (still) setTranslationX(place(page));
            else animate().translationX(place(page)).alpha(1).scaleX(1).scaleY(1).setDuration(170).withEndAction(null);
        }
        invalidate();
    }

    private float place(View page) {
        return right ? page.getWidth() - getWidth() - ROOM * dp : ROOM * dp;
    }

    private boolean near(boolean onRight, View page, float x, float y) {
        float r = (getWidth() / 2f) - ROOM * dp;
        float cx = (onRight ? page.getWidth() - getWidth() - ROOM * dp : ROOM * dp) + getWidth() / 2f;
        return Math.hypot(x - cx, y - (getTop() + ROOM * dp + r)) < r + NEAR * dp;
    }

    /** What is there: "move", "ew", "ns", "nwse", "nesw", "text", "link", "busy", "no", or nothing to speak of. */
    void sign(String kind, boolean held) {
        if (kind.equals(this.kind) && held == this.held) return;
        boolean took = held && !this.held;
        this.kind = kind;
        this.held = held;
        if (popping != null) popping.cancel();
        pop = 1;
        if (took && !still) {
            popping = ValueAnimator.ofFloat(1, 1.3f, 1);
            popping.setDuration(220);
            popping.addUpdateListener(a -> {
                pop = (float) a.getAnimatedValue();
                invalidate();
            });
            popping.start();
        }
        invalidate();
    }

    /** The finger rests and the pointer is still elsewhere: a small ring says where a tap would land. */
    void aim(boolean on) {
        if (aims == on) return;
        aims = on;
        invalidate();
    }

    void away() {
        if (!shown) return;
        shown = false;
        main.removeCallbacks(copy);
        animate().cancel();
        if (still) {
            gone();
            return;
        }
        animate().alpha(0).setDuration(110).withEndAction(this::gone);
    }

    private void gone() {
        if (shown) return;
        setVisibility(INVISIBLE);
        setScaleX(1);
        setScaleY(1);
        seen = next = null;
    }

    /** The part of the live picture around that place, and some more, so that it stays whole while the finger runs ahead. */
    private void copy() {
        if (!shown || !isAttachedToWindow()) return;
        main.postDelayed(copy, COPY_MS);
        if (copying || bufferW <= 0 || bufferH <= 0 || getWidth() == 0 || !from.getHolder().getSurface().isValid()) return;
        double w = getWidth() * 1.5 / wide * bufferW, h = getWidth() * 1.5 / tall * bufferH;
        Rect r = new Rect((int) Math.floor(u * bufferW - w / 2), (int) Math.floor(v * bufferH - h / 2),
                (int) Math.ceil(u * bufferW + w / 2), (int) Math.ceil(v * bufferH + h / 2));
        if (!r.intersect(0, 0, bufferW, bufferH) || r.width() < 2 || r.height() < 2) return;
        if (next == null || next.getWidth() != r.width() || next.getHeight() != r.height()) {
            next = Bitmap.createBitmap(r.width(), r.height(), Bitmap.Config.ARGB_8888);
        } else {
            next.eraseColor(0);                     // else the old picture may be drawn once more
        }
        Bitmap made = next;
        try {
            copying = true;
            PixelCopy.request(from, r, made, result -> {
                copying = false;
                if (result != PixelCopy.SUCCESS || !shown) return;
                next = seen;
                seen = made;
                part.set((float) r.left / bufferW, (float) r.top / bufferH, (float) r.right / bufferW, (float) r.bottom / bufferH);
                invalidate();
            }, main);
        } catch (IllegalArgumentException e) {      // the surface went away just now
            copying = false;
        }
    }

    @Override protected void onDetachedFromWindow() {
        main.removeCallbacksAndMessages(null);
        if (popping != null) popping.cancel();
        super.onDetachedFromWindow();
    }

    @Override protected void onDraw(@NonNull Canvas c) {
        float r = getWidth() / 2f - ROOM * dp, x = getWidth() / 2f, y = ROOM * dp + r;
        paint.setShader(null);
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(0xFF171322);                 // where the computer's screen ends
        c.drawCircle(x, y, r, paint);
        c.save();
        round.rewind();
        round.addCircle(x, y, r, Path.Direction.CW);
        c.clipPath(round);
        if (seen != null) {
            into.set((float) (x + (part.left - u) * wide), (float) (y + (part.top - v) * tall),
                    (float) (x + (part.right - u) * wide), (float) (y + (part.bottom - v) * tall));
            paint.setColor(0xFFFFFFFF);
            c.drawBitmap(seen, null, into, paint);
            // Its edge, in a pale line: a dark task bar would run into the nothing below it.
            into.set((float) (x - u * wide), (float) (y - v * tall), (float) (x + (1 - u) * wide), (float) (y + (1 - v) * tall));
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(1.5f * dp);
            paint.setColor(0x99E9E4FF);
            c.drawRect(into, paint);
            paint.setStyle(Paint.Style.FILL);
        }
        pointer.draw(c, x, y, u, v, wide, tall);
        if (aims) {
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(4 * dp);
            paint.setColor(0x99080510);
            c.drawCircle(x, y, 6 * dp, paint);
            paint.setStrokeWidth(2 * dp);
            paint.setColor(PortalLook.tones()[0]);
            c.drawCircle(x, y, 6 * dp, paint);
        }
        c.restore();

        paint.setStyle(Paint.Style.STROKE);
        paint.setColor(0xB3080510);
        paint.setStrokeWidth(5 * dp);
        c.drawCircle(x, y, r, paint);
        paint.setStrokeWidth((held ? 3 : 2) * dp);
        paint.setColor(0xFFE9E4FF);                 // whole, else the light is a dull one
        if (held) paint.setShader(lit(x, y, r));
        c.drawCircle(x, y, r, paint);
        paint.setShader(null);
        if (!kind.isEmpty()) badge(c, x, y + r - 2 * dp, 15 * dp * pop);
    }

    private static Shader lit(float x, float y, float r) {
        return new LinearGradient(x - r, y - r, x + r, y + r, PortalLook.tones()[0], PortalLook.tones()[1], Shader.TileMode.CLAMP);
    }

    private void badge(Canvas c, float x, float y, float r) {
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(0xB3080510);
        c.drawCircle(x, y, r + 2 * dp, paint);
        paint.setColor(0xFF2A2440);
        if (held) paint.setShader(lit(x, y, r));
        c.drawCircle(x, y, r, paint);
        paint.setShader(null);
        paint.setColor(0xFFFFFFFF);
        float s = r * 1.32f / 24;
        c.save();
        c.translate(x, y);
        c.scale(s, s);
        switch (kind) {
            case "text":
                line(c, text == null ? text = PathParser.createPathFromPathData("M8 4.400c2.300 0 4 .8 4 2.400c0-1.600 1.700-2.400 4-2.400M12 6.800v10.400"
                        + "M8 19.600c2.300 0 4-.8 4-2.400c0 1.600 1.700 2.400 4 2.400") : text);
                break;
            case "link":
                c.translate(-12, -12);
                c.drawPath(link == null ? link = PathParser.createPathFromPathData("M9 3.600a1.700 1.700 0 0 1 3.400 0V10l5.200 1.100c1.200.3 2 1.300 1.900 2.500"
                        + "l-.5 4.400c-.3 2.200-1.600 3.500-3.800 3.500h-3.400c-1.300 0-2.400-.6-3.200-1.600L4.700 15c-.6-.8-.4-1.800.4-2.300.7-.4 1.500-.3 2.100.3L9 14.700z")
                        : link, paint);
                break;
            case "busy":
                line(c, busy == null ? busy = PathParser.createPathFromPathData("M12 4.500a7.500 7.500 0 1 1-7.500 7.500") : busy);
                break;
            case "no":
                line(c, no == null ? no = PathParser.createPathFromPathData("M12 4a8 8 0 1 0 0 16a8 8 0 0 0 0-16M6.400 6.400l11.200 11.200") : no);
                break;
            default:
                if (arrows == null) {
                    arrows = PathParser.createPathFromPathData(TWO_WAYS);
                    arrows.offset(-12, -12);
                }
                c.rotate("ns".equals(kind) ? 90 : "nwse".equals(kind) ? 45 : "nesw".equals(kind) ? -45 : 0);
                c.drawPath(arrows, paint);
                if ("move".equals(kind)) {
                    c.rotate(90);
                    c.drawPath(arrows, paint);
                }
        }
        c.restore();
    }

    private void line(Canvas c, Path p) {
        c.translate(-12, -12);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(2.2f);
        paint.setStrokeCap(Paint.Cap.ROUND);
        c.drawPath(p, paint);
        paint.setStrokeCap(Paint.Cap.BUTT);
        paint.setStyle(Paint.Style.FILL);
    }
}
