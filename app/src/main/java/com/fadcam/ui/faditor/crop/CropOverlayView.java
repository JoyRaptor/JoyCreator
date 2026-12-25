package com.fadcam.ui.faditor.crop;

import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;
import android.util.AttributeSet;
import android.view.MotionEvent;
import android.view.View;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

/**
 * The crop frame over the picture: what is cut away goes dim, corners and edge middles drag, the inside moves the whole.
 *
 * <p>It speaks in parts of the picture (0 to 1), so what was cropped on one screen is the same crop on another; the
 * editor says where on this view the picture lies ({@link #setVideoContentRect}).</p>
 */
public class CropOverlayView extends View {

    public interface OnCropChangeListener {
        /** The four sides as parts of the picture, 0 to 1. */
        void onCropChanged(float left, float top, float right, float bottom);
    }

    /** Sides a finger can hold; a corner is two of them. */
    private static final int LEFT = 1, TOP = 2, RIGHT = 4, BOTTOM = 8, ALL = LEFT | TOP | RIGHT | BOTTOM;
    /** In the order they win where they overlap: corners, then edge middles. */
    private static final int[] HANDLES = {LEFT | TOP, RIGHT | TOP, LEFT | BOTTOM, RIGHT | BOTTOM, TOP, BOTTOM, LEFT, RIGHT};
    private static final float ARM = 28f, HALF_DASH = ARM * 0.4f, LEAST = 60f, CENTRE_PULL = 36f, REACH = 40f, REACH_DP = 22f;

    private final Paint shade = new Paint(), border = line(Color.WHITE, 1.5f), handle = line(Color.WHITE, 4f),
            thirds = line(Color.argb(100, 255, 255, 255), 1f);
    private final RectF picture = new RectF(), crop = new RectF(), held = new RectF();
    @Nullable private OnCropChangeListener listener;
    private boolean active, centred;
    private float ratio, downX, downY;
    private int grip;

    public CropOverlayView(Context c) {
        this(c, null);
    }

    public CropOverlayView(Context c, @Nullable AttributeSet a) {
        this(c, a, 0);
    }

    public CropOverlayView(Context c, @Nullable AttributeSet a, int style) {
        super(c, a, style);
        shade.setColor(Color.argb(160, 0, 0, 0));
        handle.setStrokeCap(Paint.Cap.ROUND);
    }

    private static Paint line(int colour, float width) {
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setStyle(Paint.Style.STROKE);
        p.setColor(colour);
        p.setStrokeWidth(width);
        return p;
    }

    // ── what the editor says ──

    /** Where the picture lies on this view. The crop starts again as the whole picture. */
    public void setVideoContentRect(@NonNull RectF where) {
        picture.set(where);
        crop.set(where);
        invalidate();
    }

    public void activate() {
        activate(0f, 0f, 1f, 1f);
    }

    public void activate(float left, float top, float right, float bottom) {
        active = true;
        crop.set(picture.left + left * picture.width(), picture.top + top * picture.height(),
                picture.left + right * picture.width(), picture.top + bottom * picture.height());
        setVisibility(VISIBLE);
        invalidate();
    }

    public void deactivate() {
        active = false;
        grip = 0;
        setVisibility(GONE);
    }

    public boolean isActive() {
        return active;
    }

    /** Width over height the crop has to keep; 0 lets it be any shape. */
    public void setLockedAspectRatio(float widthOverHeight) {
        ratio = widthOverHeight;
        if (active && ratio > 0f) {
            keepRatio();
            changed();
        }
    }

    /** Whether the crop's middle is pulled to the picture's middle when it comes near. */
    public void setSnapToCenter(boolean on) {
        centred = on;
        if (active && on) {
            pullToCentre();
            changed();
        }
    }

    public boolean isSnapToCenter() {
        return centred;
    }

    public void setOnCropChangeListener(@Nullable OnCropChangeListener l) {
        listener = l;
    }

    /** Left, top, right, bottom as parts of the picture; the whole of it while nobody has said where it lies. */
    @NonNull
    public float[] getNormalisedCropBounds() {
        float w = picture.width(), h = picture.height();
        if (w <= 0f || h <= 0f) return new float[]{0f, 0f, 1f, 1f};
        return new float[]{(crop.left - picture.left) / w, (crop.top - picture.top) / h,
                (crop.right - picture.left) / w, (crop.bottom - picture.top) / h};
    }

    private void changed() {
        invalidate();
        if (listener == null || picture.width() <= 0f || picture.height() <= 0f) return;
        float[] at = getNormalisedCropBounds();
        listener.onCropChanged(at[0], at[1], at[2], at[3]);
    }

    // ── the picture of it ──

