package cc.joycreator.look;

import android.content.Context;
import android.graphics.Matrix;
import android.graphics.drawable.Drawable;
import android.util.AttributeSet;
import android.view.GestureDetector;
import android.view.MotionEvent;
import android.view.ScaleGestureDetector;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.widget.AppCompatImageView;

/**
 * A picture under the fingers: pinch to come closer, drag to look around, double-tap to go close and back. A tap is the
 * room's (it hides its controls); a whole picture pulled down follows the finger and asks the room to put it away.
 */
public final class PictureView extends AppCompatImageView {

    public interface Room {
        void tapped();
        void putAway();
    }

    private final PictureFit fit = new PictureFit();
    private final Matrix place = new Matrix();
    private final ScaleGestureDetector pinch;
    private final GestureDetector taps;
    @Nullable private Room room;
    /** A second finger was down: this touch is no longer a pull. */
    private boolean pinched;
    private float downX, downY, atX, atY;

    public PictureView(@NonNull Context c) { this(c, null); }

    public PictureView(@NonNull Context c, @Nullable AttributeSet a) {
        super(c, a);
        setScaleType(ScaleType.MATRIX);
        pinch = new ScaleGestureDetector(c, new ScaleGestureDetector.SimpleOnScaleGestureListener() {
            @Override public boolean onScale(@NonNull ScaleGestureDetector d) {
                fit.zoomBy(d.getScaleFactor(), d.getFocusX(), d.getFocusY());
                draw();
                return true;
            }
        });
        pinch.setQuickScaleEnabled(false);       // a double tap is ours
        taps = new GestureDetector(c, new GestureDetector.SimpleOnGestureListener() {
            @Override public boolean onSingleTapConfirmed(@NonNull MotionEvent e) { return performClick(); }

            @Override public boolean onDoubleTap(@NonNull MotionEvent e) {
                fit.doubleTap(e.getX(), e.getY());
                draw();
                return true;
            }
        });
    }

    public void setRoom(@NonNull Room r) { room = r; }

    @Override public boolean performClick() {
        super.performClick();
        if (room != null) room.tapped();
        return true;
    }

    @Override public void setImageDrawable(@Nullable Drawable d) {
        super.setImageDrawable(d);
        if (fit != null) measureUp();            // null while the parent class is still being made
    }

    @Override protected void onSizeChanged(int w, int h, int oldW, int oldH) {
        super.onSizeChanged(w, h, oldW, oldH);
        measureUp();
    }

    private void measureUp() {
        Drawable d = getDrawable();
        if (d == null) return;
        fit.sizes(getWidth(), getHeight(), d.getIntrinsicWidth(), d.getIntrinsicHeight());
        draw();
    }

    private void draw() {
        place.setScale(fit.scale, fit.scale);
        place.postTranslate(fit.x, fit.y);
        setImageMatrix(place);
    }

    @Override public boolean onTouchEvent(MotionEvent e) {
        int does = e.getActionMasked();
        // On the screen, not in the view: the view itself follows a pull.
        float x = e.getRawX(), y = e.getRawY();
        if (does == MotionEvent.ACTION_DOWN) {
            pinched = false;
            downX = atX = x;
            downY = atY = y;
        }
        if (e.getPointerCount() > 1) {
            pinched = true;
            setTranslationY(0f);
        }
        taps.onTouchEvent(e);
        pinch.onTouchEvent(e);
        if (does == MotionEvent.ACTION_MOVE) {
            if (e.getPointerCount() == 1) {
                if (fit.zoomed()) {
                    fit.panBy(x - atX, y - atY);
                    draw();
                } else if (!pinched) {
                    float down = y - downY;
                    setTranslationY(down > Math.abs(x - downX) ? down * 0.6f : 0f);
                }
            }
            atX = x;
            atY = y;
        } else if (does == MotionEvent.ACTION_POINTER_UP || does == MotionEvent.ACTION_POINTER_DOWN) {
            // the finger that stays may be the other one: the picture must not jump to it
            int left = does == MotionEvent.ACTION_POINTER_UP && e.getActionIndex() == 0 ? 1 : 0;
            atX = x + e.getX(left) - e.getX(0);
            atY = y + e.getY(left) - e.getY(0);
        } else if (does == MotionEvent.ACTION_UP || does == MotionEvent.ACTION_CANCEL) {
            boolean away = does == MotionEvent.ACTION_UP && !pinched && !fit.zoomed()
                    && PictureFit.putAway(x - downX, y - downY, getHeight());
            if (away && room != null) room.putAway();
            else if (getTranslationY() != 0f) animate().translationY(0f).setDuration(160).start();
        }
        return true;
    }
}
