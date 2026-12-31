package cc.joycreator.portal;

import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.PixelFormat;
import android.graphics.drawable.Drawable;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

/** The light under the finger for one bar of keys: over the whole page, so that it may shine past the bar. The bar tells of its touches. */
final class PortalGlow {
    private final View bar;
    private final PortalTouchLight light;
    @Nullable private ViewGroup page;
    /** The key under the finger. The letters of all keys are drawn once more over the light, so that every name stays clear. */
    @Nullable private View held;

    private final Drawable letters = new Drawable() {
        @Override public void draw(@NonNull Canvas c) {
            if (page != null && light.busy()) again(c, bar);
        }

        private void again(Canvas c, View v) {
            if (v.getVisibility() != View.VISIBLE || v.getAlpha() < .5f) return;      // the box one types into lies there unseen
            if (v instanceof PortalOmnibar.Cap) {
                // One half hidden at the end of its row fades there; its letters stay as they are.
                if (v != held && !(v.getGlobalVisibleRect(seen) && seen.width() >= v.getWidth())) return;
                int[] at = on(v);
                c.save();
                c.translate(at[0], at[1]);
                ((PortalOmnibar.Cap) v).letters(c);
                c.restore();
            } else if (v instanceof ViewGroup) {
                for (int i = 0; i < ((ViewGroup) v).getChildCount(); i++) again(c, ((ViewGroup) v).getChildAt(i));
            }
        }

        private final android.graphics.Rect seen = new android.graphics.Rect();

        @Override public void setAlpha(int alpha) { }

        @Override public void setColorFilter(@Nullable ColorFilter f) { }

        @Override public int getOpacity() {
            return PixelFormat.TRANSLUCENT;
        }
    };

    PortalGlow(View bar) {
        this.bar = bar;
        light = new PortalTouchLight(PortalLook.of(bar.getContext()), bar.getResources().getDisplayMetrics().density,
                PortalOmniNames.still(bar.getContext()), PortalSkin.graffiti(bar.getContext()));
    }

    void attached() {
        if (!(bar.getParent() instanceof ViewGroup) || page == bar.getParent()) return;
        detached();
        page = (ViewGroup) bar.getParent();
        page.getOverlay().add(light);
        page.getOverlay().add(letters);
    }

    void detached() {
        if (page != null) {
            page.getOverlay().remove(light);
            page.getOverlay().remove(letters);
        }
        page = null;
    }

    /** Every touch of the bar. Where it comes down on none of these keys, the bar may still tell of one with {@link #behind}. */
    void touch(MotionEvent e, View... keys) {
        if (page == null) return;
        int[] at = on(bar);
        float x = at[0] + e.getX(), y = at[1] + e.getY();
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                View on = null;
                for (View key : keys) if (over(key, e)) on = key;
                held = on;
                int[] tie = on == null ? new int[]{Math.round(x), Math.round(y)} : on(on);
                light.down(x, y, tie[0] + (on == null ? 0 : on.getWidth() / 2f), tie[1] + (on == null ? 0 : on.getHeight() / 2f));
                break;
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                light.lift();
                break;
            default:
                light.move(x, y);
        }
        shine();
    }

    /** This key is under the finger. */
    void behind(@Nullable View key) {
        held = key;
    }

    /** That key counted: what he chose for letting go runs from it into the picture it steers. */
    void flash(View key) {
        if (page == null) return;
        int[] at = on(key), from = on(bar);
        light.counts(at[0] + key.getWidth() / 2f, at[1] + key.getHeight() / 2f, page.getWidth() / 2f,
                Math.max(0, from[1] - 72 * bar.getResources().getDisplayMetrics().density));
        if (key instanceof PortalOmnibar.Cap) ((PortalOmnibar.Cap) key).flash();
        shine();
    }

    private void shine() {
        if (page == null) return;
        light.setBounds(0, 0, page.getWidth(), page.getHeight());
        light.keys.rewind();
        outlines(bar);
        letters.setBounds(0, 0, page.getWidth(), page.getHeight());
        light.invalidateSelf();
        letters.invalidateSelf();
        if (light.busy()) bar.postOnAnimation(shine);
        else held = null;
    }

    private final Runnable shine = this::shine;

    private void outlines(View v) {
        if (v.getVisibility() != View.VISIBLE || v.getAlpha() < .5f) return;
        if (v instanceof PortalOmnibar.Cap) {
            int[] at = on(v);
            light.keys.addPath(((PortalOmnibar.Cap) v).edge(), at[0], at[1]);
        } else if (v instanceof ViewGroup) {
            for (int i = 0; i < ((ViewGroup) v).getChildCount(); i++) outlines(((ViewGroup) v).getChildAt(i));
        }
    }

    private boolean over(View key, MotionEvent e) {
        int[] at = on(key), from = on(bar);
        float x = from[0] + e.getX() - at[0], y = from[1] + e.getY() - at[1];
        return key.isShown() && x >= 0 && y >= 0 && x < key.getWidth() && y < key.getHeight();
    }

    /** Where it lies on the page. */
    private int[] on(View v) {
        int[] at = new int[2], from = new int[2];
        v.getLocationInWindow(at);
        page.getLocationInWindow(from);
        return new int[]{at[0] - from[0], at[1] - from[1]};
    }
}
