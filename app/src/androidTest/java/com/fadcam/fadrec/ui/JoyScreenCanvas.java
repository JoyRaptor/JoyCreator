package com.fadcam.fadrec.ui;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.PixelFormat;
import android.os.SystemClock;
import android.util.Log;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowManager;
import android.widget.FrameLayout;

import cc.joycreator.joybrush.android.screen.ScreenPaint;

/**
 * FLD-f step 3, for the test only: the recorder's surface with JoyBrush's canvas under it, in a window of its own. Today's surface
 * stays on top with the words and shapes; pen and rubber strokes go to JoyBrush. Drawing switched on puts JoyBrush's canvas up,
 * switched off leaves a plain picture and lets its graphics go. Until JoyBrush is ready, and on a board page, a stroke is today's.
 */
final class JoyScreenCanvas extends AnnotationView {
    static final String TAG = "JoyScreenCanvas";

    final ScreenPaint paint;
    private final FrameLayout below;
    private final WindowManager windows;
    private View joy;
    private Bitmap picture;
    private boolean wanted, closing, mine, rubber;
    private int colour = 0xFFFF0000, wide = 8;
    /** How long JoyBrush took to be ready after drawing was switched on; -1 = not yet. */
    volatile long readyAfterMs = -1;
    volatile String problem;

    JoyScreenCanvas(Context context) {
        super(context);
        paint = new ScreenPaint(context);
        paint.setOnProblem(words -> { problem = words; Log.w(TAG, "PROBLEM " + words); });
        windows = (WindowManager) context.getSystemService(Context.WINDOW_SERVICE);
        below = new FrameLayout(context);
        below.setVisibility(GONE);
        WindowManager.LayoutParams p = new WindowManager.LayoutParams(-1, -1, WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE | WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
                        | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN | WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED, PixelFormat.TRANSLUCENT);
        p.gravity = Gravity.TOP | Gravity.START;
        windows.addView(below, p);          // before this one's own window, so it lies under it
    }

    boolean paintUp() { return joy != null; }

    @Override public void setEnabled(boolean on) {
        super.setEnabled(on);
        if (paint == null) return;
        wanted = on;
        if (on && joy == null) up();
        else if (!on && joy != null && !closing) down();
    }

    private void up() {
        long asked = SystemClock.uptimeMillis();
        readyAfterMs = -1;
        brush();
        joy = paint.open(() -> {
            readyAfterMs = SystemClock.uptimeMillis() - asked;
            Log.i(TAG, "ready after " + readyAfterMs + " ms");
            postDelayed(() -> { if (joy != null) { picture = null; invalidate(); } }, 100);     // its own first frame is up by then
        });
        below.addView(joy);
        below.setVisibility(VISIBLE);
    }

    private void down() {
        closing = true;
        paint.close(shot -> {
            picture = shot;
            invalidate();
            postDelayed(() -> {
                below.removeAllViews();
                below.setVisibility(GONE);
                joy = null;
                closing = false;
                Log.i(TAG, "graphics let go, picture " + (shot != null));
                if (wanted) up();
            }, 50);
        });
    }

    private void brush() {
        if (paint == null) return;
        if (rubber) paint.eraser(wide * 2f); else paint.pen(colour, wide);
    }

    @Override public void setColor(int c) { super.setColor(c); colour = c; rubber = false; brush(); }
    @Override public void setStrokeWidth(int w) { super.setStrokeWidth(w); wide = w; brush(); }
    @Override public void setPenMode() { super.setPenMode(); rubber = false; brush(); }
    @Override public void setEraserMode() { super.setEraserMode(); rubber = true; brush(); }
    @Override public void undo() { if (paint.getCanUndo()) paint.undo(); else super.undo(); }
    @Override public void redo() { if (paint.getCanRedo()) paint.redo(); else super.redo(); }

    @Override public boolean onTouchEvent(MotionEvent e) {
        if (!isEnabled()) return false;
        if (e.getActionMasked() == MotionEvent.ACTION_DOWN)
            mine = joy != null && paint.getReady() && !isSelectionMode() && !isBlackboardMode() && !isWhiteboardMode();
        return mine && joy != null ? joy.dispatchTouchEvent(e) || true : super.onTouchEvent(e);
    }

    @Override protected void onDraw(Canvas canvas) {
        if (picture != null) canvas.drawBitmap(picture, 0, 0, null);
        super.onDraw(canvas);
    }

    @Override protected void onDetachedFromWindow() {
        super.onDetachedFromWindow();
        if (below.isAttachedToWindow()) windows.removeViewImmediate(below);
    }
}
