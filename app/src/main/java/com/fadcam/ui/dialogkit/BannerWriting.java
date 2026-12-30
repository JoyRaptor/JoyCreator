package com.fadcam.ui.dialogkit;

import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewTreeObserver;
import android.widget.FrameLayout;

import androidx.annotation.NonNull;

/**
 * Keeps a banner on the screen itself (no sheet open) off the line being written: it stands just above the keyboard, which is
 * where people write, and "Couldn't save your words" lay on those very words (12-25). Then it stands at the top instead.
 *
 * <p>It moves when the keyboard comes, if it must, and once more if the writing reaches it, and never again: a message does not
 * jump about while someone types. With nobody typing it does nothing at all.</p>
 */
final class BannerWriting implements ViewTreeObserver.OnPreDrawListener, Runnable {

    /** How long the writing has to be on it before it moves, ms: a page still rolling to its line is not writing. */
    private static final long STILL_MS = 150L;

    private final ViewGroup host, layer;
    private final View card;
    private final FrameLayout.LayoutParams clp;
    private final BannerRoom.Fit fit;
    private final int head;
    private boolean typing, waiting, turned;

    /** {@code fit}: how tall the card may be, px; {@code head}: how far Joybot's head rises over the card, px. */
    BannerWriting(@NonNull ViewGroup host, @NonNull ViewGroup layer, @NonNull FrameLayout.LayoutParams clp, @NonNull BannerRoom.Fit fit, int head) {
        this.host = host;
        this.layer = layer;
        this.card = layer.getChildAt(0);
        this.clp = clp;
        this.fit = fit;
        this.head = head;
        host.getViewTreeObserver().addOnPreDrawListener(this);
    }

    void stop() {
        layer.removeCallbacks(this);
        host.getViewTreeObserver().removeOnPreDrawListener(this);
    }

    @Override
    public boolean onPreDraw() {
        if (layer.getParent() != host || card.getHeight() == 0) return true;
        BannerRoom.Typed t = BannerRoom.typed(host, true);
        if (t != null != typing) {
            typing = t != null;
            if (typing) return !makeWay(t, false);                                     // (not drawn where it cannot stay)
            fit.to(BannerRoom.ANY);                                             // the keyboard went: every word again, where it stands
        } else if (typing && !turned && !waiting && on(t)) {
            waiting = true;
            layer.postDelayed(this, STILL_MS);
        }
        return true;
    }

    @Override
    public void run() {
        waiting = false;
        BannerRoom.Typed t = layer.getParent() == host ? BannerRoom.typed(host, true) : null;
        if (t != null && !turned) turned = makeWay(t, true);
    }

    private boolean high() { return (clp.gravity & Gravity.VERTICAL_GRAVITY_MASK) == Gravity.TOP; }

    /** Whether it lies on what is being written (as laid out: it may still be popping up). */
    private boolean on(@NonNull BannerRoom.Typed t) {
        if (t.out) return false;
        int[] at = new int[2];
        layer.getLocationOnScreen(at);
        int left = at[0] + card.getLeft() + card.getPaddingLeft(), right = at[0] + card.getRight() - card.getPaddingRight();
        int top = at[1] + card.getTop() + card.getPaddingTop() - (high() ? 0 : head), bottom = at[1] + card.getBottom() - card.getPaddingBottom();
        return left < t.at.right && right > t.at.left && top < t.at.bottom && bottom > t.at.top;
    }

    /**
     * To the roomier side of the line, and no taller than the room there. False when it is not in the way. {@code reached}: the
     * writing came to it. Writing runs down the page, so from the bottom it goes to the top: cut short below the line, it was
     * reached again a line later, and it moves only once.
     */
    private boolean makeWay(@NonNull BannerRoom.Typed t, boolean reached) {
        if (!on(t)) return false;
        int[] at = new int[2];
        layer.getLocationOnScreen(at);
        // (a screen that Android pushes up for its keyboard takes the banner's top with it, out of sight)
        int down = head + Math.max(0, t.top - at[1] - layer.getPaddingTop());
        int above = t.at.top - (at[1] + layer.getPaddingTop() + down + card.getPaddingTop());
        int below = at[1] + layer.getHeight() - layer.getPaddingBottom() - clp.bottomMargin - card.getPaddingBottom() - head - t.at.bottom;
        boolean high = high() ? above >= below : reached || above > below;
        if (high != high()) clp.gravity = (high ? Gravity.TOP : Gravity.BOTTOM) | Gravity.CENTER_HORIZONTAL;
        clp.topMargin = high ? down : head;
        fit.to(Math.max(0, high ? above : below) + card.getPaddingTop() + card.getPaddingBottom());
        card.setLayoutParams(clp);
        return true;
    }
}
