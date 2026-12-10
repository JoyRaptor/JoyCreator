package com.fadcam.ui.player;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.util.TypedValue;
import android.view.GestureDetector;
import android.view.MotionEvent;
import android.view.ScaleGestureDetector;
import android.view.View;
import android.view.ViewConfiguration;

import androidx.annotation.NonNull;

/**
 * Every gesture the old player had, on the picture (owner's pick F1, plus E2): a tap shows or hides the controls,
 * a double-tap on a side skips, holding plays at quick speed until let go, sliding up or down changes brightness
 * (left half) or volume (right half), sliding sideways seeks, pinching zooms and a zoomed picture pans. Which gesture
 * a finger started is {@link PlayerRule#gesture}; what each does is the {@link Host}'s.
 */
final class PlayerTouch implements View.OnTouchListener {

    interface Host {
        void toggleControls();
        void skip(boolean forward);
        void quickSpeed(boolean on);
        /** A slide began: remember where things start (position, volume, brightness). */
        void slideStart(@NonNull PlayerRule.Gesture g);
        void slide(@NonNull PlayerRule.Gesture g, float dx, float dy, int width, int height);
        /** @param cancelled the phone took the touch (its back gesture): a seek goes back to where it began */
        void slideEnd(@NonNull PlayerRule.Gesture g, boolean cancelled);
        void zoomBy(float factor);
        void panBy(float dx, float dy);
        void zoomEnded();
        boolean zoomed();
    }

    private static final long HOLD_MS = 220L;

    private final Host host;
    private final GestureDetector taps;
    private final ScaleGestureDetector pinch;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final float slop;
    private final float edge;

    private float downX, downY, lastX, lastY;
    private boolean pinching, holding, mayTap;
    /** This touch played at quick speed: letting go is not also a tap. */
    private boolean held;
    private PlayerRule.Gesture gesture = PlayerRule.Gesture.NONE;
    private int width, height;

    private final Runnable hold = new Runnable() {
        @Override public void run() {
            if (!mayTap || pinching || host.zoomed()) return;
            holding = true;
            held = true;
            host.quickSpeed(true);
        }
    };

    PlayerTouch(@NonNull Context c, @NonNull Host host) {
        this.host = host;
        slop = Math.max(8, ViewConfiguration.get(c).getScaledTouchSlop());
        // The edge strips belong to the phone's back gesture: a slide starting there never seeks.
        edge = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, 56f, c.getResources().getDisplayMetrics());
        taps = new GestureDetector(c, new GestureDetector.SimpleOnGestureListener() {
            @Override public boolean onSingleTapConfirmed(@NonNull MotionEvent e) { if (!held) host.toggleControls(); return true; }
            @Override public boolean onDoubleTap(@NonNull MotionEvent e) {
                host.skip(width > 0 && e.getX() > width / 2f);
                return true;
            }
        });
        pinch = new ScaleGestureDetector(c, new ScaleGestureDetector.SimpleOnScaleGestureListener() {
            @Override public boolean onScaleBegin(@NonNull ScaleGestureDetector d) { pinching = true; cancelHold(); return true; }
            @Override public boolean onScale(@NonNull ScaleGestureDetector d) { host.zoomBy(d.getScaleFactor()); return true; }
            @Override public void onScaleEnd(@NonNull ScaleGestureDetector d) { host.zoomEnded(); }
        });
    }

    @Override
    public boolean onTouch(View v, MotionEvent ev) {
        width = v.getWidth();
        height = v.getHeight();
        pinch.onTouchEvent(ev);
        if (!pinch.isInProgress() && !pinching && ev.getPointerCount() == 1) taps.onTouchEvent(ev);
        switch (ev.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                downX = lastX = ev.getX();
                downY = lastY = ev.getY();
                mayTap = true;
                holding = false;
                held = false;
                gesture = PlayerRule.Gesture.NONE;
                if (!host.zoomed()) main.postDelayed(hold, HOLD_MS);
                return true;
            case MotionEvent.ACTION_POINTER_DOWN:
                pinching = true;
                cancelHold();
                if (ev.getPointerCount() >= 2) { lastX = midX(ev); lastY = midY(ev); }
                return true;
            case MotionEvent.ACTION_MOVE:
                move(ev);
                return true;
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                cancelHold();
                boolean cancelled = ev.getActionMasked() == MotionEvent.ACTION_CANCEL;
                if (gesture != PlayerRule.Gesture.NONE) host.slideEnd(gesture, cancelled);
                gesture = PlayerRule.Gesture.NONE;
                if (holding) { host.quickSpeed(false); holding = false; }
                if (ev.getPointerCount() <= 1) pinching = false;
                return true;
            default:
                return true;
        }
    }

    private void move(MotionEvent ev) {
        if (host.zoomed() && !pinch.isInProgress()) {          // a zoomed picture pans, with one finger or two
            float x = ev.getPointerCount() >= 2 ? midX(ev) : ev.getX();
            float y = ev.getPointerCount() >= 2 ? midY(ev) : ev.getY();
            host.panBy(x - lastX, y - lastY);
            lastX = x;
            lastY = y;
            mayTap = false;
            return;
        }
        if (ev.getPointerCount() != 1 || pinching || holding) return;
        float dx = ev.getX() - downX, dy = ev.getY() - downY;
        if (gesture == PlayerRule.Gesture.NONE) {
            PlayerRule.Gesture g = PlayerRule.gesture(downX, downY, dx, dy, width, height, slop, edge);
            if (Math.abs(dx) > slop || Math.abs(dy) > slop) { mayTap = false; cancelHold(); }
            if (g == PlayerRule.Gesture.NONE) return;
            gesture = g;
            host.slideStart(g);
        }
        host.slide(gesture, dx, dy, width, height);
    }

    private void cancelHold() { main.removeCallbacks(hold); }

    private static float midX(MotionEvent ev) { return (ev.getX(0) + ev.getX(1)) / 2f; }
    private static float midY(MotionEvent ev) { return (ev.getY(0) + ev.getY(1)) / 2f; }
}
