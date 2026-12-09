package com.fadcam.ui.faditor.transcript;

import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

/**
 * Where the transcript drawer lives (12-08, the keyboard sweep's report: "squeezed to a sliver sideways").
 *
 * <p>The drawer is a child of {@code player_container}, so it slides over the picture and never covers the play
 * button or the timeline. When the preview pops out into its floating window (a phone held sideways, or the grab bar
 * pushed to the top: {@code PreviewPipController}), the whole container goes with it and the drawer was cut down to
 * that window (85 x 219 dp on a sideways phone). While the preview is popped out the drawer moves to the editor's
 * root frame instead, standing on the right at full height over the timeline, and goes back to its own place, in its
 * own order among the overlays, as soon as the preview is inline again.</p>
 */
public final class TranscriptPanelHome {

    private final View panel;
    private final ViewGroup home;
    private final ViewGroup root;
    private final int homeIndex;
    private final ViewGroup.LayoutParams homeLp;

    public TranscriptPanelHome(@NonNull View panel, @NonNull ViewGroup root) {
        this.panel = panel;
        this.home = (ViewGroup) panel.getParent();
        this.root = root;
        this.homeIndex = home.indexOfChild(panel);
        this.homeLp = panel.getLayoutParams();
    }

    /** Builds one for {@code panel}, or null when it has no parent yet (nothing to move). */
    @Nullable
    public static TranscriptPanelHome of(@Nullable View panel, @Nullable ViewGroup root) {
        if (panel == null || root == null || !(panel.getParent() instanceof ViewGroup)) return null;
        return new TranscriptPanelHome(panel, root);
    }

    /** True while the drawer stands in the root frame. */
    public boolean isLifted() { return panel.getParent() == root; }

    /**
     * Put the drawer where it belongs: in the root frame while the preview is popped out, else at home. The width
     * the user dragged it to is kept either way.
     */
    public void place(boolean previewPoppedOut) {
        if (previewPoppedOut == isLifted()) return;
        int width = panel.getLayoutParams() != null ? panel.getLayoutParams().width : homeLp.width;
        ViewGroup from = (ViewGroup) panel.getParent();
        if (from != null) from.removeView(panel);
        if (previewPoppedOut) {
            FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(width, ViewGroup.LayoutParams.MATCH_PARENT,
                    Gravity.END);
            root.addView(panel, lp);
            panel.bringToFront();
        } else {
            homeLp.width = width;
            home.addView(panel, Math.min(homeIndex, home.getChildCount()), homeLp);
        }
        panel.setTranslationX(0f);
    }
}
