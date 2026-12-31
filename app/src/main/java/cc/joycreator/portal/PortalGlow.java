package cc.joycreator.portal;

import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.Nullable;

/** The light under the finger for one bar of keys: over the whole page, so that it may shine past the bar. The bar tells of its touches. */
final class PortalGlow {
    private final View bar;
    private final PortalTouchLight light;
    @Nullable private ViewGroup page;

    PortalGlow(View bar) {
        this.bar = bar;
        light = new PortalTouchLight(bar.getResources().getDisplayMetrics().density, PortalOmniNames.still(bar.getContext()));
    }

    /** The one he chose for his trackpad: circuit, connect, halo, rings, comet, dots or wall. */
    void style(String style) {
        light.style(style);
    }

    void attached() {
        if (!(bar.getParent() instanceof ViewGroup)) return;
        page = (ViewGroup) bar.getParent();
        page.getOverlay().add(light);
    }

    void detached() {
        if (page != null) page.getOverlay().remove(light);
        page = null;
    }

    /** Every touch of the bar. Where it comes down on none of these keys, the bar may still tell of one with {@link #behind}. */
    void touch(MotionEvent e, View... keys) {
        if (page == null) return;
        if (e.getActionMasked() == MotionEvent.ACTION_DOWN) {
            View on = null;
            for (View key : keys) if (over(key, e)) on = key;
            behind(on);
        }
        if (e.getActionMasked() == MotionEvent.ACTION_UP || e.getActionMasked() == MotionEvent.ACTION_CANCEL) {
            light.lift();
        } else {
            int[] at = on(bar);
            light.finger(at[0] + e.getX(), at[1] + e.getY());
        }
        shine();
    }

    /** The light comes out from behind this key. */
    void behind(@Nullable View key) {
        if (page == null) return;
        if (key == null) {
            light.key(0, 0, 0, 0, 0);
            return;
        }
        int[] at = on(key);
        light.key(at[0], at[1], at[0] + key.getWidth(), at[1] + key.getHeight(), key instanceof PortalOmnibar.Cap ? ((PortalOmnibar.Cap) key).corner()
                : 10 * key.getResources().getDisplayMetrics().density);
    }

    /** That key counted. */
    void flash(View key) {
        if (page == null) return;
        int[] at = on(key);
        light.flash(at[0] + key.getWidth() / 2f, at[1] + key.getHeight() / 2f);
        shine();
    }

    private void shine() {
        if (page == null) return;
        light.setBounds(0, 0, page.getWidth(), page.getHeight());
        light.invalidateSelf();
        if (light.busy()) bar.postOnAnimation(this::shine);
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
