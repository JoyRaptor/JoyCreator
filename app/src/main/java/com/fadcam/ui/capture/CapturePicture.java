package com.fadcam.ui.capture;

import android.annotation.SuppressLint;
import android.content.Context;
import android.view.GestureDetector;
import android.view.MotionEvent;
import android.view.ScaleGestureDetector;
import android.view.View;

import androidx.annotation.NonNull;

/**
 * The picture's own touch (E3 + G3): tap to focus, pinch to zoom, slide up or down to brighten, double-tap for
 * full screen. Only the sums live in {@link CaptureRule}; this class reads fingers and tells its host.
 */
final class CapturePicture implements View.OnTouchListener {

    interface Host {
        void onFocusAt(float x, float y, int width, int height);
        /** The pinch's spread so far since it began ({@code begin}: a new pinch). */
        void onPinch(float scaleSinceStart, boolean begin);
        /** The slide's vertical travel so far since the finger went down ({@code begin}: a new slide). */
        void onSlide(float dySinceStart, int height, boolean begin);
        void onDoubleTap();
        /** A finger resting on the picture. */
        default void onHold() { }
    }

    private final Host host;
    private final GestureDetector taps;
    private final ScaleGestureDetector pinch;
    private final int slop;
    private float downY, downX;
    private boolean sliding, pinching;
    private float pinchScale = 1f;

    @SuppressLint("ClickableViewAccessibility")
    CapturePicture(@NonNull Context c, @NonNull Host host) {
        this.host = host;
        slop = android.view.ViewConfiguration.get(c).getScaledTouchSlop() * 2;
        taps = new GestureDetector(c, new GestureDetector.SimpleOnGestureListener() {
            @Override public boolean onDown(@NonNull MotionEvent e) { return true; }

            @Override public boolean onSingleTapConfirmed(@NonNull MotionEvent e) {
                if (sliding || pinching) return false;
                View v = currentView;
                if (v != null) host.onFocusAt(e.getX(), e.getY(), v.getWidth(), v.getHeight());
                return true;
            }

            @Override public void onLongPress(@NonNull MotionEvent e) {
                if (!sliding && !pinching) host.onHold();
            }

            @Override public boolean onDoubleTap(@NonNull MotionEvent e) {
                if (sliding || pinching) return false;
                host.onDoubleTap();
                return true;
            }
        });
        pinch = new ScaleGestureDetector(c, new ScaleGestureDetector.SimpleOnScaleGestureListener() {
            @Override public boolean onScaleBegin(@NonNull ScaleGestureDetector d) {
                pinching = true;
                sliding = false;
                pinchScale = 1f;
                host.onPinch(1f, true);
                return true;
            }

            @Override public boolean onScale(@NonNull ScaleGestureDetector d) {
                pinchScale *= d.getScaleFactor();
                host.onPinch(pinchScale, false);
                return true;
            }
        });
    }

    private View currentView;

    @SuppressLint("ClickableViewAccessibility")
    @Override
    public boolean onTouch(View v, MotionEvent e) {
        currentView = v;
        pinch.onTouchEvent(e);
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                downX = e.getX();
                downY = e.getY();
                sliding = false;
                pinching = false;
                break;
            case MotionEvent.ACTION_MOVE:
                if (!pinching && e.getPointerCount() == 1) {
                    float dy = e.getY() - downY, dx = e.getX() - downX;
                    if (!sliding && Math.abs(dy) > slop && Math.abs(dy) > Math.abs(dx) * 1.5f) {
                        sliding = true;
                        downY = e.getY();
                        host.onSlide(0f, v.getHeight(), true);
                    } else if (sliding) {
                        host.onSlide(dy, v.getHeight(), false);
                    }
                }
                break;
            default:
                break;
        }
        taps.onTouchEvent(e);
        return true;
    }
}
