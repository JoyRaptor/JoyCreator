package com.fadcam.ui.faditor.tools.sound;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.os.Bundle;
import android.view.MotionEvent;
import android.view.View;
import android.view.accessibility.AccessibilityNodeInfo;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.fadcam.ui.faditor.Studio;

/**
 * The sound drawer's pan control, standing at right angles to the volume slider (owner's notes,
 * 2026-12-13: "up is left and down is right"). Pan runs -1 (full left) at the top through 0
 * (centre, a true no-op) in the middle to +1 (full right) at the bottom. A drag reports every
 * move and a start/stop pair around it, so the caller records ONE undo step per gesture, as the
 * horizontal slider it replaces did. Values within 3% of centre snap to centre.
 */
public final class VerticalPanSlider extends View {

    /** What the slider reports back. */
    public interface Listener {
        void onStart();
        void onPan(float pan);
        void onStop();
    }

    private static final float SNAP = 0.03f;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint text = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final float density;
    private float pan;
    private int accent = Studio.ARMED;
    @Nullable private Listener listener;

    public VerticalPanSlider(@NonNull Context ctx) {
        super(ctx);
        density = ctx.getResources().getDisplayMetrics().density;
        text.setTextAlign(Paint.Align.CENTER);
        text.setTextSize(9f * ctx.getResources().getDisplayMetrics().scaledDensity);
        text.setColor(Studio.DRAWER_LABEL);
        setFocusable(true);
        setClickable(true);
    }

    public void setListener(@Nullable Listener l) { listener = l; }

    public void setAccent(int colour) { accent = colour; invalidate(); }

    /** Set from the model (no listener call). */
    public void setPan(float p) {
        p = clamp(p);
        if (p == pan) return;
        pan = p;
        invalidate();
    }

    public float getPan() { return pan; }

    private static float clamp(float p) { return Math.max(-1f, Math.min(1f, p)); }

    private float trackTop() { return getPaddingTop() + 12f * density; }

    private float trackBottom() { return getHeight() - getPaddingBottom() - 12f * density; }

    @Override protected void onMeasure(int widthSpec, int heightSpec) {
        setMeasuredDimension(resolveSize(Math.round(36 * density), widthSpec),
                resolveSize(Math.round(96 * density), heightSpec));
    }

    @Override protected void onDraw(@NonNull Canvas c) {
        float cx = getWidth() / 2f;
        float top = trackTop(), bottom = trackBottom();
        if (bottom <= top) return;
        float mid = (top + bottom) / 2f;
        float tw = 4f * density;
        paint.setColor(com.fadcam.ui.faditor.tools.ObjectDrawer.Kit.TRACK);
        c.drawRoundRect(cx - tw / 2f, top, cx + tw / 2f, bottom, tw / 2f, tw / 2f, paint);
        // Centre tick: where "no pan" lives.
        paint.setColor(Studio.DRAWER_LABEL);
        c.drawRect(cx - 5f * density, mid - 0.5f * density, cx + 5f * density, mid + 0.5f * density, paint);
        float y = mid + pan * (bottom - top) / 2f;
        paint.setColor(accent);
        c.drawRect(cx - tw / 2f, Math.min(mid, y), cx + tw / 2f, Math.max(mid, y), paint);
        c.drawCircle(cx, y, 7f * density, paint);
        float ascent = -text.ascent();
        c.drawText("L", cx, getPaddingTop() + ascent, text);
        c.drawText("R", cx, getHeight() - getPaddingBottom() - text.descent(), text);
    }

    @Override public boolean onTouchEvent(@NonNull MotionEvent e) {
        if (!isEnabled()) return false;
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                // The drawer scrolls vertically; this control owns its vertical drags.
                if (getParent() != null) getParent().requestDisallowInterceptTouchEvent(true);
                setPressed(true);
                if (listener != null) listener.onStart();
                track(e.getY());
                return true;
            case MotionEvent.ACTION_MOVE:
                track(e.getY());
                return true;
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                if (e.getActionMasked() == MotionEvent.ACTION_UP) track(e.getY());
                setPressed(false);
                if (getParent() != null) getParent().requestDisallowInterceptTouchEvent(false);
                if (listener != null) listener.onStop();
                return true;
            default:
                return super.onTouchEvent(e);
        }
    }

    private void track(float y) {
        float top = trackTop(), bottom = trackBottom();
        if (bottom <= top) return;
        float p = clamp(((y - top) / (bottom - top)) * 2f - 1f);
        if (Math.abs(p) < SNAP) p = 0f;
        userSet(p);
    }

    private void userSet(float p) {
        p = clamp(p);
        if (p == pan) return;
        pan = p;
        invalidate();
        if (listener != null) listener.onPan(p);
    }

    // TalkBack: a range it can step, like a SeekBar.
    @Override public void onInitializeAccessibilityNodeInfo(@NonNull AccessibilityNodeInfo info) {
        super.onInitializeAccessibilityNodeInfo(info);
        info.setClassName(android.widget.SeekBar.class.getName());
        info.setRangeInfo(AccessibilityNodeInfo.RangeInfo.obtain(
                AccessibilityNodeInfo.RangeInfo.RANGE_TYPE_FLOAT, -1f, 1f, pan));
        info.addAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_FORWARD);
        info.addAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_BACKWARD);
    }

    @Override public boolean performAccessibilityAction(int action, @Nullable Bundle args) {
        if (action == AccessibilityNodeInfo.ACTION_SCROLL_FORWARD
                || action == AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD) {
            float step = action == AccessibilityNodeInfo.ACTION_SCROLL_FORWARD ? 0.1f : -0.1f;
            if (listener != null) listener.onStart();
            userSet(Math.round((pan + step) * 10f) / 10f);
            if (listener != null) listener.onStop();
            return true;
        }
        return super.performAccessibilityAction(action, args);
    }
}
