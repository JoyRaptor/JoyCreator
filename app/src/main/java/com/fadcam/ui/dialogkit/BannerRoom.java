package com.fadcam.ui.dialogkit;

import android.graphics.Rect;
import android.os.Build;
import android.view.Gravity;
import android.view.View;
import android.view.ViewTreeObserver;
import android.view.WindowManager;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;

import java.util.Arrays;

/**
 * Where a banner over a sheet stands while a field of that sheet is typed in: above the field or between it and the
 * keyboard, whichever is roomier, and no taller than that. A field that moves (another line, the keyboard comes or goes) is
 * measured again once it stands still, so a message never jumps about while someone types.
 */
final class BannerRoom implements ViewTreeObserver.OnPreDrawListener, Runnable {

    /** Tells the banner how tall its window may be, px; {@link #ANY} when no field is in the way. */
    interface Fit { void to(int px); }

    static final int ANY = Integer.MAX_VALUE;
    /** How long the field has to stand still, ms, and how far it has to have moved, dp. */
    private static final long STILL_MS = 150L;
    private static final float MOVED = 8f;

    /** The one that watches for the banner that is up. */
    @Nullable private static BannerRoom now;

    private final View layer, under;
    private final Fit fit;
    private final int side, top;
    private boolean high;
    /** Above the field, below it, and all there is above the keyboard: as last seen, and as the banner was last fitted to. Null with no field typed in. */
    @Nullable private int[] seen, used;

    /** {@code under}: the window the banner stands over; {@code side}, {@code top}: the empty room round the card, px. */
    BannerRoom(@NonNull View layer, @NonNull View under, @NonNull Fit fit, int side, int top) {
        this.layer = layer;
        this.under = under;
        this.fit = fit;
        this.side = side;
        this.top = top;
    }

    /** Fills in where the window stands. With no field, one with buttons stands at the top: a sheet's own are at the bottom. */
    void place(@NonNull WindowManager.LayoutParams w, boolean buttons, int raised) {
        seen = used = rooms(under);
        high = used == null ? buttons : used[0] >= used[1];
        stand(w, high || used != null ? 0 : Math.max(0, raised - side));
    }

    private void stand(@NonNull WindowManager.LayoutParams w, int y) {
        fit.to(used == null ? ANY : Math.min(used[high ? 0 : 1], used[2]));
        // A small phone on its side in large letters: two lines and the buttons are taller than all that the keyboard leaves,
        // and behind it the buttons were a sliver nobody could read. There it stands in front of the keyboard for its seconds.
        boolean front = false;
        if (used != null) {
            layer.setPadding(side, top, side, 0);
            layer.measure(View.MeasureSpec.makeMeasureSpec(w.width, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED));
            front = layer.getMeasuredHeight() > used[2];
        }
        if (front) high = true;
        w.flags = front ? w.flags & ~WindowManager.LayoutParams.FLAG_ALT_FOCUSABLE_IM : w.flags | WindowManager.LayoutParams.FLAG_ALT_FOCUSABLE_IM;
        w.softInputMode = front ? WindowManager.LayoutParams.SOFT_INPUT_ADJUST_NOTHING : WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE;
        w.gravity = (high ? Gravity.TOP : Gravity.BOTTOM) | Gravity.CENTER_HORIZONTAL;
        w.y = y;
        // (against a field the card's own edge is room enough)
        layer.setPadding(side, top, side, high && used != null ? 0 : side);
    }

    void watch() {
        stop();
        now = this;
        under.getViewTreeObserver().addOnPreDrawListener(this);
    }

    static void stop() {
        BannerRoom r = now;
        now = null;
        if (r == null) return;
        r.layer.removeCallbacks(r);
        r.under.getViewTreeObserver().removeOnPreDrawListener(r);
    }

    @Override
    public boolean onPreDraw() {
        int[] is = rooms(under);
        if (!Arrays.equals(is, seen)) {
            seen = is;
            layer.removeCallbacks(this);
            layer.postDelayed(this, STILL_MS);
        }
        return true;
    }

    @Override
    public void run() {
        if (now != this || layer.getParent() == null || !(layer.getLayoutParams() instanceof WindowManager.LayoutParams)) return;
        int[] is = rooms(under);
        if (is == null ? used == null : used != null && !moved(is[0], used[0]) && !moved(is[1], used[1]) && !moved(is[2], used[2])) return;
        WindowManager.LayoutParams w = (WindowManager.LayoutParams) layer.getLayoutParams();
        used = is;
        // It changes sides only when it would lie on the field where it is, and there is more room on the other one.
        if (is != null && layer.getHeight() > is[high ? 0 : 1] && is[high ? 1 : 0] > is[high ? 0 : 1]) high = !high;
        stand(w, high || is != null ? 0 : w.y);
        try {
            ((WindowManager) layer.getContext().getSystemService(android.content.Context.WINDOW_SERVICE)).updateViewLayout(layer, w);
        } catch (RuntimeException e) {
            android.util.Log.w("JoyBanner", "its window was gone already", e);
        }
    }

    private boolean moved(int a, int b) { return Math.abs((long) a - b) >= MOVED * under.getResources().getDisplayMetrics().density; }

    /** The room above and below the field in that window the keyboard is up for, and above the keyboard, px, or null. A field out of sight is in nobody's way. */
    @Nullable
    private static int[] rooms(@NonNull View over) {
        View f = over.findFocus();
        if (f == null || !f.onCheckIsTextEditor()) return null;
        Rect screen = new Rect(), part = new Rect();
        over.getWindowVisibleDisplayFrame(screen);
        int keys = screen.bottom;
        int[] at = new int[2];
        if (Build.VERSION.SDK_INT < 30) {                                       // older Android only tells how much of the screen is left
            android.util.DisplayMetrics m = over.getResources().getDisplayMetrics();
            if (m.heightPixels - keys <= 100 * m.density) return null;
        } else {
            WindowInsetsCompat i = ViewCompat.getRootWindowInsets(over);
            if (i != null && !i.isVisible(WindowInsetsCompat.Type.ime())) return null;
            int up = i == null ? 0 : i.getInsets(WindowInsetsCompat.Type.ime()).bottom;
            over.getLocationOnScreen(at);
            if (up > 0) keys = Math.min(keys, at[1] + over.getHeight() - up);
        }
        f.getLocationOnScreen(at);
        if (!f.getLocalVisibleRect(part) || at[1] + part.top >= keys) return new int[] {ANY, 0, keys - screen.top};
        return new int[] {Math.max(0, at[1] + part.top - screen.top), Math.max(0, keys - at[1] - part.bottom), keys - screen.top};
    }
}
