package com.fadcam.fadrec.ui.fan;

import android.content.Context;
import android.graphics.PixelFormat;
import android.graphics.Point;
import android.graphics.Rect;
import android.os.Build;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowInsets;
import android.view.WindowManager;
import android.widget.FrameLayout;

import androidx.annotation.NonNull;

/**
 * The floating recorder's fan look (owner's pick, 12-23): a slim tab, and buttons around the thumb. It stands beside the classic menu:
 * the service opens and closes either one the same way, and the fan presses the classic menu's own controls through {@link FanHost}.
 *
 * <p>A tap on the tab opens it. Sliding out of the tab opens it too, and letting go on a button does that button: one touch.
 * Dragging the tab along its edge, or holding it first, moves it.</p>
 */
public final class Fan implements View.OnTouchListener {

    private static final int DECIDE_DP = 8, HOLD_MS = 350, OUTSIDE_MS = 70;
    private static final int UNDECIDED = 0, MOVE = 1, SLIDE = 2;

    private final Context c;
    private final WindowManager wm;
    private final FanHost host;
    private final ViewGroup holder;
    private final View.OnTouchListener classicDrag;
    private final FanTab tab;
    private final FanPanel panel;
    private final WindowManager.LayoutParams at;
    private final boolean joybot;
    private final float d;
    private FanEdge edge = FanEdge.RIGHT;
    private boolean open;
    private int finger;
    private float downX, downY;
    private long downAt;
    private final Runnable outside;

    /**
     * Its window goes up now, so the tab's window must be added after it to lie on top.
     *
     * @param holder      the tab's own view, which gets the new tab drawn in it
     * @param classicDrag moves the tab's window and snaps it; it also does the plain tap
     */
    public Fan(@NonNull Context c, WindowManager wm, FanHost host, ViewGroup holder, View.OnTouchListener classicDrag) {
        this.c = c;
        this.wm = wm;
        this.host = host;
        this.holder = holder;
        this.classicDrag = classicDrag;
        d = c.getResources().getDisplayMetrics().density;
        joybot = FanLook.joybotTab(c);
        outside = () -> { if (open) host.toggle(); };
        panel = new FanPanel(c, host, this::place);
        panel.setOnTouchListener((v, e) -> {
            // a touch on the app closes it, and still reaches the app; on the tab, the tab decides
            if (e.getActionMasked() == MotionEvent.ACTION_OUTSIDE) panel.postDelayed(outside, OUTSIDE_MS);
            return e.getActionMasked() == MotionEvent.ACTION_OUTSIDE;
        });
        at = new WindowManager.LayoutParams(1, 1, Build.VERSION.SDK_INT >= 26 ? WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
                : WindowManager.LayoutParams.TYPE_PHONE, WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                | WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL | WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH
                | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS, PixelFormat.TRANSLUCENT);
        at.gravity = Gravity.TOP | Gravity.START;
        at.windowAnimations = 0;
        if (Build.VERSION.SDK_INT >= 28) {
            at.layoutInDisplayCutoutMode = Build.VERSION.SDK_INT >= 30 ? WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
                    : WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES;
        }
        wm.addView(panel, at);

        tab = new FanTab(c, joybot);
        holder.setBackground(null);
        for (int i = 0; i < holder.getChildCount(); i++) holder.getChildAt(i).setVisibility(View.GONE);
        holder.addView(tab, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        holder.setOnTouchListener(this);
        refresh();
    }

    public void open() {
        open = true;
        int[] xy = new int[2];
        holder.getLocationOnScreen(xy);
        panel.open(new Rect(xy[0], xy[1], xy[0] + holder.getWidth(), xy[1] + holder.getHeight()), area(), edge);
        refresh();
    }

    public void close() {
        open = false;
        panel.removeCallbacks(outside);
        panel.close();
        refresh();
    }

    public boolean isOpen() { return open; }

    /** Something changed: the take, the drawing, the webcam. */
    public void refresh() {
        boolean take = host.taking() && host.tinted();
        tab.state(open, take, take && host.paused(), host.drawing());
        panel.refresh();
    }

    public void time() { panel.time(); }

    /** The tab was put somewhere. @param left it is in the left half */
    public void tabAt(FanEdge e, boolean left) {
        edge = e;
        tab.at(e, left);
    }

    /** The tab's size at that edge, in pixels. */
    public int tabWidth(FanEdge e) { return px(e.lies() ? FanTab.length(joybot) : FanTab.thick(joybot, e)); }
    public int tabHeight(FanEdge e) { return px(e.lies() ? FanTab.thick(joybot, e) : FanTab.length(joybot)); }

    /** Takes the fan down. The caller gives the tab's view its classic face back. */
    public void remove() {
        panel.removeCallbacks(outside);
        panel.animate().cancel();
        wm.removeView(panel);
        holder.removeView(tab);
    }

    // ---- the finger on the tab

    @Override public boolean onTouch(View v, MotionEvent e) {
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                panel.removeCallbacks(outside);
                finger = UNDECIDED;
                downX = e.getRawX();
                downY = e.getRawY();
                downAt = e.getEventTime();
                classicDrag.onTouch(v, e);
                return true;
            case MotionEvent.ACTION_MOVE:
                if (finger == UNDECIDED) decide(e);
                if (finger == MOVE) classicDrag.onTouch(v, e);
                else if (finger == SLIDE) panel.slide(e.getRawX(), e.getRawY());
                return true;
            case MotionEvent.ACTION_UP:
                if (finger != SLIDE) return classicDrag.onTouch(v, e);
                panel.release();
                if (open && !panel.cardOpen()) host.toggle();
                return true;
            case MotionEvent.ACTION_CANCEL:
                if (finger == SLIDE && open) host.toggle();
                if (finger == MOVE) {
                    MotionEvent up = MotionEvent.obtain(e);
                    up.setAction(MotionEvent.ACTION_UP);
                    classicDrag.onTouch(v, up);
                    up.recycle();
                }
                return true;
            default:
                return true;
        }
    }

