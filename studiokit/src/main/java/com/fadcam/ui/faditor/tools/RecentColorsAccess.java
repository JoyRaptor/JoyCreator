package com.fadcam.ui.faditor.tools;

import android.graphics.Rect;
import android.os.Bundle;
import android.view.accessibility.AccessibilityEvent;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.view.accessibility.AccessibilityNodeInfoCompat;
import androidx.customview.widget.ExploreByTouchHelper;

import com.fadcam.studiokit.R;
import com.fadcam.ui.ColorNames;

import java.util.List;

/**
 * The recent colours are painted on one thin bar that only a finger could use. This gives a screen reader each colour as a
 * button of its own ("Teal, recent colour 1 of 5"); a double tap picks it, as a finger does.
 */
final class RecentColorsAccess extends ExploreByTouchHelper {

    private final RecentColorsBar bar;
    private final Rect box = new Rect();

    RecentColorsAccess(@NonNull RecentColorsBar bar) {
        super(bar);
        this.bar = bar;
    }

    @Override
    protected int getVirtualViewAt(float x, float y) {
        int i = bar.indexAt(x, y);
        return i < 0 ? INVALID_ID : i;
    }

    @Override
    protected void getVisibleVirtualViews(@NonNull List<Integer> ids) {
        for (int i = 0; i < bar.count(); i++) ids.add(i);
    }

    @Override
    @SuppressWarnings("deprecation") // ExploreByTouchHelper requires parent bounds on every node
    protected void onPopulateNodeForVirtualView(int id, @NonNull AccessibilityNodeInfoCompat node) {
        node.setClassName(android.widget.Button.class.getName());
        if (id < 0 || id >= bar.count()) {          // the history changed under the reader
            node.setContentDescription("");
            node.setBoundsInParent(new Rect(0, 0, 1, 1));
            return;
        }
        bar.partAt(id, box);
        node.setBoundsInParent(new Rect(box));
        String[] words = bar.getResources().getStringArray(R.array.kit_color_family_names);
        node.setContentDescription(bar.getResources().getString(R.string.kit_recent_colour,
                words[ColorNames.family(bar.colourAt(id))], id + 1, bar.count()));
        node.setSelected(bar.isCurrent(id));
        node.addAction(AccessibilityNodeInfoCompat.ACTION_CLICK);
    }

    @Override
    protected boolean onPerformActionForVirtualView(int id, int action, @Nullable Bundle arguments) {
        if (action != AccessibilityNodeInfoCompat.ACTION_CLICK || id < 0 || id >= bar.count()) return false;
        bar.pick(id);
        sendEventForVirtualView(id, AccessibilityEvent.TYPE_VIEW_CLICKED);
        return true;
    }
}
