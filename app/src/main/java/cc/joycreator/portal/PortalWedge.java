package cc.joycreator.portal;

import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.media.AudioManager;
import android.os.Bundle;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.accessibility.AccessibilityNodeInfo;

import androidx.annotation.NonNull;

import com.fadcam.R;

/**
 * How loud the computer is on this phone, at the side of the live screen: it grows out of the ear while a finger slides there, and
 * is not to be seen otherwise. Wide at the top, where it is loud, and thin where it is quiet, so nobody takes it for a place in a
 * film. A finger moves it from where it is, one to one. It is the phone's own volume.
 */
final class PortalWedge extends View {

    private final AudioManager manager;
    private final PortalVolume.Ear ear;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final float dp;
    private float level, y0, from;
    private boolean slides;
    private int before;
    private final Runnable rest = this::rest;

    /** What else stands in its column steps aside while it is there. */
    interface Seen {
        void seen(boolean on);
    }

    private final Seen seen;
    private float foot;

    PortalWedge(Context c, PortalVolume.Ear ear, Seen seen) {
        super(c);
        this.ear = ear;
        this.seen = seen;
        dp = getResources().getDisplayMetrics().density;
        manager = (AudioManager) c.getSystemService(Context.AUDIO_SERVICE);
        paint.setTypeface(PortalSkin.archivo(c));
        paint.setTextAlign(Paint.Align.CENTER);
        setContentDescription(c.getString(R.string.portal_side_volume));
        setFocusable(true);
        setAlpha(0);
    }

    private void rest() {
        animate().alpha(0).setDuration(PortalOmniNames.still(getContext()) ? 0 : 200);
        seen.seen(false);
    }

    private void come() {
        removeCallbacks(rest);
        animate().cancel();
        setAlpha(1);
        seen.seen(true);
    }

    private float tall() {
        return Math.min(210 * dp, getHeight() - 90 * dp);
    }

    boolean works() {
        return manager != null && !manager.isVolumeFixed();
    }

    private int most() {
        return Math.max(1, manager.getStreamMaxVolume(AudioManager.STREAM_MUSIC));
    }

    private float now() {
        return works() ? manager.getStreamVolume(AudioManager.STREAM_MUSIC) / (float) most() : 0;
    }

    /** The phone's own keys may have turned it, or the ear was tapped. */
    void look() {
        if (!slides) level = now();
        invalidate();
    }

    /** A tap on the ear turned it on. Where the phone is silent nothing would be heard: it is as loud again as it was. */
    void heard() {
        if (works() && now() <= 0) turn(before > 0 ? before : Math.max(1, Math.round(.4f * most())));
        look();
    }

    private boolean turn(int step) {
        try {
            manager.setStreamVolume(AudioManager.STREAM_MUSIC, step, 0);
            return true;
        } catch (SecurityException e) {                 // "Do not disturb" keeps it
            return false;
        }
    }

    /** A slide that begins on the ear is this one's. */
    @SuppressLint("ClickableViewAccessibility")
    void on(View sign) {
        if (works()) sign.setOnTouchListener((v, e) -> touch(v, e));
    }

    private boolean touch(View v, MotionEvent e) {
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                y0 = e.getRawY();
                from = now();
                slides = false;
                return false;
            case MotionEvent.ACTION_MOVE:
                float up = y0 - e.getRawY();
                if (!slides) {
                    if (Math.abs(up) < ViewConfiguration.get(getContext()).getScaledTouchSlop()) return false;
                    slides = true;
                    come();
                    // Its light ends right under the finger, as far as all of it stays on the glass.
                    int[] here = new int[2];
                    getLocationOnScreen(here);
                    foot = Math.max(tall() + 66 * dp, Math.min(getHeight() - 16 * dp, e.getRawY() - here[1] + from * tall()));
                    getParent().requestDisallowInterceptTouchEvent(true);
                    y0 = e.getRawY();
                    up = 0;
                    MotionEvent no = MotionEvent.obtain(e);
                    no.setAction(MotionEvent.ACTION_CANCEL);
                    v.onTouchEvent(no);
                    no.recycle();
                }
                level = Math.max(0, Math.min(1, from + up / Math.max(1, bottom() - top())));
                set();
                invalidate();
                return true;
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                boolean slid = slides;
                slides = false;
                if (slid && Math.round(level * most()) == 0 && ear.hears()) {
                    before = Math.round(from * most());
                    ear.hush();
                }
                look();
                if (slid) postDelayed(rest, 120);
                return slid;
            default:
                return slides;
        }
    }

    private void set() {
        int step = Math.round(level * most());
        if (step != manager.getStreamVolume(AudioManager.STREAM_MUSIC)) {
            if (!turn(step)) return;
            performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
        }
        if (step > 0 && !ear.hears()) ear.hear();
    }

    private float top() {
        return foot - tall();
    }

    private float bottom() {
        return foot;
    }

    @Override protected void onDraw(@NonNull Canvas c) {
        float x = getWidth() / 2f;
        boolean on = ear.hears();
        paint.setShadowLayer(3 * dp, 0, 0, 0xB0000000);
        PortalVolume.light(c, paint, x, bottom(), x, top(), 0, 1, on || slides ? level : 0, dp);
        float sp = getResources().getDisplayMetrics().scaledDensity;
        paint.setTextSize(Math.min(21 * sp, 25 * dp));
        paint.setColor(PortalSkin.INK);
        paint.setShadowLayer(3 * dp, 0, 0, 0xFF000000);
        c.drawText(String.valueOf(Math.round(level * 100)), x, top() - 22 * dp, paint);
        paint.clearShadowLayer();
    }

    @Override public void onInitializeAccessibilityNodeInfo(AccessibilityNodeInfo info) {
        super.onInitializeAccessibilityNodeInfo(info);
        info.setClassName("android.widget.SeekBar");
        info.setRangeInfo(AccessibilityNodeInfo.RangeInfo.obtain(AccessibilityNodeInfo.RangeInfo.RANGE_TYPE_PERCENT, 0, 100,
                Math.round(now() * 100)));
        info.addAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_FORWARD);
        info.addAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_BACKWARD);
    }

    @Override public boolean performAccessibilityAction(int action, Bundle args) {
        boolean up = action == AccessibilityNodeInfo.ACTION_SCROLL_FORWARD;
        if (!works() || !up && action != AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD) return super.performAccessibilityAction(action, args);
        foot = getHeight() - 60 * dp;
        come();
        postDelayed(rest, 1200);
        level = Math.max(0, Math.min(1, now() + (up ? 1f : -1f) / most()));
        set();
        look();
        return true;
    }
}