    @Override
    protected void onDraw(@NonNull Canvas c) {
        super.onDraw(c);
        if (!active || picture.isEmpty()) return;
        float w = getWidth();
        c.drawRect(0f, 0f, w, crop.top, shade);
        c.drawRect(0f, crop.bottom, w, getHeight(), shade);
        c.drawRect(0f, crop.top, crop.left, crop.bottom, shade);
        c.drawRect(crop.right, crop.top, w, crop.bottom, shade);
        c.drawRect(crop, border);
        for (int h : HANDLES) {
            float x = x(h), y = y(h);
            boolean sideways = (h & (LEFT | RIGHT)) != 0, upright = (h & (TOP | BOTTOM)) != 0;
            if (sideways && upright) {   // a corner: both arms point into the crop, so the screen's edge never cuts them
                c.drawLine(x, y, x + ((h & LEFT) != 0 ? ARM : -ARM), y, handle);
                c.drawLine(x, y, x, y + ((h & TOP) != 0 ? ARM : -ARM), handle);
            } else if (upright) {
                c.drawLine(x - HALF_DASH, y, x + HALF_DASH, y, handle);
            } else {
                c.drawLine(x, y - HALF_DASH, x, y + HALF_DASH, handle);
            }
        }
        if (grip == 0 || crop.width() <= 10f || crop.height() <= 10f) return;
        for (int i = 1; i <= 2; i++) {
            float x = crop.left + i * crop.width() / 3f, y = crop.top + i * crop.height() / 3f;
            c.drawLine(x, crop.top, x, crop.bottom, thirds);
            c.drawLine(crop.left, y, crop.right, y, thirds);
        }
    }

    private float x(int h) {
        return (h & LEFT) != 0 ? crop.left : (h & RIGHT) != 0 ? crop.right : crop.centerX();
    }

    private float y(int h) {
        return (h & TOP) != 0 ? crop.top : (h & BOTTOM) != 0 ? crop.bottom : crop.centerY();
    }

    // ── the finger ──

    @SuppressLint("ClickableViewAccessibility")
    @Override
    public boolean onTouchEvent(MotionEvent e) {
        if (!active) return false;
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                grip = under(e.getX(), e.getY());
                if (grip == 0) return false;
                downX = e.getX();
                downY = e.getY();
                held.set(crop);
                invalidate();
                return true;
            case MotionEvent.ACTION_MOVE:
                if (grip == 0) return false;
                drag(e.getX() - downX, e.getY() - downY);
                changed();
                return true;
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                grip = 0;
                changed();
                return true;
            default:
                return super.onTouchEvent(e);
        }
    }

    /**
     * What a finger there holds. A handle reaches as far as a fingertip does on this screen; on a small crop no further
     * than a third of it, so its middle is still there to move.
     */
    private int under(float x, float y) {
        float third = Math.min(crop.width(), crop.height()) / 3f;
        float reach = Math.max(REACH, Math.min(REACH_DP * getResources().getDisplayMetrics().density, third));
        for (int h : HANDLES) {
            if (Math.hypot(x - x(h), y - y(h)) < reach) return h;
        }
        return crop.contains(x, y) ? ALL : 0;
    }

    private void drag(float dx, float dy) {
        if (grip == ALL) {
            crop.set(held);
            crop.offsetTo(within(held.left + dx, picture.left, picture.right - held.width()),
                    within(held.top + dy, picture.top, picture.bottom - held.height()));
        } else {
            if ((grip & LEFT) != 0) crop.left = within(held.left + dx, picture.left, crop.right - LEAST);
            if ((grip & RIGHT) != 0) crop.right = within(held.right + dx, crop.left + LEAST, picture.right);
            if ((grip & TOP) != 0) crop.top = within(held.top + dy, picture.top, crop.bottom - LEAST);
            if ((grip & BOTTOM) != 0) crop.bottom = within(held.bottom + dy, crop.top + LEAST, picture.bottom);
        }
        // Twice, because each can undo a little of the other: the pull moves the top, and the ratio is measured from it.
        for (int i = 0; i < 2; i++) {
            if (ratio > 0f && grip != ALL) keepRatio();
            if (centred) pullToCentre();
        }
    }

    private static float within(float v, float least, float most) {
        return Math.max(least, Math.min(v, most));
    }

    /** The height follows the width; where the picture ends first, the width follows the height. */
    private void keepRatio() {
        float tall = crop.width() / ratio, room = picture.bottom - crop.top;
        if (tall > room) {
            tall = room;
            crop.right = crop.left + tall * ratio;
        }
        crop.bottom = crop.top + tall;
    }

    private void pullToCentre() {
        float w = crop.width(), h = crop.height();
        float left = Math.abs(crop.centerX() - picture.centerX()) <= CENTRE_PULL ? picture.centerX() - w / 2f : crop.left;
        float top = Math.abs(crop.centerY() - picture.centerY()) <= CENTRE_PULL ? picture.centerY() - h / 2f : crop.top;
        left = within(left, picture.left, picture.right - w);
        top = within(top, picture.top, picture.bottom - h);
        crop.set(left, top, left + w, top + h);
    }
}
