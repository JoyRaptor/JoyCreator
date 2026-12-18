package com.fadcam.ui.faditor;

import android.os.Build;
import android.text.TextUtils;
import android.view.MotionEvent;
import android.view.View;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

/**
 * HOV-b (12-18): hover labels for the parts a view PAINTS itself (handles, pins, a source mark), which are not views and
 * so cannot carry a tooltip of their own. The view asks "what is under the pen or mouse?" on every hover move; while the
 * answer is a label, the view's own tooltip is that label (Android shows it as for any button, after the usual pause),
 * and when the pointer leaves the part the view's earlier tooltip comes back. Touch is never read or changed.
 *
 * <p>Use: keep one per view, call {@link #onHover} from {@code onHoverEvent} before {@code super.onHoverEvent}. A view
 * with no tooltip of its own consumes hover only while a label shows, so a pen hovering anywhere else still reaches the
 * views beneath (JoyBrush's brush outline). The same pattern as Studio's timeline cut marks (STU-B3).</p>
 */
public final class HoverSpots {

    /** The label of the painted part at (x, y) in the view's pixels, or null over nothing named. */
    public interface Finder {
        @Nullable CharSequence labelAt(float x, float y);
    }

    @NonNull private final View view;
    @NonNull private final Finder finder;
    @Nullable private CharSequence before;
    private boolean showing;

    public HoverSpots(@NonNull View view, @NonNull Finder finder) {
        this.view = view;
        this.finder = finder;
    }

    /** From the view's {@code onHoverEvent}, before {@code super}. Returns the label now in force, or null. */
    @Nullable
    public CharSequence onHover(@NonNull MotionEvent e) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return null;
        CharSequence tip = e.getActionMasked() == MotionEvent.ACTION_HOVER_EXIT ? null : finder.labelAt(e.getX(), e.getY());
        if (tip != null) {
            if (!showing) before = view.getTooltipText();
            showing = true;
            if (!TextUtils.equals(tip, view.getTooltipText())) view.setTooltipText(tip);
        } else if (showing) {
            showing = false;
            view.setTooltipText(before);
        }
        return tip;
    }

    /** True while a painted part's label stands in for the view's own. */
    public boolean showing() { return showing; }
}
