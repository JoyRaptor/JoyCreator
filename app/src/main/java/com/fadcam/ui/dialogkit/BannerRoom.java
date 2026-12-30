package com.fadcam.ui.dialogkit;

import android.graphics.Rect;
import android.os.Build;
import android.text.Layout;
import android.view.Gravity;
import android.view.View;
import android.view.ViewTreeObserver;
import android.view.WindowManager;
import android.widget.TextView;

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
        // (against a field the card's own edge is room enough. First the edges, then the fit, which counts them)
        int foot = high && used != null ? 0 : side;
        layer.setPadding(side, top, side, foot);
        fit.to(used == null ? ANY : Math.min(used[high ? 0 : 1], used[2]));
        // A small phone on its side in large letters: two lines and the buttons are taller than all that the keyboard leaves,
        // and behind it the buttons were a sliver nobody could read. There it stands in front of the keyboard for its seconds.
        boolean front = false;
        int tall = 0;
        if (used != null) {
            layer.measure(View.MeasureSpec.makeMeasureSpec(w.width, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED));
            tall = layer.getMeasuredHeight() - foot;
            front = tall > used[2];
        }
        if (front) {
            high = true;
            layer.setPadding(side, top, side, 0);
        }
        // Its height in so many words: a window that was up before the keyboard is let past it a moment later, and one that
        // only wraps its card stayed as low as it had been squeezed, with one line.
        w.height = front ? tall : WindowManager.LayoutParams.WRAP_CONTENT;
        w.flags = front ? w.flags & ~WindowManager.LayoutParams.FLAG_ALT_FOCUSABLE_IM : w.flags | WindowManager.LayoutParams.FLAG_ALT_FOCUSABLE_IM;
        w.softInputMode = front ? WindowManager.LayoutParams.SOFT_INPUT_ADJUST_NOTHING : WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE;
        w.gravity = (high ? Gravity.TOP : Gravity.BOTTOM) | Gravity.CENTER_HORIZONTAL;
        w.y = y;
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
        Typed t = typed(over, false);
        if (t == null) return null;
        int all = t.keys - t.top;
        return t.out ? new int[] {ANY, 0, all} : new int[] {Math.max(0, t.at.top - t.top), Math.max(0, t.keys - t.at.bottom), all};
    }

    /** What is being typed in, on the screen, px: where it is, where the screen begins under its status bar, and where the keyboard does. */
    static final class Typed {
        final Rect at = new Rect();
        int top, keys;
        /** Scrolled out of sight, or behind the keyboard. */
        boolean out;
    }

    /** A field that may grow past this many lines is a page: only the line being written counts there. Joybot's stops at four. */
    private static final int PAGE_LINES = 6;

    /** The field in that window the keyboard is up for, or null. {@code line}: of a page, only the line being written. */
    @Nullable
    static Typed typed(@NonNull View over, boolean line) {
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
            // (counted from the window's own bottom: a room that has already made way for the keyboard ends above it, and
            // counted from there the field itself was "behind the keyboard" and the message stayed on it)
            View all = over.getRootView();
            all.getLocationOnScreen(at);
            if (up > 0) keys = Math.min(keys, at[1] + all.getHeight() - up);
        }
        f.getLocationOnScreen(at);
        Typed t = new Typed();
        t.top = screen.top;
        t.keys = keys;
        t.out = !f.getLocalVisibleRect(part);                                   // (it counts from the top of what the field holds, scrolled or not)
        if (line && !t.out && f instanceof TextView) {
            TextView w = (TextView) f;
            Layout l = w.getLayout();
            if (l != null && (w.getMaxLines() < 0 || w.getMaxLines() > PAGE_LINES)) {
                int n = l.getLineForOffset(Math.max(0, w.getSelectionEnd()));
                t.out = !part.intersect(part.left, l.getLineTop(n) + w.getTotalPaddingTop(), part.right, l.getLineBottom(n) + w.getTotalPaddingTop());
            }
        }
        t.at.set(part);
        t.at.offset(at[0] - f.getScrollX(), at[1] - f.getScrollY());
        t.out |= t.at.top >= keys;
        return t;
    }
}