    private void decide(MotionEvent e) {
        float dx = e.getRawX() - downX, dy = e.getRawY() - downY;
        if (Math.hypot(dx, dy) < DECIDE_DP * d) return;
        float in = edge == FanEdge.RIGHT ? -dx : edge == FanEdge.LEFT ? dx : edge == FanEdge.TOP ? dy : -dy;
        float along = Math.abs(edge.upright() ? dy : dx);
        boolean slides = edge != FanEdge.MIDDLE && in > along && e.getEventTime() - downAt < HOLD_MS && FanLook.slide(c);
        finger = slides ? SLIDE : MOVE;
        if (open != slides) host.toggle();       // sliding opens it, moving the tab puts it away
        if (open && panel.cardOpen()) {          // slid from the tab with a card up: start from the ring
            host.toggle();
            finger = MOVE;
        }
    }

    // ---- places

    private void place() {
        at.x = panel.window.left;
        at.y = panel.window.top;
        at.width = panel.window.width();
        at.height = panel.window.height();
        wm.updateViewLayout(panel, at);
    }

    /** The screen without the system's bars. */
    private Rect area() {
        if (Build.VERSION.SDK_INT >= 30) {
            android.view.WindowMetrics m = wm.getMaximumWindowMetrics();
            android.graphics.Insets i = m.getWindowInsets().getInsetsIgnoringVisibility(WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout());
            Rect r = new Rect(m.getBounds());
            return new Rect(r.left + i.left, r.top + i.top, r.right - i.right, r.bottom - i.bottom);
        }
        Point real = new Point(), app = new Point();
        wm.getDefaultDisplay().getRealSize(real);
        wm.getDefaultDisplay().getSize(app);
        int id = c.getResources().getIdentifier("status_bar_height", "dimen", "android");
        int top = id != 0 ? c.getResources().getDimensionPixelSize(id) : px(24);
        return new Rect(0, top, app.x, Math.min(real.y, Math.max(app.y, real.y - px(48))));
    }

    private int px(float dp) { return Math.round(dp * d); }
}
