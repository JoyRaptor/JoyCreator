package com.fadcam.ui.faditor.tools;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.fadcam.ui.faditor.layers.DrawerToggle;

/**
 * W1-P009 (owner pick 12-09, S12): double-tapping again closes whichever drawer a double-tap opened,
 * on the preview picture as well as the timeline (the timeline's own rule is {@link DrawerToggle};
 * audio keeps its own toggle).
 *
 * <p>Remembers WHICH object's double-tap opened the drawer and how many times the drawer had been
 * closed then. A second double-tap on the same object closes it only while that drawer is still up:
 * not closed since, and the selection did not just change (the first tap of a double-tap on another
 * object retargets the drawer, and that double-tap means "open", as on the timeline). The drawer
 * rebuilding itself after an edit does not count: it is shown again, never closed. Pure, so the
 * phone-free harness checks it (DoubleTapDrawerTest).
 */
public final class DoubleTapDrawer {

    /** What the rule needs from a drawer. */
    public interface Panel {
        boolean isShowing();
        /** Goes up every time the drawer closes; a panel that cannot say returns a constant. */
        int closeCount();
        void hide();
    }

    /** The drawer, possibly not made yet. */
    public interface PanelSource {
        @Nullable Panel get();
    }

    @Nullable private String openedBy;
    @Nullable private Panel openedPanel;
    private int openedAt;

    /**
     * A double-tap on the object named {@code key}: closes the drawer that object's previous double-tap
     * opened, or runs {@code open} and remembers it.
     *
     * @param sinceSelectionMs time since the selection last changed (a first tap that selected the
     *                         object means this double-tap opens)
     * @param panel the drawer {@code open} shows; asked for again AFTER {@code open} runs, because the
     *              first open often makes it
     * @return true when the double-tap closed the drawer
     */
    public boolean doubleTap(@NonNull String key, long sinceSelectionMs, @NonNull PanelSource panel,
                             @NonNull Runnable open) {
        Panel p = panel.get();
        if (p != null && p == openedPanel && key.equals(openedBy) && p.isShowing()
                && p.closeCount() == openedAt && sinceSelectionMs > DrawerToggle.GRACE_MS) {
            p.hide();
            forget();
            return true;
        }
        open.run();
        p = panel.get();
        if (p != null && p.isShowing()) {
            openedBy = key;
            openedPanel = p;
            openedAt = p.closeCount();
        } else {
            forget();   // nothing opened (a target with no drawer): the next double-tap opens again
        }
        return false;
    }

    /** Forget the last double-tap. */
    public void forget() {
        openedBy = null;
        openedPanel = null;
        openedAt = 0;
    }
}
