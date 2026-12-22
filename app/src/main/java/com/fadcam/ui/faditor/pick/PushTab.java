package com.fadcam.ui.faditor.pick;

import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.os.SystemClock;
import android.view.MotionEvent;
import android.view.ViewConfiguration;

import androidx.annotation.NonNull;

import com.fadcam.ui.faditor.Studio;
import com.fadcam.ui.faditor.timeline.EditorTimelineView;

import java.util.Locale;

/**
 * The push tab (UX-GRP): the small tab at the right of the playhead's time. Drag it and everything after the playhead
 * slides with the finger. It shows only while there is something after the playhead to push. The timeline gives it its
 * place, its touches and the canvas; {@link Host} does the pushing.
 */
public final class PushTab {

    public interface Host {
        /** Does anything start at or after this time? */
        boolean canPush(long atMs);
        /** A push begins at this time. False = nothing to push. */
        boolean pushStart(long atMs);
        /** The finger has gone this far; answers how far things really went. */
        long pushTo(long deltaMs);
        void pushEnd(boolean commit);
        /** Tapped, not dragged: say what it does. */
        void pushTapped();
    }

    /** How often a still or playing timeline asks again whether anything is left to push. */
    private static final long ASK_MS = 250L;

    private final EditorTimelineView view;
    private final Host host;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF target = new RectF(), body = new RectF();
    private final Path icon = new Path();
    private final float dp, slop;
    private boolean shown, down, pushing;
    private long askedAt = -ASK_MS, went;
    private float downX, downY;

    public PushTab(@NonNull EditorTimelineView view, @NonNull Host host) {
        this.view = view;
        this.host = host;
        dp = view.getResources().getDisplayMetrics().density;
        slop = ViewConfiguration.get(view.getContext()).getScaledTouchSlop();
        paint.setStrokeCap(Paint.Cap.ROUND);
        paint.setStrokeJoin(Paint.Join.ROUND);
    }

    public boolean pushing() { return pushing; }

    /** Over the tab, for a pen's or mouse's label. */
    public boolean over(float x, float y) { return shown && target.contains(x, y); }

    /** An edit happened: ask at the next draw. */
    public void changed() { askedAt = -ASK_MS; }

    /**
     * @param chip     the playhead's time, whose right side the tab sits on
     * @param rulerBottom where the ruler ends and the lanes begin
     */
    public void draw(@NonNull Canvas canvas, @NonNull RectF chip, float rulerBottom, long atMs) {
        long now = SystemClock.uptimeMillis();
        if (!down && now - askedAt >= ASK_MS) {
            askedAt = now;
            shown = host.canPush(atMs);
        }
        if (!shown || chip.isEmpty()) {
            target.setEmpty();
            return;
        }
        // The finger's place: 44 dp and more, reaching up over the strip rather than down over the lanes.
        float bottom = Math.max(rulerBottom + 4f * dp, 44f * dp);
        target.set(chip.right + 2f * dp, bottom - 46f * dp, chip.right + 54f * dp, bottom);
        body.set(chip.right + 7f * dp, chip.top, chip.right + 41f * dp, Math.max(chip.bottom, chip.top + 19f * dp));
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(pushing ? Studio.ARMED : Studio.RAISED);
        canvas.drawRoundRect(body, 6f * dp, 6f * dp, paint);
        // A wall and an arrow leaving it.
        float cx = body.centerX(), cy = body.centerY(), u = dp * 0.75f;
        icon.rewind();
        icon.moveTo(cx - 9f * u, cy - 7f * u); icon.lineTo(cx - 9f * u, cy + 7f * u);
        icon.moveTo(cx - 4f * u, cy); icon.lineTo(cx + 9f * u, cy);
        icon.moveTo(cx + 4f * u, cy - 5f * u); icon.lineTo(cx + 9f * u, cy); icon.lineTo(cx + 4f * u, cy + 5f * u);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(2f * dp);
        paint.setColor(pushing ? Studio.GROUND : Studio.INK);
        canvas.drawPath(icon, paint);
        if (!pushing) return;
        String far = String.format(Locale.US, "%+.2f s", went / 1000.0);
        paint.setStyle(Paint.Style.FILL);
        paint.setTextSize(12f * dp);
        float w = paint.measureText(far), left = body.right + 5f * dp;
        paint.setColor(Studio.GROUND);
        canvas.drawRoundRect(left, body.top, left + w + 12f * dp, body.bottom, 6f * dp, 6f * dp, paint);
        paint.setColor(Studio.ARMED);
        canvas.drawText(far, left + 6f * dp, body.centerY() - (paint.ascent() + paint.descent()) / 2f, paint);
    }

    /** True when this touch is the tab's. Nothing moves until the finger does, however long it rests. */
    public boolean touch(@NonNull MotionEvent e, long atMs, float pxPerSecond) {
        int action = e.getActionMasked();
        if (action == MotionEvent.ACTION_DOWN) {
            down = false;
            if (!over(e.getX(), e.getY())) return false;
            down = true;
            downX = e.getX();
            downY = e.getY();
            if (view.getParent() != null) view.getParent().requestDisallowInterceptTouchEvent(true);
            return true;
        }
        if (!down) return false;
        if (action == MotionEvent.ACTION_POINTER_DOWN) {
            // A second finger means something else (a pinch): put it all back.
            end(false);
            return true;
        }
        if (action == MotionEvent.ACTION_MOVE) {
            float dx = e.getX() - downX;
            if (!pushing) {
                if (Math.abs(dx) <= slop) return true;
                if (!host.pushStart(atMs)) { down = false; return true; }
                pushing = true;
                downX += Math.signum(dx) * slop;    // start from where it is, without a jump
                dx = e.getX() - downX;
            }
            went = host.pushTo(Math.round(dx / pxPerSecond * 1000.0));
            view.invalidate();
        } else if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
            boolean tap = !pushing && action == MotionEvent.ACTION_UP
                    && Math.hypot(e.getX() - downX, e.getY() - downY) <= slop;
            end(action == MotionEvent.ACTION_UP);
            if (tap) host.pushTapped();
        }
        return true;
    }

    private void end(boolean commit) {
        boolean was = pushing;
        down = pushing = false;
        went = 0L;
        changed();
        if (was) host.pushEnd(commit);
        view.invalidate();
    }
}
