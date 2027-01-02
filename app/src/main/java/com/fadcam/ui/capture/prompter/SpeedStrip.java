package com.fadcam.ui.capture.prompter;

import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.fadcam.ui.faditor.Studio;

/**
 * DOC-1e A2 + DOC-1q: the speed strip, a slim line along the picture's bottom by default (owner, 1-1). The knob's distance from the middle
 * sets the speed and its side the direction (right of the middle reads on); the middle stops ({@link PrompterSpeed}).
 * Held still for a moment, then dragged, the whole strip moves anywhere on the screen (owner 12-10; it sits on the
 * Capture screen's whole frame, clear of the dock) and remembers where.
 */
public final class SpeedStrip extends View {

    public interface Listener {
        void onStripSpeed(float lps);

        /** The strip was moved; its middle as a share of the parent's width and height. */
        void onStripMoved(float fx, float fy);
    }

    private final Paint track = new Paint(Paint.ANTI_ALIAS_FLAG), knob = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint tick = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint edge = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF r = new RectF();
    private final int slop;
    private final float d;
    @Nullable private Listener listener;
    private float lps;
    private boolean moving, knobbing, armed;
    private float downX, downY, grabDx, grabDy, bottomInset;
    private final Runnable longPress = this::startMove;

    public SpeedStrip(@NonNull Context c) {
        super(c);
        d = getResources().getDisplayMetrics().density;
        slop = ViewConfiguration.get(c).getScaledTouchSlop();
        track.setColor(0x8C111114);
        tick.setColor(Studio.INK_DIM);
        edge.setStyle(Paint.Style.STROKE);
        edge.setStrokeWidth(d);
        edge.setColor(0x40FFFFFF);
        knob.setColor(Studio.ARMED);
        setClickable(true);
        setFocusable(false);                          // the words keep the remote's keys
    }

    public void setListener(@Nullable Listener l) {
        listener = l;
    }

    /** Show a speed set elsewhere (a fling, a key, a button). */
    public void setSpeed(float set) {
        if (set != lps) {
            lps = set;
            invalidate();
        }
    }

    private float half() {
        return Math.max(1f, getWidth() / 2f - getHeight() / 2f);
    }

    @Override
    protected void onDraw(@NonNull Canvas c) {
        float w = getWidth(), h = getHeight(), cx = w / 2f, cy = h / 2f, t = d * 8f;       // slim to see, the whole height to touch
        r.set(h / 2f - t, cy - t, w - h / 2f + t, cy + t);
        track.setColor(moving ? 0x8C22D3EE : 0x66111114);
        c.drawRoundRect(r, t, t, track);
        c.drawRoundRect(r, t, t, edge);                                                // on a dark picture the line shows too
        c.drawRect(cx - d * 0.75f, cy - t * 0.6f, cx + d * 0.75f, cy + t * 0.6f, tick);    // the middle: stop
        float x = cx + PrompterSpeed.toStrip(lps, half());
        knob.setColor(lps == 0f ? Studio.INK_DIM : Studio.ARMED);
        c.drawCircle(x, cy, d * 11f, knob);
    }

    @SuppressLint("ClickableViewAccessibility")
    @Override
    public boolean onTouchEvent(@NonNull MotionEvent e) {
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                getParent().requestDisallowInterceptTouchEvent(true);
                downX = e.getRawX();
                downY = e.getRawY();
                grabDx = getX() - e.getRawX();
                grabDy = getY() - e.getRawY();
                moving = knobbing = false;
                armed = true;
                postDelayed(longPress, ViewConfiguration.getLongPressTimeout());
                return true;
            case MotionEvent.ACTION_MOVE:
                if (moving) {
                    place(e.getRawX() + grabDx, e.getRawY() + grabDy);
                } else if (knobbing || Math.hypot(e.getRawX() - downX, e.getRawY() - downY) > slop) {
                    removeCallbacks(longPress);
                    knobbing = true;
                    knobAt(e.getX());
                }
                return true;
            case MotionEvent.ACTION_UP:
                removeCallbacks(longPress);
                if (moving) {
                    moving = false;
                    invalidate();
                    ViewGroup p = (ViewGroup) getParent();
                    if (listener != null && p != null && p.getWidth() > 0 && p.getHeight() > 0) {
                        listener.onStripMoved((getX() + getWidth() / 2f) / p.getWidth(), (getY() + getHeight() / 2f) / p.getHeight());
                    }
                } else if (armed) {
                    knobAt(e.getX());                                              // a tap: there (the middle stops)
                    performClick();
                }
                armed = knobbing = false;
                return true;
            case MotionEvent.ACTION_CANCEL:
                removeCallbacks(longPress);
                moving = knobbing = armed = false;
                invalidate();
                return true;
            default:
                return true;
        }
    }

    @Override
    public boolean performClick() {
        return super.performClick();
    }

    private void knobAt(float x) {
        float set = PrompterSpeed.fromStrip(x - getWidth() / 2f, half());
        if (Math.abs(set) < 0.05f) set = 0f;                                           // a hair past the middle crept; it stops
        lps = set;
        invalidate();
        if (listener != null) listener.onStripSpeed(set);
    }

    private void startMove() {
        if (knobbing) return;
        moving = true;
        armed = false;
        performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
        invalidate();
    }

    /** The px at the bottom of the parent the strip keeps clear of (MainActivity's dock covers them). */
    void setBottomInset(float px) {
        bottomInset = px;
    }

    /** Put the strip's top-left at (x, y), kept on the screen (the parent) and clear of the dock. */
    void place(float x, float y) {
        ViewGroup p = (ViewGroup) getParent();
        if (p == null) return;
        float[] at = PrompterPlace.keepOnScreen(x, y, getWidth(), getHeight(), p.getWidth(), p.getHeight(), bottomInset);
        setX(at[0]);
        setY(at[1]);
    }

    /**
     * Put the strip's middle at a share of the parent's size (a remembered place); negative = never moved: its middle at
     * ({@code defX}, {@code defY}) in the parent's px (the picture's bottom).
     */
    void placeShare(float fx, float fy, float defX, float defY) {
        ViewGroup p = (ViewGroup) getParent();
        if (p == null || p.getWidth() <= 0) return;
        if (fx < 0f || fy < 0f) {
            place(defX - getWidth() / 2f, defY - getHeight() / 2f);
        } else {
            place(fx * p.getWidth() - getWidth() / 2f, fy * p.getHeight() - getHeight() / 2f);
        }
    }
}
