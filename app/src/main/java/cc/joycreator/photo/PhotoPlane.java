package cc.joycreator.photo;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Matrix;
import android.graphics.drawable.Drawable;
import android.util.AttributeSet;
import android.view.GestureDetector;
import android.view.MotionEvent;
import android.view.ScaleGestureDetector;
import android.view.ViewConfiguration;
import android.view.animation.DecelerateInterpolator;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.widget.AppCompatImageView;

/**
 * One picture under the fingers: pinch to zoom where the fingers are, drag to look around, double-tap to go in on that
 * spot and back out, a tap for the controls. At rest, pulling the picture down asks the {@link Host} to close.
 */
public final class PhotoPlane extends AppCompatImageView {

    public interface Host {
        void tapped();
        /** The resting picture is pulled down by this many pixels (0 = let go, back in its place). */
        void pulled(float down);
        /** Let go far enough down. */
        void pulledAway();
    }

    private static final float MOST = 8f, INTO = 2.5f, AT_REST = 1.02f;

    private final Matrix place = new Matrix();
    private final GestureDetector taps;
    private final ScaleGestureDetector pinch;
    private final float slop;
    @Nullable private Host host;
    @Nullable private ValueAnimator glide;

    /** 1 = the whole picture on the screen; x and y = how far its middle sits from the screen's. */
    private float zoom = 1f, x, y;
    private float lastX, lastY, downX, downY;
    private boolean pulling, manyFingers;

    public PhotoPlane(@NonNull Context c) { this(c, null); }

    public PhotoPlane(@NonNull Context c, @Nullable AttributeSet a) {
        super(c, a);
        setScaleType(ScaleType.MATRIX);
        slop = ViewConfiguration.get(c).getScaledTouchSlop();
        taps = new GestureDetector(c, new GestureDetector.SimpleOnGestureListener() {
            @Override public boolean onSingleTapConfirmed(@NonNull MotionEvent e) { return performClick(); }

            @Override public boolean onDoubleTap(@NonNull MotionEvent e) {
                glideTo(zoom > AT_REST ? 1f : INTO, e.getX(), e.getY());
                return true;
            }
        });
        pinch = new ScaleGestureDetector(c, new ScaleGestureDetector.SimpleOnScaleGestureListener() {
            @Override public boolean onScale(@NonNull ScaleGestureDetector d) {
                zoomTo(zoom * d.getScaleFactor(), d.getFocusX(), d.getFocusY());
                return true;
            }
        });
        pinch.setQuickScaleEnabled(false);   // a double-tap is ours
    }

    public void setHost(@Nullable Host h) { host = h; }

    public float zoom() { return zoom; }

    @Override
    public boolean performClick() {
        super.performClick();
        if (host != null) host.tapped();
        return true;
    }

    @Override
    public void setImageDrawable(@Nullable Drawable d) {
        super.setImageDrawable(d);
        if (place == null) return;            // still in the parent's constructor
        stop();
        zoom = 1f;
        x = y = 0f;
        lay();
    }

    @Override
    protected void onSizeChanged(int w, int h, int ow, int oh) {
        super.onSizeChanged(w, h, ow, oh);
        if (ow > 0 && oh > 0) { x *= w / (float) ow; y *= h / (float) oh; }
        lay();
    }

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        if (getDrawable() == null) return super.onTouchEvent(e);
        int what = e.getActionMasked();
        if (what == MotionEvent.ACTION_DOWN) {
            manyFingers = false;
            stop();                                   // before the taps: a second tap starts a glide of its own
        }
        pinch.onTouchEvent(e);
        if (!manyFingers && e.getPointerCount() == 1) taps.onTouchEvent(e);
        float mx = 0f, my = 0f;                       // the middle of the fingers still down
        int up = what == MotionEvent.ACTION_POINTER_UP ? e.getActionIndex() : -1, n = 0;
        for (int i = 0; i < e.getPointerCount(); i++) if (i != up) { mx += e.getX(i); my += e.getY(i); n++; }
        mx /= Math.max(1, n);
        my /= Math.max(1, n);
        switch (what) {
            case MotionEvent.ACTION_DOWN:
                downX = mx;
                downY = my;
                break;
            case MotionEvent.ACTION_POINTER_DOWN:
                if (!manyFingers) {
                    manyFingers = true;
                    noTap(e);
                    if (pulling) letGo(false);
                }
                break;
            case MotionEvent.ACTION_MOVE:
                if (zoom > AT_REST && !pulling) {
                    x += mx - lastX;
                    y += my - lastY;
                    lay();
                } else if (!manyFingers) {
                    float dy = my - downY;
                    if (!pulling && dy > slop * 2f && dy > Math.abs(mx - downX) * 1.5f) pulling = true;
                    if (pulling && host != null) host.pulled(Math.max(0.01f, dy));
                }
                break;
            case MotionEvent.ACTION_UP:
                if (pulling) letGo(my - downY > getHeight() * 0.14f);
                break;
            case MotionEvent.ACTION_CANCEL:
                if (pulling) letGo(false);
                break;
            default:
                break;
        }
        lastX = mx;
        lastY = my;
        return true;
    }

    private void noTap(MotionEvent e) {
        MotionEvent c = MotionEvent.obtain(e);
        c.setAction(MotionEvent.ACTION_CANCEL);
        taps.onTouchEvent(c);
        c.recycle();
    }

    private void letGo(boolean away) {
        pulling = false;
        if (host == null) return;
        if (away) host.pulledAway(); else host.pulled(0f);
    }

    private void stop() {
        if (glide != null) glide.cancel();
        glide = null;
    }

    private void glideTo(float to, float fx, float fy) {
        stop();
        ValueAnimator a = ValueAnimator.ofFloat(zoom, to);
        a.setDuration(220);
        a.setInterpolator(new DecelerateInterpolator());
        a.addUpdateListener(v -> zoomTo((float) v.getAnimatedValue(), fx, fy));
        glide = a;
        a.start();
    }

    /** Zoom, keeping what lies under this point of the screen under it. */
    private void zoomTo(float to, float fx, float fy) {
        float was = zoom;
        zoom = Math.max(1f, Math.min(MOST, to));
        float k = zoom / was, cx = fx - getWidth() / 2f, cy = fy - getHeight() / 2f;
        x = cx - (cx - x) * k;
        y = cy - (cy - y) * k;
        lay();
    }

    private void lay() {
        Drawable d = getDrawable();
        float w = getWidth(), h = getHeight();
        if (d == null || w <= 0 || h <= 0 || d.getIntrinsicWidth() <= 0 || d.getIntrinsicHeight() <= 0) return;
        float dw = d.getIntrinsicWidth(), dh = d.getIntrinsicHeight();
        float s = Math.min(w / dw, h / dh) * zoom;
        float roomX = Math.max(0f, (dw * s - w) / 2f), roomY = Math.max(0f, (dh * s - h) / 2f);
        x = Math.max(-roomX, Math.min(roomX, x));      // never dragged off the screen
        y = Math.max(-roomY, Math.min(roomY, y));
        place.setScale(s, s);
        place.postTranslate((w - dw * s) / 2f + x, (h - dh * s) / 2f + y);
        setImageMatrix(place);
    }
}
